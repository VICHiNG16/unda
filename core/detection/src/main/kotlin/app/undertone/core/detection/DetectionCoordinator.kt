package app.undertone.core.detection

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import app.undertone.core.domain.DetectionStateMachine
import app.undertone.core.domain.PackageClassifier
import app.undertone.core.domain.PackageVerdict
import app.undertone.core.domain.repository.OutboxRepository
import app.undertone.core.model.CorpusFixture
import app.undertone.core.model.CorpusStep
import app.undertone.core.model.DetectionLabSnapshot
import app.undertone.core.model.NowPlayingEmission
import app.undertone.core.model.RawPlayback
import app.undertone.core.model.ScrobbleMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Serializes all MediaSession events and timers onto a single HandlerThread (R10)
 * and publishes both Detection Lab snapshots and Outbox updates.
 */
class DetectionCoordinator(
    private val outboxRepository: OutboxRepository,
    ownPackageName: String,
    context: Context? = null,
) {
    private val thread = HandlerThread("undertone-detection-engine").apply { start() }
    private val handler = Handler(thread.looper)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val debounceWakeLock: PowerManager.WakeLock? by lazy {
        context?.applicationContext?.let { appCtx ->
            runCatching {
                appCtx.getSystemService(PowerManager::class.java)
                    ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "unda:detection_debounce")
                    ?.apply { setReferenceCounted(false) }
            }.getOrNull()
        }
    }

    private val classifier = PackageClassifier()
    private val stateMachine = DetectionStateMachine(classifier)
    private var listenerConnected = false

    private val _labSnapshot = MutableStateFlow(DetectionLabSnapshot())
    val labSnapshot: StateFlow<DetectionLabSnapshot> = _labSnapshot.asStateFlow()

    private val _unknownPackages = MutableStateFlow<Set<String>>(emptySet())
    val unknownPackages: StateFlow<Set<String>> = _unknownPackages.asStateFlow()

    private val recentCapturedSteps = ArrayDeque<CorpusStep>()
    private var captureStartElapsedMs: Long? = null
    private var lastSessionsSnapshot: List<RawPlayback> = emptyList()
    private var sharingAllowed: Boolean = true

    private val tickRunnable = Runnable {
        val now = SystemClock.elapsedRealtime()
        val result = stateMachine.onTick(now)
        handleResult(result, now)
        scheduleNextWake()
    }

    init {
        classifier.updateConfig(classifier.getConfig().copy(ownPackageName = ownPackageName))
    }

    fun updateClassifierConfig(
        youtubeOptIn: Boolean,
        userAllowed: Set<String>,
        userExcluded: Set<String>,
        remoteAllowed: Set<String> = emptySet(),
        remoteExcluded: Set<String> = emptySet(),
        remoteAdKeywords: Set<String> = emptySet(),
        sharingAllowed: Boolean = true,
        scrobbleMode: ScrobbleMode = ScrobbleMode.STANDARD_LASTFM,
    ) {
        handler.post {
            val wasSharingAllowed = this.sharingAllowed
            this.sharingAllowed = sharingAllowed
            stateMachine.scrobbleMode = scrobbleMode

            if (wasSharingAllowed && !sharingAllowed) {
                val stopped = NowPlayingEmission.Stopped(atElapsedMs = SystemClock.elapsedRealtime())
                ioScope.launch {
                    outboxRepository.enqueueNowPlaying(stopped)
                    outboxRepository.flushNow()
                }
            }

            classifier.updateConfig(
                classifier.getConfig().copy(
                    youtubeOptIn = youtubeOptIn,
                    userAllowedPackages = userAllowed,
                    userExcludedPackages = userExcluded,
                    remoteAllowedPackages = remoteAllowed,
                    remoteExcludedPackages = remoteExcluded,
                    remoteAdKeywords = remoteAdKeywords,
                ),
            )
            stateMachine.pruneResolvedUnknownPackages()
            _unknownPackages.value = _unknownPackages.value
                .filter { classifier.classifyPackage(it) == PackageVerdict.UNKNOWN_PROMPT_NEEDED }
                .toSet()
            if (lastSessionsSnapshot.isNotEmpty()) {
                val now = SystemClock.elapsedRealtime()
                val result = stateMachine.onSessionsSnapshot(lastSessionsSnapshot, now)
                handleResult(result, now)
                scheduleNextWake()
            } else {
                _labSnapshot.value = stateMachine.buildLabSnapshot(listenerConnected)
            }
        }
    }

    fun markPackageClassified(pkg: String, @Suppress("UNUSED_PARAMETER") allowed: Boolean) {
        _unknownPackages.value = _unknownPackages.value - pkg
    }

    fun onListenerConnected() {
        handler.post {
            listenerConnected = true
            _labSnapshot.value = stateMachine.buildLabSnapshot(true)
        }
    }

    fun onPermissionLost() {
        handler.post {
            listenerConnected = false
            lastSessionsSnapshot = emptyList()
            val now = SystemClock.elapsedRealtime()
            val result = stateMachine.onAllSessionsGone(now)
            handleResult(result, now)
            cancelWake()
        }
    }

    fun onAllSessionsGone() {
        handler.post {
            lastSessionsSnapshot = emptyList()
            val now = SystemClock.elapsedRealtime()
            val result = stateMachine.onAllSessionsGone(now)
            handleResult(result, now)
            cancelWake()
        }
    }

    fun onActiveSessionsChanged(sessions: List<RawPlayback>) {
        handler.post {
            lastSessionsSnapshot = sessions
            val now = SystemClock.elapsedRealtime()
            recordStepForExport(now, sessions)
            val result = stateMachine.onSessionsSnapshot(sessions, now)
            handleResult(result, now)
            scheduleNextWake()
        }
    }

    fun tickNow() {
        handler.post {
            val now = SystemClock.elapsedRealtime()
            val result = stateMachine.onTick(now)
            handleResult(result, now)
            scheduleNextWake()
        }
    }

    fun exportAnonymizedFixtureJson(): String {
        val stepsCopy = synchronized(recentCapturedSteps) {
            recentCapturedSteps.toList()
        }
        return FixtureJson.encodeToString(
            CorpusFixture(
                name = "captured_session_${System.currentTimeMillis()}",
                description = "Exported from Unda Detection Lab",
                ownPackageName = classifier.getConfig().ownPackageName,
                youtubeOptIn = classifier.getConfig().youtubeOptIn,
                steps = stepsCopy,
            ),
        )
    }

    private fun recordStepForExport(nowElapsedMs: Long, sessions: List<RawPlayback>) {
        synchronized(recentCapturedSteps) {
            val start = captureStartElapsedMs ?: nowElapsedMs.also { captureStartElapsedMs = it }
            val relative = (nowElapsedMs - start).coerceAtLeast(0L)
            recentCapturedSteps.addLast(CorpusStep(atElapsedMs = relative, sessions = sessions))
            while (recentCapturedSteps.size > 40) {
                recentCapturedSteps.removeFirst()
            }
        }
    }

    private fun handleResult(
        result: app.undertone.core.domain.EngineStepResult,
        @Suppress("UNUSED_PARAMETER") nowElapsedMs: Long,
    ) {
        if (result.unknownPackages.isNotEmpty()) {
            val stillUnknown = result.unknownPackages
                .filter { classifier.classifyPackage(it) == PackageVerdict.UNKNOWN_PROMPT_NEEDED }
                .toSet()
            if (stillUnknown.isNotEmpty()) {
                _unknownPackages.value = _unknownPackages.value + stillUnknown
            }
        }
        _labSnapshot.value = stateMachine.buildLabSnapshot(listenerConnected)

        if (!sharingAllowed) return
        if (result.nowPlayingEmissions.isEmpty() && result.completedListens.isEmpty()) return

        val wallNow = System.currentTimeMillis()
        ioScope.launch {
            result.nowPlayingEmissions.forEach { emission ->
                outboxRepository.enqueueNowPlaying(emission)
            }
            result.completedListens.forEach { listen ->
                outboxRepository.enqueueListen(listen, wallNow)
            }
            outboxRepository.flushNow()
        }
    }

    private fun scheduleNextWake() {
        cancelWake()
        val wakeAt = stateMachine.nextWakeElapsedMs() ?: return
        val delay = (wakeAt - SystemClock.elapsedRealtime()).coerceAtLeast(50L)
        if (delay <= SHORT_WAKE_LOCK_THRESHOLD_MS) {
            runCatching {
                debounceWakeLock?.acquire(delay + 1_500L)
            }
        }
        handler.postDelayed(tickRunnable, delay)
    }

    private fun cancelWake() {
        handler.removeCallbacks(tickRunnable)
        runCatching {
            if (debounceWakeLock?.isHeld == true) debounceWakeLock?.release()
        }
    }

    companion object {
        private const val SHORT_WAKE_LOCK_THRESHOLD_MS = 5_000L
        private val FixtureJson = Json {
            prettyPrint = true
            encodeDefaults = false
        }
    }
}
