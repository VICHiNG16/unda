package app.undertone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.undertone.core.data.local.UserPreferencesDataSource
import app.undertone.core.detection.DetectionCoordinator
import app.undertone.core.detection.MediaListenerService
import app.undertone.core.detection.PermissionHelper
import app.undertone.core.domain.repository.AuthRepository
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.domain.repository.OutboxRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.domain.repository.SocialRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Lightweight user-controlled foreground service that:
 * 1) Keeps MediaListenerService bound & flushes the listening outbox when the app is closed.
 * 2) Polls for new chat/group messages and incoming friend requests and posts native notifications.
 */
class UndaBackgroundService : Service(), KoinComponent {
    private val authRepository: AuthRepository by inject()
    private val friendsRepository: FriendsRepository by inject()
    private val outboxRepository: OutboxRepository by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val socialRepository: SocialRepository by inject()
    private val prefs: UserPreferencesDataSource by inject()
    private val coordinator: DetectionCoordinator by inject()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private var pollJob: Job? = null
    private var lastSubtitle: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
        startInForeground("Syncing listening presence")
        startLoops()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground(lastSubtitle ?: "Syncing listening presence")
        startLoops()
        return START_STICKY
    }

    override fun onDestroy() {
        pollJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(subtitle: String) {
        lastSubtitle = subtitle
        val notif = buildForegroundNotification(subtitle)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID_LIVE_SYNC,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIF_ID_LIVE_SYNC, notif)
            }
        }
    }

    private fun updateForegroundSubtitle(subtitle: String) {
        if (subtitle == lastSubtitle) return
        lastSubtitle = subtitle
        if (!PermissionHelper.hasPostNotificationsPermission(this)) return
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIF_ID_LIVE_SYNC, buildForegroundNotification(subtitle))
        }
    }

    private fun buildForegroundNotification(subtitle: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_LIVE_SYNC)
            .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setContentTitle("Unda is active in background")
            .setContentText(subtitle)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pi)
            .build()
    }

    private fun startLoops() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            var tick = 0
            while (true) {
                val privacy = runCatching { settingsRepository.privacySettings.first() }.getOrNull()
                if (privacy?.backgroundSyncEnabled == false) {
                    stopSelf()
                    break
                }

                // Update ongoing notification subtitle from active session snapshot
                val active = coordinator.labSnapshot.value.activeSessions
                    .firstOrNull { it.isPrimary && !it.title.isNullOrBlank() }
                    ?: coordinator.labSnapshot.value.activeSessions.firstOrNull { !it.title.isNullOrBlank() }
                val subtitle = if (active != null && !active.title.isNullOrBlank()) {
                    val artistPart = active.artist?.takeIf { it.isNotBlank() }?.let { " - $it" }.orEmpty()
                    "${active.title}$artistPart"
                } else {
                    "Listening for active music apps"
                }
                updateForegroundSubtitle(subtitle)

                // Periodically nudge MediaListenerService rebind if access is granted
                if (tick % 5 == 0 && PermissionHelper.hasNotificationListenerAccess(this@UndaBackgroundService)) {
                    runCatching {
                        NotificationListenerService.requestRebind(
                            ComponentName(this@UndaBackgroundService, MediaListenerService::class.java),
                        )
                    }
                }

                // Flush queued track changes / listens
                val user = runCatching { authRepository.currentUser.first() }.getOrNull()
                if (user != null) {
                    runCatching { outboxRepository.flushNow() }
                    if (privacy?.pushNotificationsEnabled != false &&
                        PermissionHelper.hasPostNotificationsPermission(this@UndaBackgroundService)
                    ) {
                        pollAndNotify()
                    }
                }

                tick++
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private suspend fun pollAndNotify() {
        val (baselineInit, roomTsJson, reqIdsJson) = runCatching {
            prefs.getNotificationWatermarks()
        }.getOrDefault(Triple(false, "{}", "[]"))

        val prevRoomTs = mutableMapOf<String, Long>()
        runCatching {
            json.parseToJsonElement(roomTsJson).jsonObject.forEach { (k, v) ->
                v.jsonPrimitive.longOrNull?.let { prevRoomTs[k] = it }
            }
        }
        val prevReqIds = mutableSetOf<String>()
        runCatching {
            json.parseToJsonElement(reqIdsJson).jsonArray.forEach { el ->
                prevReqIds.add(el.jsonPrimitive.content)
            }
        }

        val roomsResult = socialRepository.listChatRooms()
        val reqsResult = friendsRepository.listRequests()
        if (roomsResult.isFailure && reqsResult.isFailure) return

        val nextRoomTs = prevRoomTs.toMutableMap()
        val nextReqIds = mutableSetOf<String>()

        roomsResult.onSuccess { rooms ->
            rooms.forEach { room ->
                val lastTs = room.lastMessageAtEpochMs
                val oldTs = prevRoomTs[room.roomId] ?: 0L
                val isCurrentlyOpenInForeground =
                    isAppInForeground && activeOpenRoomId == room.roomId
                if (baselineInit && room.unreadCount > 0 && lastTs > oldTs && !isCurrentlyOpenInForeground) {
                    val preview = room.lastMessagePreview.ifBlank { "Sent a message" }
                    showMessageNotification(room.roomId, room.title.ifBlank { "New message" }, preview)
                }
                if (lastTs > (nextRoomTs[room.roomId] ?: 0L)) {
                    nextRoomTs[room.roomId] = lastTs
                }
            }
        }

        reqsResult.onSuccess { reqs ->
            val incoming = reqs.filter { it.incoming }
            incoming.forEach { req ->
                nextReqIds.add(req.userId)
                if (baselineInit && req.userId !in prevReqIds) {
                    val name = req.displayName?.takeIf { it.isNotBlank() } ?: "@${req.username}"
                    showFriendRequestNotification(req.userId, name, req.username)
                }
            }
        }

        val serializedRooms = buildJsonObject {
            nextRoomTs.forEach { (k, v) -> put(k, v) }
        }.toString()
        val serializedReqs = buildJsonArray {
            nextReqIds.forEach { add(it) }
        }.toString()
        runCatching {
            prefs.setNotificationWatermarks(
                baselineInit = true,
                roomTimestampsJson = serializedRooms,
                requestUserIdsJson = serializedReqs,
            )
        }
    }

    private fun showMessageNotification(roomId: String, title: String, preview: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ROOM_ID, roomId)
        }
        val pi = PendingIntent.getActivity(
            this,
            roomId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_MESSAGES)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pi)
            .build()
        runCatching {
            NotificationManagerCompat.from(this).notify(roomId.hashCode(), notification)
        }
    }

    private fun showFriendRequestNotification(userId: String, displayName: String, username: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_FRIENDS_REQUESTS, true)
        }
        val pi = PendingIntent.getActivity(
            this,
            ("req_$userId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_FRIEND_REQUESTS)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle("New friend request")
            .setContentText("$displayName (@$username) wants to connect on Unda")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setContentIntent(pi)
            .build()
        runCatching {
            NotificationManagerCompat.from(this).notify(("req_$userId").hashCode(), notification)
        }
    }

    companion object {
        const val CHANNEL_LIVE_SYNC = "unda_live_sync"
        const val CHANNEL_MESSAGES = "unda_messages"
        const val CHANNEL_FRIEND_REQUESTS = "unda_friend_requests"
        const val EXTRA_OPEN_ROOM_ID = "extra_open_room_id"
        const val EXTRA_OPEN_FRIENDS_REQUESTS = "extra_open_friends_requests"
        private const val ACTION_STOP = "app.undertone.action.STOP_BACKGROUND_SERVICE"
        private const val NOTIF_ID_LIVE_SYNC = 4100
        private const val POLL_INTERVAL_MS = 12_000L

        @Volatile
        var isAppInForeground: Boolean = false

        @Volatile
        var activeOpenRoomId: String? = null

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_LIVE_SYNC,
                    "Background sync",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Keeps listening presence synced while Unda runs in the background."
                    setShowBadge(false)
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_MESSAGES,
                    "Messages",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Notifications for new direct and group messages."
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_FRIEND_REQUESTS,
                    "Friend requests",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Notifications for incoming friend requests."
                },
            )
        }

        fun syncServiceState(context: Context, enabled: Boolean) {
            ensureChannels(context)
            runCatching {
                val intent = Intent(context, UndaBackgroundService::class.java)
                if (enabled) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.stopService(intent)
                }
            }
        }

        fun postTestMessageNotification(context: Context) {
            ensureChannels(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                9901,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("[Test] New message")
                .setContentText("Push notifications for messages are working on this device.")
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(pi)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(9901, notification)
            }
        }

        fun postTestFriendRequestNotification(context: Context) {
            ensureChannels(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_FRIENDS_REQUESTS, true)
            }
            val pi = PendingIntent.getActivity(
                context,
                9902,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_FRIEND_REQUESTS)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle("[Test] New friend request")
                .setContentText("@unda_tester wants to connect on Unda")
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .setContentIntent(pi)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(9902, notification)
            }
        }
    }
}
