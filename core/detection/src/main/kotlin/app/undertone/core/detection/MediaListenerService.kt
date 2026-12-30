package app.undertone.core.detection

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.undertone.core.model.RawPlayback
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Observes active MediaSessions from music apps using NotificationListenerService privileges.
 * INTENTIONALLY DOES NOT read notification contents — [onNotificationPosted] is empty.
 */
class MediaListenerService : NotificationListenerService(), KoinComponent {
    private val coordinator: DetectionCoordinator by inject()
    private val thread = HandlerThread("undertone-media-listener").apply { start() }
    private val handler = Handler(thread.looper)
    private val controllers = LinkedHashMap<MediaSession.Token, TrackedController>()
    private var sessionManager: MediaSessionManager? = null
    private val component by lazy { ComponentName(this, MediaListenerService::class.java) }
    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            val manager = sessionManager
            if (manager != null) {
                runCatching { syncControllers(manager.getActiveSessions(component)) }
            }
            handler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list ->
            handler.post { syncControllers(list.orEmpty()) }
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val manager = getSystemService(MediaSessionManager::class.java)
        sessionManager = manager
        coordinator.onListenerConnected()
        try {
            manager.addOnActiveSessionsChangedListener(activeSessionsListener, component, handler)
            handler.post { syncControllers(manager.getActiveSessions(component)) }
            handler.removeCallbacks(heartbeatRunnable)
            handler.postDelayed(heartbeatRunnable, HEARTBEAT_INTERVAL_MS)
        } catch (_: SecurityException) {
            coordinator.onPermissionLost()
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        handler.removeCallbacks(heartbeatRunnable)
        sessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        handler.post {
            controllers.values.forEach { it.release() }
            controllers.clear()
            coordinator.onAllSessionsGone()
        }
        // Some OEM ROMs unbind temporarily under memory pressure; politely request rebind.
        requestRebind(component)
    }

    /** INTENTIONALLY EMPTY: Undertone never reads user notifications or messages. */
    override fun onNotificationPosted(sbn: StatusBarNotification?) = Unit

    override fun onDestroy() {
        handler.removeCallbacks(heartbeatRunnable)
        sessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        controllers.values.forEach { it.release() }
        controllers.clear()
        thread.quitSafely()
        super.onDestroy()
    }

    private fun syncControllers(active: List<MediaController>) {
        val activeTokens = active.map { it.sessionToken }.toSet()
        val iterator = controllers.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in activeTokens) {
                entry.value.release()
                iterator.remove()
            }
        }
        for (controller in active) {
            // R6: Ignore our own preview player package directly at the source too.
            if (controller.packageName == packageName) continue
            if (controller.sessionToken !in controllers) {
                val tracked = TrackedController(controller, handler) {
                    emitSnapshot()
                }
                controllers[controller.sessionToken] = tracked
            }
        }
        emitSnapshot()
    }

    private fun emitSnapshot() {
        val now = SystemClock.elapsedRealtime()
        val snapshots = controllers.values.map { it.snapshot(now) }
        coordinator.onActiveSessionsChanged(snapshots)
    }

    private class TrackedController(
        private val controller: MediaController,
        handler: Handler,
        private val onChanged: () -> Unit,
    ) {
        private val callback = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) = onChanged()
            override fun onPlaybackStateChanged(state: PlaybackState?) = onChanged()
            override fun onSessionDestroyed() = onChanged()
        }

        init {
            controller.registerCallback(callback, handler)
        }

        fun snapshot(observedAtElapsedMs: Long): RawPlayback =
            snapshotController(controller, observedAtElapsedMs)

        fun release() {
            runCatching { controller.unregisterCallback(callback) }
        }
    }

    companion object {
        private const val HEARTBEAT_INTERVAL_MS = 10_000L

        fun snapshotController(
            controller: MediaController,
            observedAtElapsedMs: Long,
        ): RawPlayback {
            val md = controller.metadata
            val pb = controller.playbackState
            val duration = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L }
            val dump = buildMetadataDump(md)

            return RawPlayback(
                pkg = controller.packageName,
                sessionTag = controller.tag.orEmpty().ifBlank { "default" },
                title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                    ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM),
                albumArtist = md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                durationMs = duration,
                mediaId = md?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID),
                playbackStateCode = pb?.state ?: PlaybackState.STATE_NONE,
                positionMs = pb?.position?.coerceAtLeast(0L) ?: 0L,
                positionUpdatedAtElapsedMs = pb?.lastPositionUpdateTime ?: observedAtElapsedMs,
                speed = pb?.playbackSpeed ?: 1f,
                observedAtElapsedMs = observedAtElapsedMs,
                rawMetadataDump = dump,
            )
        }

        private fun buildMetadataDump(md: MediaMetadata?): Map<String, String> {
            if (md == null) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for (key in md.keySet().sorted()) {
                val str = md.getString(key)
                if (str != null) {
                    out[key] = str.take(120)
                } else {
                    val lng = runCatching { md.getLong(key) }.getOrNull()
                    if (lng != null && lng != 0L) {
                        out[key] = lng.toString()
                    }
                }
            }
            return out
        }

        fun pollActiveSessionsNow(
            context: Context,
            coordinator: DetectionCoordinator,
        ): Boolean {
            if (!PermissionHelper.hasNotificationListenerAccess(context)) return false
            val manager = context.getSystemService(MediaSessionManager::class.java) ?: return false
            val component = ComponentName(context, MediaListenerService::class.java)
            val active = runCatching { manager.getActiveSessions(component) }.getOrNull() ?: return false
            val now = SystemClock.elapsedRealtime()
            val snapshots = active
                .filter { it.packageName != context.packageName }
                .map { snapshotController(it, now) }
            if (!coordinator.labSnapshot.value.listenerConnected) {
                coordinator.onListenerConnected()
            }
            coordinator.onActiveSessionsChanged(snapshots)
            return true
        }
    }
}
