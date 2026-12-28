package app.undertone.core.domain

import app.undertone.core.model.CompletedListen
import app.undertone.core.model.DetectionLabSnapshot
import app.undertone.core.model.DetectionLogEntry
import app.undertone.core.model.NowPlayingEmission
import app.undertone.core.model.RawPlayback
import app.undertone.core.model.ScrobbleMode
import app.undertone.core.model.SessionLabState
import app.undertone.core.model.SessionPhase
import app.undertone.core.model.StreamingPlatform

data class EngineStepResult(
    val nowPlayingEmissions: List<NowPlayingEmission> = emptyList(),
    val completedListens: List<CompletedListen> = emptyList(),
    val logs: List<DetectionLogEntry> = emptyList(),
    val unknownPackages: Set<String> = emptySet(),
)

/**
 * Pure, deterministic, single-threaded detection state machine enforcing Rules R1–R10.
 * Zero Android dependencies so it runs identically in JVM unit tests and future KMP targets.
 */
class DetectionStateMachine(
    val classifier: PackageClassifier = PackageClassifier(),
) {
    var scrobbleMode: ScrobbleMode = ScrobbleMode.STANDARD_LASTFM
    private data class TrackIdentity(
        val pkg: String,
        val artist: String,
        val title: String,
        val album: String?,
        val durationMs: Long?,
    ) {
        val rawKeyHex: String = RawKey.computeHex(artist, title)
    }

    private class SessionSlot(
        val sessionKey: String,
        val pkg: String,
    ) {
        var phase: SessionPhase = SessionPhase.IDLE
        var track: TrackIdentity? = null
        var candidateSinceMs: Long = 0L
        var lastPlayingEnteredMs: Long = 0L
        var pausedSinceMs: Long = 0L
        var lastAccountedElapsedMs: Long = 0L
        var lastStateCode: Int = RawPlayback.PLAYBACK_STATE_NONE
        var lastPositionMs: Long = 0L
        var maxPositionSeenMs: Long = 0L
        var speed: Float = 1f
        var accumulatedPlayMs: Long = 0L
        var cycleListenRecorded: Boolean = false
        var rawMetadataDump: Map<String, String> = emptyMap()
    }

    private val sessions = LinkedHashMap<String, SessionSlot>()
    private val logs = ArrayDeque<DetectionLogEntry>()
    private val unknownPackages = LinkedHashSet<String>()
    private var lastEmittedSignature: String? = null
    private var lastEmittedPrimary: NowPlayingEmission? = null
    private var lastEmittedWasStopped: Boolean = true
    private var recordedListensCount: Int = 0
    private var lastKnownElapsedMs: Long = 0L

    fun pruneResolvedUnknownPackages() {
        unknownPackages.removeAll { classifier.classifyPackage(it) != PackageVerdict.UNKNOWN_PROMPT_NEEDED }
    }

    fun onSessionsSnapshot(active: List<RawPlayback>, nowElapsedMs: Long): EngineStepResult {
        val stepEmissions = mutableListOf<NowPlayingEmission>()
        val stepListens = mutableListOf<CompletedListen>()
        val stepLogs = mutableListOf<DetectionLogEntry>()
        val newUnknowns = mutableSetOf<String>()

        advanceTimersInternal(nowElapsedMs, stepListens, stepLogs)

        val seenKeys = mutableSetOf<String>()

        for (raw in active) {
            when (val verdict = classifier.evaluate(raw)) {
                FilterDecision.ACCEPT -> {
                    seenKeys.add(raw.sessionKey)
                    val slot = sessions.getOrPut(raw.sessionKey) { SessionSlot(raw.sessionKey, raw.pkg) }
                    processAcceptedPlayback(slot, raw, nowElapsedMs, stepListens, stepLogs)
                }

                FilterDecision.IGNORE_OWN_PACKAGE -> {
                    // R6: silently ignore own app preview playback without polluting logs too often.
                }

                FilterDecision.IGNORE_UNKNOWN_PACKAGE -> {
                    if (unknownPackages.add(raw.pkg)) {
                        newUnknowns.add(raw.pkg)
                        addLog(
                            stepLogs,
                            DetectionLogEntry(
                                atElapsedMs = nowElapsedMs,
                                level = "INFO",
                                pkg = raw.pkg,
                                reason = "UNKNOWN_PACKAGE",
                                detail = "Necunoscut: ${raw.artist.orEmpty()} - ${raw.title.orEmpty()}",
                            ),
                        )
                    }
                }

                FilterDecision.IGNORE_INCOMPLETE_METADATA -> {
                    addLog(
                        stepLogs,
                        DetectionLogEntry(
                            atElapsedMs = nowElapsedMs,
                            level = "DEBUG",
                            pkg = raw.pkg,
                            reason = "IGNORED_INCOMPLETE_METADATA",
                            detail = "artist='${raw.artist.orEmpty()}' title='${raw.title.orEmpty()}'",
                        ),
                    )
                    // Keep existing slot untouched if metadata briefly flashed empty during track transition,
                    // except if explicitly stopped/none.
                    val existing = sessions[raw.sessionKey]
                    if (existing != null && !raw.isStoppedOrNone) {
                        seenKeys.add(raw.sessionKey)
                    }
                }

                FilterDecision.IGNORE_AD,
                FilterDecision.IGNORE_PODCAST,
                FilterDecision.IGNORE_EXCLUDED_PACKAGE,
                -> {
                    addLog(
                        stepLogs,
                        DetectionLogEntry(
                            atElapsedMs = nowElapsedMs,
                            level = "DEBUG",
                            pkg = raw.pkg,
                            reason = verdict.name,
                            detail = "${raw.artist.orEmpty()} - ${raw.title.orEmpty()}",
                        ),
                    )
                    // If this session was previously playing music and switched to an ad/podcast,
                    // transition it to IDLE immediately.
                    sessions[raw.sessionKey]?.let { slot ->
                        if (slot.phase != SessionPhase.IDLE) {
                            transitionToIdle(slot, nowElapsedMs, stepListens, stepLogs, "SWITCHED_TO_${verdict.name}")
                        }
                    }
                }
            }
        }

        // R9: any previously tracked session missing from snapshot was destroyed.
        val disappeared = sessions.keys.filter { it !in seenKeys }
        for (key in disappeared) {
            val slot = sessions.remove(key) ?: continue
            if (slot.phase != SessionPhase.IDLE) {
                transitionToIdle(slot, nowElapsedMs, stepListens, stepLogs, "SESSION_REMOVED")
            }
        }

        promoteCandidatesAndTimeouts(nowElapsedMs, stepEmissions, stepListens, stepLogs)
        emitPrimaryIfChanged(nowElapsedMs, stepEmissions)
        lastKnownElapsedMs = maxOf(lastKnownElapsedMs, nowElapsedMs)

        return EngineStepResult(
            nowPlayingEmissions = stepEmissions,
            completedListens = stepListens,
            logs = stepLogs,
            unknownPackages = newUnknowns,
        )
    }

    fun onTick(nowElapsedMs: Long): EngineStepResult {
        val stepEmissions = mutableListOf<NowPlayingEmission>()
        val stepListens = mutableListOf<CompletedListen>()
        val stepLogs = mutableListOf<DetectionLogEntry>()

        advanceTimersInternal(nowElapsedMs, stepListens, stepLogs)
        promoteCandidatesAndTimeouts(nowElapsedMs, stepEmissions, stepListens, stepLogs)
        emitPrimaryIfChanged(nowElapsedMs, stepEmissions)
        lastKnownElapsedMs = maxOf(lastKnownElapsedMs, nowElapsedMs)

        return EngineStepResult(
            nowPlayingEmissions = stepEmissions,
            completedListens = stepListens,
            logs = stepLogs,
        )
    }

    fun onAllSessionsGone(nowElapsedMs: Long): EngineStepResult =
        onSessionsSnapshot(emptyList(), nowElapsedMs)

    /**
     * R10: Earliest elapsedRealtime timestamp when the state machine needs a timer tick
     * (either candidate 2s debounce completion, listen threshold crossing, or 10m pause expiry).
     */
    fun nextWakeElapsedMs(): Long? {
        var earliest: Long? = null
        fun consider(at: Long) {
            if (earliest == null || at < earliest!!) earliest = at
        }
        for (slot in sessions.values) {
            when (slot.phase) {
                SessionPhase.CANDIDATE -> consider(slot.candidateSinceMs + DEBOUNCE_MS)
                SessionPhase.PAUSED -> consider(slot.pausedSinceMs + PAUSE_TIMEOUT_MS)
                SessionPhase.PLAYING -> {
                    val t = slot.track
                    if (t != null && !slot.cycleListenRecorded) {
                        val threshold = listenThresholdMs(t.durationMs, scrobbleMode)
                        val remaining = (threshold - slot.accumulatedPlayMs).coerceAtLeast(0L)
                        consider(slot.lastAccountedElapsedMs + remaining)
                    }
                }
                SessionPhase.IDLE -> Unit
            }
        }
        return earliest
    }

    fun buildLabSnapshot(listenerConnected: Boolean): DetectionLabSnapshot {
        val primaryKey = choosePrimarySession()?.sessionKey
        val list = sessions.values.map { slot ->
            SessionLabState(
                sessionKey = slot.sessionKey,
                pkg = slot.pkg,
                phase = slot.phase,
                title = slot.track?.title,
                artist = slot.track?.artist,
                durationMs = slot.track?.durationMs,
                positionMs = slot.lastPositionMs,
                accumulatedPlayMs = slot.accumulatedPlayMs,
                listenThresholdMs = listenThresholdMs(slot.track?.durationMs, scrobbleMode),
                listenRecordedForCycle = slot.cycleListenRecorded,
                isPrimary = slot.sessionKey == primaryKey,
                rawMetadataDump = slot.rawMetadataDump,
            )
        }
        return DetectionLabSnapshot(
            listenerConnected = listenerConnected,
            activeSessions = list,
            primaryEmission = lastEmittedPrimary,
            recentLogs = logs.toList(),
            recordedListensCount = recordedListensCount,
            unknownPackagesSeen = unknownPackages.toList(),
        )
    }

    private fun processAcceptedPlayback(
        slot: SessionSlot,
        raw: RawPlayback,
        nowElapsedMs: Long,
        stepListens: MutableList<CompletedListen>,
        stepLogs: MutableList<DetectionLogEntry>,
    ) {
        val newTrack = TrackIdentity(
            pkg = raw.pkg,
            artist = raw.artist!!.trim(),
            title = raw.title!!.trim(),
            album = raw.album?.trim()?.takeIf { it.isNotEmpty() },
            durationMs = raw.durationMs?.takeIf { it > 0L },
        )
        slot.rawMetadataDump = raw.rawMetadataDump
        slot.speed = if (raw.speed > 0f) raw.speed else 1f

        if (raw.isStoppedOrNone) {
            if (slot.phase != SessionPhase.IDLE) {
                transitionToIdle(slot, nowElapsedMs, stepListens, stepLogs, "STOPPED")
            }
            return
        }

        val currentTrack = slot.track
        val isSameTrack = currentTrack != null && currentTrack.rawKeyHex == newTrack.rawKeyHex

        if (!isSameTrack) {
            // New track (skip or first play): check if previous earned a listen before resetting.
            maybeRecordListen(slot, nowElapsedMs, stepListens, stepLogs)
            slot.track = newTrack
            slot.accumulatedPlayMs = 0L
            slot.cycleListenRecorded = false
            slot.maxPositionSeenMs = raw.positionMs
            slot.lastPositionMs = raw.positionMs
            slot.lastAccountedElapsedMs = nowElapsedMs
            slot.lastStateCode = raw.playbackStateCode
            if (raw.isPlaying) {
                slot.phase = SessionPhase.CANDIDATE
                slot.candidateSinceMs = nowElapsedMs
                slot.lastPlayingEnteredMs = nowElapsedMs
                addLog(
                    stepLogs,
                    DetectionLogEntry(
                        atElapsedMs = nowElapsedMs,
                        level = "INFO",
                        pkg = raw.pkg,
                        reason = "CANDIDATE_START",
                        detail = "${newTrack.artist} - ${newTrack.title}",
                    ),
                )
            } else if (raw.isPaused) {
                slot.phase = SessionPhase.PAUSED
                slot.pausedSinceMs = nowElapsedMs
            }
            return
        }

        // Same track identity: refine duration/album if newly populated.
        if (currentTrack.durationMs == null && newTrack.durationMs != null ||
            currentTrack.album == null && newTrack.album != null
        ) {
            slot.track = newTrack
        }

        // R4: detect repeat ONLY when cycleListenRecorded == true AND position rewound to < 5s
        // after previously reaching >= 15s (or crossing listen threshold).
        val jumpedToStart = slot.cycleListenRecorded &&
            raw.positionMs in 0L until REPEAT_REWIND_POSITION_MS &&
            slot.maxPositionSeenMs >= REPEAT_MIN_PRIOR_POSITION_MS

        if (jumpedToStart && raw.isPlaying) {
            slot.accumulatedPlayMs = 0L
            slot.cycleListenRecorded = false
            slot.maxPositionSeenMs = raw.positionMs
            slot.lastPositionMs = raw.positionMs
            slot.lastAccountedElapsedMs = nowElapsedMs
            slot.lastStateCode = RawPlayback.PLAYBACK_STATE_PLAYING
            slot.phase = SessionPhase.CANDIDATE
            slot.candidateSinceMs = nowElapsedMs
            slot.lastPlayingEnteredMs = nowElapsedMs
            // Allow re-emitting PLAYING for the repeated cycle.
            lastEmittedSignature = null
            addLog(
                stepLogs,
                DetectionLogEntry(
                    atElapsedMs = nowElapsedMs,
                    level = "INFO",
                    pkg = raw.pkg,
                    reason = "REPEAT_CYCLE_START",
                    detail = "${newTrack.artist} - ${newTrack.title} (pos=${raw.positionMs}ms)",
                ),
            )
            return
        }

        slot.lastPositionMs = raw.positionMs
        slot.maxPositionSeenMs = maxOf(slot.maxPositionSeenMs, raw.positionMs)

        when {
            raw.isPlaying -> {
                if (slot.phase == SessionPhase.PAUSED || slot.phase == SessionPhase.IDLE) {
                    slot.phase = SessionPhase.PLAYING
                    slot.lastPlayingEnteredMs = nowElapsedMs
                    slot.lastAccountedElapsedMs = nowElapsedMs
                    addLog(
                        stepLogs,
                        DetectionLogEntry(
                            atElapsedMs = nowElapsedMs,
                            level = "INFO",
                            pkg = raw.pkg,
                            reason = "RESUMED",
                            detail = "${newTrack.artist} - ${newTrack.title}",
                        ),
                    )
                }
                slot.lastStateCode = RawPlayback.PLAYBACK_STATE_PLAYING
            }

            raw.isPaused -> {
                if (slot.phase != SessionPhase.PAUSED) {
                    slot.phase = SessionPhase.PAUSED
                    slot.pausedSinceMs = nowElapsedMs
                    addLog(
                        stepLogs,
                        DetectionLogEntry(
                            atElapsedMs = nowElapsedMs,
                            level = "INFO",
                            pkg = raw.pkg,
                            reason = "PAUSED",
                            detail = "${newTrack.artist} - ${newTrack.title}",
                        ),
                    )
                }
                slot.lastStateCode = RawPlayback.PLAYBACK_STATE_PAUSED
            }
        }
    }

    /**
     * R2: Accumulate listening time strictly from elapsedRealtime deltas while PLAYING.
     */
    private fun advanceTimersInternal(
        nowElapsedMs: Long,
        stepListens: MutableList<CompletedListen>,
        stepLogs: MutableList<DetectionLogEntry>,
    ) {
        for (slot in sessions.values) {
            if (slot.lastStateCode == RawPlayback.PLAYBACK_STATE_PLAYING &&
                (slot.phase == SessionPhase.CANDIDATE || slot.phase == SessionPhase.PLAYING)
            ) {
                val delta = (nowElapsedMs - slot.lastAccountedElapsedMs).coerceAtLeast(0L)
                slot.accumulatedPlayMs += delta
                slot.lastAccountedElapsedMs = nowElapsedMs
                maybeRecordListen(slot, nowElapsedMs, stepListens, stepLogs)
            } else {
                slot.lastAccountedElapsedMs = nowElapsedMs
            }
        }
    }

    private fun promoteCandidatesAndTimeouts(
        nowElapsedMs: Long,
        stepEmissions: MutableList<NowPlayingEmission>,
        stepListens: MutableList<CompletedListen>,
        stepLogs: MutableList<DetectionLogEntry>,
    ) {
        for (slot in sessions.values) {
            when (slot.phase) {
                SessionPhase.CANDIDATE -> {
                    if (nowElapsedMs - slot.candidateSinceMs >= DEBOUNCE_MS) {
                        slot.phase = SessionPhase.PLAYING
                        slot.lastPlayingEnteredMs = nowElapsedMs
                        addLog(
                            stepLogs,
                            DetectionLogEntry(
                                atElapsedMs = nowElapsedMs,
                                level = "INFO",
                                pkg = slot.pkg,
                                reason = "PROMOTED_PLAYING",
                                detail = "${slot.track?.artist} - ${slot.track?.title}",
                            ),
                        )
                        maybeRecordListen(slot, nowElapsedMs, stepListens, stepLogs)
                    }
                }

                SessionPhase.PAUSED -> {
                    if (nowElapsedMs - slot.pausedSinceMs >= PAUSE_TIMEOUT_MS) {
                        transitionToIdle(slot, nowElapsedMs, stepListens, stepLogs, "PAUSE_TIMEOUT")
                    }
                }

                else -> Unit
            }
        }
        // Keep compiler happy about unused parameter if needed
        stepEmissions.size
    }

    private fun transitionToIdle(
        slot: SessionSlot,
        nowElapsedMs: Long,
        stepListens: MutableList<CompletedListen>,
        stepLogs: MutableList<DetectionLogEntry>,
        reason: String,
    ) {
        maybeRecordListen(slot, nowElapsedMs, stepListens, stepLogs)
        addLog(
            stepLogs,
            DetectionLogEntry(
                atElapsedMs = nowElapsedMs,
                level = "INFO",
                pkg = slot.pkg,
                reason = reason,
                detail = "${slot.track?.artist.orEmpty()} - ${slot.track?.title.orEmpty()}",
            ),
        )
        slot.phase = SessionPhase.IDLE
        slot.lastStateCode = RawPlayback.PLAYBACK_STATE_STOPPED
        slot.track = null
        slot.accumulatedPlayMs = 0L
        slot.cycleListenRecorded = false
        slot.maxPositionSeenMs = 0L
        slot.lastPositionMs = 0L
    }

    /**
     * R3 & R4: Record a listen once per (session, track, cycle) when threshold is satisfied.
     */
    private fun maybeRecordListen(
        slot: SessionSlot,
        nowElapsedMs: Long,
        stepListens: MutableList<CompletedListen>,
        stepLogs: MutableList<DetectionLogEntry>,
    ) {
        val t = slot.track ?: return
        if (slot.cycleListenRecorded) return
        val dur = t.durationMs
        if (dur != null && dur <= MIN_TRACK_DURATION_FOR_LISTEN_MS) return

        val threshold = listenThresholdMs(dur, scrobbleMode)
        if (slot.accumulatedPlayMs >= threshold) {
            slot.cycleListenRecorded = true
            recordedListensCount += 1
            val listen = CompletedListen(
                atElapsedMs = nowElapsedMs,
                pkg = t.pkg,
                sourceApp = StreamingPlatform.fromPackageName(t.pkg).id,
                title = t.title,
                artist = t.artist,
                album = t.album,
                durationMs = t.durationMs,
                playedMs = slot.accumulatedPlayMs,
            )
            stepListens.add(listen)
            addLog(
                stepLogs,
                DetectionLogEntry(
                    atElapsedMs = nowElapsedMs,
                    level = "INFO",
                    pkg = t.pkg,
                    reason = "LISTEN_RECORDED",
                    detail = "${t.artist} - ${t.title} (${slot.accumulatedPlayMs}ms >= ${threshold}ms)",
                ),
            )
        }
    }

    /**
     * R5: Multi-session arbitration.
     * Prefer PLAYING session that most recently entered PLAYING; otherwise most recently paused session.
     */
    private fun choosePrimarySession(): SessionSlot? {
        val playing = sessions.values.filter { it.phase == SessionPhase.PLAYING && it.track != null }
        if (playing.isNotEmpty()) {
            return playing.maxByOrNull { it.lastPlayingEnteredMs }
        }
        val paused = sessions.values.filter { it.phase == SessionPhase.PAUSED && it.track != null }
        if (paused.isNotEmpty()) {
            return paused.maxByOrNull { it.pausedSinceMs }
        }
        return null
    }

    private fun emitPrimaryIfChanged(
        nowElapsedMs: Long,
        stepEmissions: MutableList<NowPlayingEmission>,
    ) {
        val primary = choosePrimarySession()
        if (primary == null) {
            // Do not emit Stopped if there is a Candidate waiting for debounce and we were already stopped.
            val hasCandidate = sessions.values.any { it.phase == SessionPhase.CANDIDATE }
            if (!lastEmittedWasStopped && !hasCandidate) {
                val stopped = NowPlayingEmission.Stopped(atElapsedMs = nowElapsedMs)
                stepEmissions.add(stopped)
                lastEmittedPrimary = stopped
                lastEmittedSignature = "STOPPED"
                lastEmittedWasStopped = true
            }
            return
        }

        val t = primary.track ?: return
        val sourceApp = StreamingPlatform.fromPackageName(t.pkg).id
        when (primary.phase) {
            SessionPhase.PLAYING -> {
                val sig = "PLAYING|${t.pkg}|${t.rawKeyHex}"
                if (sig != lastEmittedSignature) {
                    val emission = NowPlayingEmission.Playing(
                        atElapsedMs = nowElapsedMs,
                        pkg = t.pkg,
                        sourceApp = sourceApp,
                        title = t.title,
                        artist = t.artist,
                        album = t.album,
                        durationMs = t.durationMs,
                        positionMs = primary.lastPositionMs,
                        speed = primary.speed,
                    )
                    stepEmissions.add(emission)
                    lastEmittedPrimary = emission
                    lastEmittedSignature = sig
                    lastEmittedWasStopped = false
                }
            }

            SessionPhase.PAUSED -> {
                // Avoid flickering a background PAUSED session while a new PLAYING candidate is settling (2s debounce).
                val hasCandidate = sessions.values.any { it.phase == SessionPhase.CANDIDATE }
                if (hasCandidate && lastEmittedWasStopped) return
                val sig = "PAUSED|${t.pkg}|${t.rawKeyHex}"
                if (sig != lastEmittedSignature) {
                    val emission = NowPlayingEmission.Paused(
                        atElapsedMs = nowElapsedMs,
                        pkg = t.pkg,
                        sourceApp = sourceApp,
                        title = t.title,
                        artist = t.artist,
                        album = t.album,
                        durationMs = t.durationMs,
                        positionMs = primary.lastPositionMs,
                    )
                    stepEmissions.add(emission)
                    lastEmittedPrimary = emission
                    lastEmittedSignature = sig
                    lastEmittedWasStopped = false
                }
            }

            else -> Unit
        }
    }

    private fun addLog(stepLogs: MutableList<DetectionLogEntry>, entry: DetectionLogEntry) {
        stepLogs.add(entry)
        logs.addLast(entry)
        while (logs.size > MAX_LOGS) {
            logs.removeFirst()
        }
    }

    companion object {
        const val DEBOUNCE_MS = 2_000L
        const val PAUSE_TIMEOUT_MS = 10 * 60_000L
        const val MIN_PLAYED_FOR_LISTEN_MS = 30_000L
        const val MIN_TRACK_DURATION_FOR_LISTEN_MS = 30_000L
        const val UNKNOWN_DURATION_LISTEN_THRESHOLD_MS = 30_000L
        const val MAX_LISTEN_THRESHOLD_MS = 4 * 60_000L
        const val REPEAT_REWIND_POSITION_MS = 5_000L
        const val REPEAT_MIN_PRIOR_POSITION_MS = 15_000L
        private const val MAX_LOGS = 200

        fun listenThresholdMs(
            durationMs: Long?,
            mode: ScrobbleMode = ScrobbleMode.STANDARD_LASTFM,
        ): Long {
            if (durationMs == null || durationMs <= 0L) return MIN_PLAYED_FOR_LISTEN_MS
            return when (mode) {
                ScrobbleMode.STANDARD_LASTFM ->
                    minOf(durationMs / 2L, MAX_LISTEN_THRESHOLD_MS).coerceAtLeast(MIN_PLAYED_FOR_LISTEN_MS)
                ScrobbleMode.RELAXED_30S ->
                    MIN_PLAYED_FOR_LISTEN_MS
            }
        }
    }
}
