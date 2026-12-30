package app.undertone.core.data.repository

import android.content.Context
import android.os.PowerManager
import app.undertone.core.data.local.CachedFeedEntity
import app.undertone.core.data.local.FeedCacheDao
import app.undertone.core.data.local.LocalListenDao
import app.undertone.core.data.local.LocalListenEntity
import app.undertone.core.data.local.OutboxDao
import app.undertone.core.data.local.PackageOverrideDao
import app.undertone.core.data.local.PackageOverrideEntity
import app.undertone.core.data.local.UserPreferencesDataSource
import app.undertone.core.data.supabase.AuthCallbackParser
import app.undertone.core.data.supabase.ParsedAuthInput
import app.undertone.core.data.supabase.SupabaseOutboxTransport
import app.undertone.core.data.supabase.SupabaseProvider
import app.undertone.core.data.sync.OutboxFlushCoordinator
import app.undertone.core.data.sync.OutboxSyncWorker
import app.undertone.core.domain.FeedStatusCalculator
import app.undertone.core.domain.repository.AuthRepository
import app.undertone.core.domain.repository.FeedRepository
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.domain.repository.OutboxRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.model.AppRemoteConfig
import app.undertone.core.model.CompletedListen
import app.undertone.core.model.FeedItem
import app.undertone.core.model.FeedPage
import app.undertone.core.model.FeedReactionSummary
import app.undertone.core.model.FriendRequestItem
import app.undertone.core.model.FriendSummary
import app.undertone.core.model.NowPlayingEmission
import app.undertone.core.model.TrackSummary
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.model.UserProfile
import app.undertone.core.model.UserProfileDetail
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import app.undertone.core.model.ArtistStat
import app.undertone.core.model.ListenHistoryItem
import app.undertone.core.model.PlatformStat
import app.undertone.core.model.ScrobbleMode
import app.undertone.core.model.TopTrackStat
import app.undertone.core.model.UserListeningStats
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.providers.builtin.OTP
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

private data class ArtworkHit(
    val album: String? = null,
    val coverUrl: String? = null,
    val itunesId: Long? = null,
    val itunesTrackUrl: String? = null,
)

private object PublicArtworkLookup {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, ArtworkHit>()

    suspend fun lookup(artist: String, title: String): ArtworkHit? {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return null
        val key = "${cleanArtist.lowercase()}::${cleanTitle.lowercase()}"
        cache[key]?.let { return it }

        return withContext(Dispatchers.IO) {
            runCatching {
                val query = URLEncoder.encode("$cleanArtist $cleanTitle".trim(), Charsets.UTF_8.name())
                val conn = (URL("https://itunes.apple.com/search?entity=song&limit=1&term=$query").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                }
                val body = try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.bufferedReader().use { it.readText() }
                    } else {
                        return@runCatching null
                    }
                } finally {
                    conn.disconnect()
                }
                val first = json.parseToJsonElement(body)
                    .jsonObject["results"]
                    ?.jsonArray
                    ?.firstOrNull()
                    ?.jsonObject
                    ?: return@runCatching null
                val rawArt = first["artworkUrl100"]?.jsonPrimitive?.contentOrNull
                val cover = rawArt?.replace("100x100bb", "300x300bb")
                val hit = ArtworkHit(
                    album = first["collectionName"]?.jsonPrimitive?.contentOrNull,
                    coverUrl = cover,
                    itunesId = first["trackId"]?.jsonPrimitive?.longOrNull,
                    itunesTrackUrl = first["trackViewUrl"]?.jsonPrimitive?.contentOrNull,
                )
                cache[key] = hit
                hit
            }.getOrNull()
        }
    }
}

class OutboxRepositoryImpl(
    private val context: Context,
    outboxDao: OutboxDao,
    prefs: UserPreferencesDataSource,
    supabaseClient: SupabaseClient?,
    private val localListenDao: LocalListenDao? = null,
) : OutboxRepository {
    private val artworkScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val coordinator = OutboxFlushCoordinator(
        dao = outboxDao,
        transport = SupabaseOutboxTransport(supabaseClient),
        deviceIdProvider = { prefs.getOrCreateDeviceId() },
        seqProvider = { prefs.nextDeviceSeq() },
        scheduleBackgroundRetry = { OutboxSyncWorker.enqueue(context) },
    )

    override suspend fun enqueueNowPlaying(emission: NowPlayingEmission) {
        coordinator.enqueueNowPlaying(emission)
    }

    override suspend fun enqueueListen(listen: CompletedListen, playedAtEpochMs: Long) {
        val dao = localListenDao
        if (dao != null) {
            dao.insert(
                LocalListenEntity(
                    playedAtEpochMs = playedAtEpochMs,
                    pkg = listen.pkg,
                    sourceApp = listen.sourceApp,
                    title = listen.title,
                    artist = listen.artist,
                    album = listen.album,
                    durationMs = listen.durationMs,
                    playedMs = listen.playedMs,
                ),
            )
            artworkScope.launch {
                val hit = PublicArtworkLookup.lookup(listen.artist, listen.title) ?: return@launch
                dao.updateArtwork(
                    playedAtEpochMs = playedAtEpochMs,
                    album = hit.album ?: listen.album,
                    coverUrl = hit.coverUrl,
                    itunesId = hit.itunesId,
                    itunesTrackUrl = hit.itunesTrackUrl,
                )
            }
        }
        coordinator.enqueueListen(listen, playedAtEpochMs)
    }

    override suspend fun flushNow(): Boolean {
        val wakeLock = runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "unda:outbox_flush")?.apply {
                setReferenceCounted(false)
                acquire(12_000L)
            }
        }.getOrNull()
        return try {
            coordinator.flushNow()
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
        }
    }
}

class AuthRepositoryImpl(
    private val client: SupabaseClient?,
    private val prefs: UserPreferencesDataSource? = null,
    private val localListenDao: LocalListenDao? = null,
) : AuthRepository {
    private val localDemoUser = MutableStateFlow<UserProfile?>(null)
    private val profileRefreshTrigger = MutableStateFlow(0)

    override val isBackendConfigured: Boolean get() = SupabaseProvider.isConfigured && client != null

    override val currentUser: Flow<UserProfile?> =
        client?.let { sb ->
            combine(sb.auth.sessionStatus, profileRefreshTrigger) { status, _ -> status }.map { status ->
                when (status) {
                    is SessionStatus.Authenticated -> {
                        val user = status.session.user
                        if (user != null) {
                            val profile = runCatching {
                                sb.from("profiles")
                                    .select { filter { eq("id", user.id) } }
                                    .decodeSingleOrNull<ProfileDto>()
                            }.getOrNull()
                            if (profile != null) {
                                UserProfile(
                                    id = profile.id,
                                    username = profile.username,
                                    displayName = profile.displayName,
                                    sharing = profile.sharing == 1,
                                    ghostUntilEpochMs = profile.ghostUntil?.let {
                                        runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull()
                                    },
                                    historyDays = profile.historyDays,
                                    bio = profile.bio.orEmpty(),
                                    vibeTag = profile.vibeTag.orEmpty(),
                                    anthem = profile.anthemTrack?.toAnthemTrackOrNull(),
                                    favoriteTracks = profile.favoriteTracks
                                        ?.mapNotNull { (it as? JsonObject)?.toTrackSummaryOrNull() }
                                        .orEmpty(),
                                )
                            } else {
                                UserProfile(
                                    id = user.id,
                                    username = user.email?.substringBefore("@").orEmpty().ifBlank { "user" },
                                    displayName = null,
                                )
                            }
                        } else null
                    }
                    else -> null
                }
            }
        } ?: localDemoUser

    private fun <T> Result<T>.mapAuthError(): Result<T> = fold(
        onSuccess = { Result.success(it) },
        onFailure = { Result.failure(IllegalStateException(AuthCallbackParser.friendlyErrorMessage(it), it)) },
    )

    override suspend fun signUpWithEmailPassword(
        email: String,
        password: String,
        username: String?,
    ): Result<Boolean> = runCatching {
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        val trimmedEmail = email.trim()
        val trimmedUsername = username?.trim()
        val response = sb.functions.invoke(
            "register-account",
            buildJsonObject {
                put("email", trimmedEmail)
                put("password", password)
                if (!trimmedUsername.isNullOrBlank()) {
                    put("username", trimmedUsername)
                }
            },
        )
        if (!response.status.isSuccess()) {
            val errBody = response.bodyAsText()
            if (errBody.contains("email_exists", ignoreCase = true)) {
                val signInAttempt = runCatching {
                    sb.auth.signInWith(Email) {
                        this.email = trimmedEmail
                        this.password = password
                    }
                }
                if (signInAttempt.isSuccess) {
                    prefs?.setDemoModeEnabled(false)
                    profileRefreshTrigger.value += 1
                    return@runCatching true
                }
            }
            error(errBody)
        }
        sb.auth.signInWith(Email) {
            this.email = trimmedEmail
            this.password = password
        }
        prefs?.setDemoModeEnabled(false)
        profileRefreshTrigger.value += 1
        true
    }.mapAuthError()

    override suspend fun signInWithEmailPassword(email: String, password: String): Result<Unit> = runCatching {
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        val identifier = email.trim()
        if (identifier.contains('@') && !identifier.startsWith('@')) {
            sb.auth.signInWith(Email) {
                this.email = identifier
                this.password = password
            }
        } else {
            val response = sb.functions.invoke(
                "login-account",
                buildJsonObject {
                    put("identifier", identifier)
                    put("password", password)
                },
            )
            val body = response.bodyAsText()
            if (!response.status.isSuccess()) {
                error(body)
            }
            val json = Json { ignoreUnknownKeys = true }.parseToJsonElement(body).jsonObject
            val accessToken = json["access_token"]?.jsonPrimitive?.contentOrNull
                ?: error("Missing access token")
            val refreshToken = json["refresh_token"]?.jsonPrimitive?.contentOrNull
                ?: error("Missing refresh token")
            sb.auth.importAuthToken(
                accessToken = accessToken,
                refreshToken = refreshToken,
                retrieveUser = true,
                autoRefresh = true,
            )
        }
        prefs?.setDemoModeEnabled(false)
        profileRefreshTrigger.value += 1
    }.mapAuthError()

    override suspend fun requestEmailOtp(email: String): Result<Unit> = runCatching {
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        sb.auth.signInWith(OTP, redirectUrl = AuthCallbackParser.ANDROID_AUTH_BRIDGE_URL) {
            this.email = email.trim()
        }
    }.mapAuthError()

    override suspend fun requestPasswordReset(email: String): Result<Unit> = runCatching {
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        sb.auth.resetPasswordForEmail(
            email = email.trim(),
            redirectUrl = AuthCallbackParser.ANDROID_RECOVERY_BRIDGE_URL,
        )
    }.mapAuthError()

    override suspend fun updatePassword(newPassword: String): Result<Unit> = runCatching {
        require(newPassword.length >= 6) { "Password must be at least 6 characters." }
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        sb.auth.updateUser {
            password = newPassword
        }
        profileRefreshTrigger.value += 1
    }.mapAuthError()

    override suspend fun importAuthCallback(rawUri: String): Result<Boolean> = runCatching {
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        when (val parsed = AuthCallbackParser.parse(rawUri)) {
            is ParsedAuthInput.SessionTokens -> {
                sb.auth.importAuthToken(
                    accessToken = parsed.accessToken,
                    refreshToken = parsed.refreshToken,
                    retrieveUser = true,
                    autoRefresh = true,
                )
            }
            is ParsedAuthInput.VerifyTokenHash -> {
                sb.auth.verifyEmailOtp(type = parsed.otpType, tokenHash = parsed.tokenHash)
            }
            is ParsedAuthInput.PlainOtpCode -> {
                throw IllegalArgumentException("Invalid sign-in link.")
            }
        }
        prefs?.setDemoModeEnabled(false)
        profileRefreshTrigger.value += 1
        AuthCallbackParser.isPasswordRecoveryCallback(rawUri)
    }.mapAuthError()

    override suspend fun verifyEmailOtp(email: String, token: String): Result<Unit> = runCatching {
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        when (val parsed = AuthCallbackParser.parse(token)) {
            is ParsedAuthInput.SessionTokens -> {
                sb.auth.importAuthToken(
                    accessToken = parsed.accessToken,
                    refreshToken = parsed.refreshToken,
                    retrieveUser = true,
                    autoRefresh = true,
                )
            }
            is ParsedAuthInput.VerifyTokenHash -> {
                sb.auth.verifyEmailOtp(type = parsed.otpType, tokenHash = parsed.tokenHash)
            }
            is ParsedAuthInput.PlainOtpCode -> {
                val trimmedEmail = email.trim()
                val types = listOf(OtpType.Email.EMAIL, OtpType.Email.SIGNUP, OtpType.Email.MAGIC_LINK)
                var lastError: Throwable? = null
                var verified = false
                for (t in types) {
                    val attempt = runCatching {
                        sb.auth.verifyEmailOtp(type = t, email = trimmedEmail, token = parsed.code)
                    }
                    if (attempt.isSuccess) {
                        verified = true
                        break
                    }
                    lastError = attempt.exceptionOrNull()
                }
                if (!verified) {
                    throw lastError ?: IllegalStateException("Invalid OTP code.")
                }
            }
        }
        prefs?.setDemoModeEnabled(false)
        profileRefreshTrigger.value += 1
    }.mapAuthError()

    override suspend fun signInWithGoogleOAuth(): Result<Unit> = runCatching {
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        sb.auth.signInWith(Google, redirectUrl = AuthCallbackParser.ANDROID_AUTH_BRIDGE_URL)
    }.mapAuthError()

    override suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String?): Result<Unit> = runCatching {
        val sb = client ?: error("Supabase backend is not configured in local.properties")
        sb.auth.signInWith(IDToken) {
            this.idToken = idToken
            provider = Google
            nonce = rawNonce
        }
        prefs?.setDemoModeEnabled(false)
        profileRefreshTrigger.value += 1
    }.mapAuthError()

    override suspend fun checkUsernameAvailable(username: String): Result<Boolean> = runCatching {
        val sb = client ?: return@runCatching username.matches(Regex("^[a-zA-Z0-9_.]{3,24}$"))
        sb.postgrest.rpc("check_username_available", buildJsonObject { put("p_username", username) })
            .decodeAs<Boolean>()
    }

    override suspend fun completeProfile(username: String, displayName: String?): Result<UserProfile> = runCatching {
        val sb = client ?: error("Supabase backend is not configured.")
        val dto = sb.postgrest.rpc(
            "ensure_profile",
            buildJsonObject {
                put("p_username", username)
                if (displayName != null) put("p_display_name", displayName)
            },
        ).decodeAs<ProfileDto>()
        profileRefreshTrigger.value += 1
        UserProfile(
            id = dto.id,
            username = dto.username,
            displayName = dto.displayName,
            sharing = dto.sharing == 1,
            historyDays = dto.historyDays,
            bio = dto.bio.orEmpty(),
            vibeTag = dto.vibeTag.orEmpty(),
            anthem = dto.anthemTrack?.toAnthemTrackOrNull(),
            favoriteTracks = dto.favoriteTracks
                ?.mapNotNull { (it as? JsonObject)?.toTrackSummaryOrNull() }
                .orEmpty(),
        )
    }.mapAuthError()

    override suspend fun signOut(): Result<Unit> = runCatching {
        client?.auth?.signOut()
        localDemoUser.value = null
    }

    override suspend fun deleteAccount(): Result<Unit> = runCatching {
        val sb = client ?: return@runCatching
        sb.functions.invoke("delete-account")
        runCatching { sb.auth.signOut(io.github.jan.supabase.auth.SignOutScope.LOCAL) }
        localDemoUser.value = null
    }

    override suspend fun exportMyData(): Result<String> = runCatching {
        val sb = client
        if (sb == null || sb.auth.currentUserOrNull() == null) {
            val rows = localListenDao?.getAll().orEmpty()
            val arr = JsonArray(
                rows.map { row ->
                    buildJsonObject {
                        put("played_at", Instant.fromEpochMilliseconds(row.playedAtEpochMs).toString())
                        put("pkg", row.pkg)
                        put("source_app", row.sourceApp)
                        put("title", row.title)
                        put("artist", row.artist)
                        row.album?.let { put("album", it) }
                        row.durationMs?.let { put("duration_ms", it) }
                        put("played_ms", row.playedMs)
                    }
                },
            )
            return@runCatching buildJsonObject {
                put("mode", "local")
                put("listens", arr)
            }.toString()
        }
        sb.postgrest.rpc("export_my_data").data
    }
}

@Serializable
private data class ProfileDto(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String? = null,
    val sharing: Int = 1,
    @SerialName("ghost_until") val ghostUntil: String? = null,
    @SerialName("history_days") val historyDays: Int = 30,
    val bio: String? = null,
    @SerialName("vibe_tag") val vibeTag: String? = null,
    @SerialName("anthem_track") val anthemTrack: JsonObject? = null,
    @SerialName("favorite_tracks") val favoriteTracks: JsonArray? = null,
)

@Serializable
private data class FeedReactionRowDto(
    @SerialName("target_user_id") val targetUserId: String,
    @SerialName("raw_key_hex") val rawKeyHex: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("sender_username") val senderUsername: String = "",
    val emoji: String = "",
)

@Serializable
private data class FeedRowDto(
    @SerialName("user_id") val userId: String,
    val username: String,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_path") val avatarPath: String? = null,
    @SerialName("track_id") val trackId: String? = null,
    val title: String,
    val artist: String,
    val album: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("deezer_id") val deezerId: Long? = null,
    @SerialName("itunes_id") val itunesId: Long? = null,
    @SerialName("itunes_track_url") val itunesTrackUrl: String? = null,
    val isrc: String? = null,
    @SerialName("raw_key_hex") val rawKeyHex: String = "",
    @SerialName("source_app") val sourceApp: String = "other",
    val state: Int = 0,
    @SerialName("started_at") val startedAt: String,
    @SerialName("expected_end_at") val expectedEndAt: String? = null,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("server_now") val serverNow: String,
)

@Serializable
private data class AppConfigDto(
    @SerialName("min_supported_version") val minSupportedVersion: Int = 1,
    @SerialName("kill_switch") val killSwitch: Boolean = false,
    @SerialName("kill_switch_message") val killSwitchMessage: String? = null,
)

private fun FeedRowDto.toFeedItem(serverNowMs: Long): FeedItem {
    val started = runCatching { Instant.parse(startedAt).toEpochMilliseconds() }.getOrDefault(serverNowMs)
    val expectedEnd = expectedEndAt?.let { runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull() }
    val updated = runCatching { Instant.parse(updatedAt).toEpochMilliseconds() }.getOrDefault(serverNowMs)
    return FeedStatusCalculator.enrich(
        item = FeedItem(
            userId = userId,
            username = username,
            displayName = displayName,
            avatarUrl = avatarPath,
            track = TrackSummary(
                id = trackId,
                title = title,
                artist = artist,
                album = album,
                coverUrl = coverUrl,
                durationMs = durationMs,
                deezerId = deezerId,
                itunesId = itunesId,
                isrc = isrc,
                itunesTrackUrl = itunesTrackUrl,
            ),
            rawKeyHex = rawKeyHex,
            sourceApp = sourceApp,
            stateCode = state,
            startedAtEpochMs = started,
            expectedEndAtEpochMs = expectedEnd,
            updatedAtEpochMs = updated,
        ),
        serverNowEpochMs = serverNowMs,
    )
}

private fun <T> Result<T>.mapSocialError(): Result<T> = fold(
    onSuccess = { Result.success(it) },
    onFailure = { err ->
        val m = err.message.orEmpty().lowercase()
        val friendly = when {
            "cannot_friend_self" in m -> "You cannot send a friend request to yourself."
            "already_friends" in m -> "You are already friends."
            "cannot_accept_own_request" in m -> "You sent this request. Waiting for your friend to accept."
            "invalid_or_expired_invite" in m -> "This invite code is invalid or has expired."
            "user_not_found" in m -> "User not found."
            "blocked" in m -> "Action unavailable."
            else -> err.message?.lineSequence()?.firstOrNull()?.take(160) ?: "Something went wrong."
        }
        Result.failure(IllegalStateException(friendly, err))
    },
)

class FeedRepositoryImpl(
    private val client: SupabaseClient?,
    private val feedCacheDao: FeedCacheDao,
    private val prefs: UserPreferencesDataSource,
) : FeedRepository {
    override suspend fun getCachedFeed(): List<FeedItem> = runCatching {
        val now = System.currentTimeMillis()
        feedCacheDao.getAll().map { FeedStatusCalculator.enrich(it.toFeedItem(), now) }
    }.getOrDefault(emptyList())

    override suspend fun getFeed(): Result<FeedPage> = getFeedInternal(sinceEpochMs = null)

    override suspend fun getFeedChanges(sinceEpochMs: Long): Result<FeedPage> =
        getFeedInternal(sinceEpochMs = sinceEpochMs)

    private suspend fun getFeedInternal(sinceEpochMs: Long?): Result<FeedPage> = runCatching {
        val sb = client
        if (sb == null || sb.auth.currentUserOrNull() == null) {
            return@runCatching FeedPage(
                items = emptyList(),
                serverNowEpochMs = System.currentTimeMillis(),
                isDemo = false,
            )
        }

        val rows = if (sinceEpochMs == null) {
            sb.postgrest.rpc("get_feed").decodeList<FeedRowDto>()
        } else {
            sb.postgrest.rpc(
                "get_feed_changes",
                buildJsonObject { put("p_since", Instant.fromEpochMilliseconds(sinceEpochMs).toString()) },
            ).decodeList<FeedRowDto>()
        }

        val serverNow = rows.firstOrNull()?.serverNow?.let { Instant.parse(it).toEpochMilliseconds() }
            ?: System.currentTimeMillis()

        val mapped = rows.map { dto -> dto.toFeedItem(serverNow) }
        if (sinceEpochMs == null) {
            feedCacheDao.clearAll()
            if (mapped.isNotEmpty()) {
                feedCacheDao.upsertAll(mapped.map { it.toEntity() })
            }
        } else if (mapped.isNotEmpty()) {
            feedCacheDao.upsertAll(mapped.map { it.toEntity() })
        }

        val cached = if (sinceEpochMs != null) {
            feedCacheDao.getAll().map { FeedStatusCalculator.enrich(it.toFeedItem(), serverNow) }
        } else {
            mapped
        }
        val uid = sb.auth.currentUserOrNull()?.id.orEmpty()
        val withReactions = if (cached.isNotEmpty()) {
            val targetIds = cached.map { it.userId }.distinct()
            val rxRows = runCatching {
                sb.postgrest.rpc(
                    "get_feed_reactions",
                    buildJsonObject {
                        put("p_target_users", kotlinx.serialization.json.JsonArray(targetIds.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                    },
                ).decodeList<FeedReactionRowDto>()
            }.getOrDefault(emptyList())
            val rxByKey = rxRows.groupBy { "${it.targetUserId}::${it.rawKeyHex.lowercase()}" }
            cached.map { item ->
                val list = rxByKey["${item.userId}::${item.rawKeyHex.lowercase()}"].orEmpty()
                val summaries = list.groupBy { it.emoji }.map { (emoji, group) ->
                    FeedReactionSummary(
                        emoji = emoji,
                        count = group.size,
                        reactedByMe = group.any { it.senderId == uid },
                        senderUsernames = group.map { it.senderUsername },
                    )
                }
                item.copy(reactions = summaries)
            }
        } else {
            cached
        }
        FeedPage(items = withReactions, serverNowEpochMs = serverNow, isDemo = false)
    }

    override suspend fun toggleReaction(
        targetUserId: String,
        rawKeyHex: String,
        emoji: String,
    ): Result<String> = runCatching {
        val sb = client ?: return@runCatching emoji
        if (prefs.demoModeEnabled.first() || sb.auth.currentUserOrNull() == null) {
            return@runCatching emoji
        }
        sb.postgrest.rpc(
            "toggle_feed_reaction",
            buildJsonObject {
                put("p_target_user", targetUserId)
                put("p_raw_key_hex", rawKeyHex)
                put("p_emoji", emoji)
            },
        ).decodeAs<String>()
    }.mapSocialError()

    override suspend fun reportWrongMatch(
        rawKeyHex: String,
        rawArtist: String,
        rawTitle: String,
        reportedTrackId: String?,
        note: String,
    ): Result<Unit> = runCatching {
        val sb = client ?: return@runCatching
        sb.postgrest.rpc(
            "report_wrong_match",
            buildJsonObject {
                put("p_raw_key_hex", rawKeyHex)
                put("p_raw_artist", rawArtist)
                put("p_raw_title", rawTitle)
                if (reportedTrackId != null) put("p_reported_track_id", reportedTrackId)
                put("p_note", note)
            },
        )
    }

    override suspend fun getRemoteConfig(): Result<AppRemoteConfig> = runCatching {
        val sb = client ?: return@runCatching AppRemoteConfig()
        val cfg = sb.from("app_config").select().decodeSingleOrNull<AppConfigDto>()
        AppRemoteConfig(
            minSupportedVersion = cfg?.minSupportedVersion ?: 1,
            killSwitch = cfg?.killSwitch ?: false,
            killSwitchMessage = cfg?.killSwitchMessage,
        )
    }

    private fun FeedItem.toEntity() = CachedFeedEntity(
        userId = userId,
        username = username,
        displayName = displayName,
        avatarUrl = avatarUrl,
        trackId = track.id,
        title = track.title,
        artist = track.artist,
        album = track.album,
        coverUrl = track.coverUrl,
        durationMs = track.durationMs,
        deezerId = track.deezerId,
        itunesId = track.itunesId,
        itunesTrackUrl = track.itunesTrackUrl,
        isrc = track.isrc,
        rawKeyHex = rawKeyHex,
        sourceApp = sourceApp,
        stateCode = stateCode,
        startedAtEpochMs = startedAtEpochMs,
        expectedEndAtEpochMs = expectedEndAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs,
    )

    private fun CachedFeedEntity.toFeedItem() = FeedItem(
        userId = userId,
        username = username,
        displayName = displayName,
        avatarUrl = avatarUrl,
        track = TrackSummary(
            id = trackId,
            title = title,
            artist = artist,
            album = album,
            coverUrl = coverUrl,
            durationMs = durationMs,
            deezerId = deezerId,
            itunesId = itunesId,
            isrc = isrc,
            itunesTrackUrl = itunesTrackUrl,
        ),
        rawKeyHex = rawKeyHex,
        sourceApp = sourceApp,
        stateCode = stateCode,
        startedAtEpochMs = startedAtEpochMs,
        expectedEndAtEpochMs = expectedEndAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs,
    )
}

@Serializable
private data class FriendRequestDto(
    @SerialName("user_id") val userId: String,
    val username: String,
    @SerialName("display_name") val displayName: String? = null,
    val incoming: Boolean,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
private data class ProfileDetailListenDto(
    @SerialName("played_at") val playedAt: String,
    @SerialName("played_ms") val playedMs: Long = 0L,
    @SerialName("source_app") val sourceApp: String = "other",
    @SerialName("track_id") val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("deezer_id") val deezerId: Long? = null,
    @SerialName("itunes_id") val itunesId: Long? = null,
    @SerialName("itunes_track_url") val itunesTrackUrl: String? = null,
    val isrc: String? = null,
)

@Serializable
private data class ProfileDetailArtistDto(
    @SerialName("artist_name") val artistName: String,
    val plays: Int = 0,
    @SerialName("image_url") val imageUrl: String? = null,
)

@Serializable
private data class PlatformStatDto(
    @SerialName("source_app") val sourceApp: String = "other",
    val plays: Int = 0,
)

@Serializable
private data class TopTrackStatDto(
    val plays: Int = 0,
    @SerialName("track_id") val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("deezer_id") val deezerId: Long? = null,
    @SerialName("itunes_id") val itunesId: Long? = null,
    @SerialName("itunes_track_url") val itunesTrackUrl: String? = null,
    val isrc: String? = null,
)

@Serializable
private data class ProfileDetailStatsDto(
    @SerialName("total_listens") val totalListens: Int = 0,
    @SerialName("total_listen_ms") val totalListenMs: Long = 0L,
    @SerialName("unique_tracks") val uniqueTracks: Int = 0,
    @SerialName("unique_artists") val uniqueArtists: Int = 0,
    @SerialName("streak_days") val streakDays: Int = 0,
    @SerialName("platform_breakdown") val platformBreakdown: List<PlatformStatDto> = emptyList(),
    @SerialName("top_tracks") val topTracks: List<TopTrackStatDto> = emptyList(),
)

@Serializable
private data class ProfileDetailDto(
    val profile: ProfileDto,
    @SerialName("is_friend") val isFriend: Boolean = false,
    @SerialName("now_playing") val nowPlaying: FeedRowDto? = null,
    @SerialName("recent_listens") val recentListens: List<ProfileDetailListenDto> = emptyList(),
    @SerialName("top_artists") val topArtists: List<ProfileDetailArtistDto> = emptyList(),
    val stats: ProfileDetailStatsDto? = null,
)

class FriendsRepositoryImpl(
    private val client: SupabaseClient?,
    private val prefs: UserPreferencesDataSource,
    private val localListenDao: LocalListenDao? = null,
    @Suppress("UNUSED_PARAMETER") private val outboxDao: OutboxDao? = null,
) : FriendsRepository {
    override suspend fun listFriends(): Result<List<FriendSummary>> = runCatching {
        val sb = client
        if (sb == null || sb.auth.currentUserOrNull() == null) {
            return@runCatching emptyList()
        }
        val uid = sb.auth.currentUserOrNull()!!.id
        val rows = sb.from("friend_edges")
            .select { filter { eq("user_id", uid) } }
            .decodeList<JsonObject>()
        val friendIds = rows.mapNotNull { it["friend_id"]?.toString()?.trim('"') }
        if (friendIds.isEmpty()) return@runCatching emptyList()
        sb.from("profiles")
            .select { filter { isIn("id", friendIds) } }
            .decodeList<ProfileDto>()
            .map { FriendSummary(it.id, it.username, it.displayName) }
    }

    override suspend fun listRequests(): Result<List<FriendRequestItem>> = runCatching {
        val sb = client
        if (sb == null || sb.auth.currentUserOrNull() == null) {
            return@runCatching emptyList()
        }
        sb.postgrest.rpc("get_friend_requests")
            .decodeList<FriendRequestDto>()
            .map { dto ->
                FriendRequestItem(
                    userId = dto.userId,
                    username = dto.username,
                    displayName = dto.displayName,
                    incoming = dto.incoming,
                    createdAtEpochMs = dto.createdAt?.let {
                        runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrDefault(0L)
                    } ?: 0L,
                )
            }
    }

    override suspend fun searchUsers(query: String): Result<List<FriendSummary>> = runCatching {
        val q = query.trim()
        if (q.length < 2) return@runCatching emptyList()
        val sb = client
        if (sb == null || sb.auth.currentUserOrNull() == null) {
            return@runCatching emptyList()
        }
        val safe = q.replace(Regex("[%_,()]"), "")
        if (safe.length < 2) return@runCatching emptyList()
        sb.from("profiles")
            .select {
                filter {
                    or {
                        ilike("username", "%$safe%")
                        ilike("display_name", "%$safe%")
                    }
                }
                limit(20)
            }
            .decodeList<ProfileDto>()
            .map { FriendSummary(it.id, it.username, it.displayName) }
    }

    override suspend fun sendFriendRequest(username: String): Result<Unit> = runCatching {
        val sb = client ?: return@runCatching
        sb.postgrest.rpc("send_friend_request", buildJsonObject { put("p_username", username) })
    }.mapSocialError()

    override suspend fun respondFriendRequest(userId: String, accept: Boolean): Result<Unit> = runCatching {
        val sb = client ?: return@runCatching
        sb.postgrest.rpc(
            "respond_friend_request",
            buildJsonObject {
                put("p_other_user", userId)
                put("p_accept", accept)
            },
        )
    }.mapSocialError()

    override suspend fun removeFriend(userId: String): Result<Unit> = runCatching {
        val sb = client ?: return@runCatching
        sb.postgrest.rpc("remove_friend", buildJsonObject { put("p_friend_id", userId) })
    }.mapSocialError()

    override suspend fun blockUser(userId: String): Result<Unit> = runCatching {
        val sb = client ?: return@runCatching
        sb.postgrest.rpc("block_user", buildJsonObject { put("p_target_id", userId) })
    }.mapSocialError()

    override suspend fun createInviteLink(): Result<String> = runCatching {
        val sb = client ?: return@runCatching "https://viching16.github.io/unda/i/demo-invite"
        val code = sb.postgrest.rpc("create_invite_link").decodeAs<String>()
        "https://viching16.github.io/unda/i/$code"
    }.mapSocialError()

    override suspend fun redeemInviteCode(code: String): Result<Unit> = runCatching {
        val sb = client ?: return@runCatching
        sb.postgrest.rpc("redeem_invite_link", buildJsonObject { put("p_code", code) })
    }.mapSocialError()

    override suspend fun getProfileDetail(userId: String): Result<UserProfileDetail> = runCatching {
        val sb = client
        if (sb == null || sb.auth.currentUserOrNull() == null) {
            val now = System.currentTimeMillis()
            val historyDays = prefs.privacySettings.first().historyDays
            val sinceMs = now - historyDays.toLong() * 86_400_000L
            val dao = localListenDao
            val rows = dao?.getRecent(sinceEpochMs = sinceMs, limit = 300).orEmpty().toMutableList()

            if (dao != null) {
                var enriched = 0
                for (i in rows.indices) {
                    if (enriched >= 5) break
                    val row = rows[i]
                    if (row.coverUrl.isNullOrBlank() && row.title.isNotBlank()) {
                        enriched++
                        val hit = PublicArtworkLookup.lookup(row.artist, row.title)
                        if (hit != null) {
                            dao.updateArtwork(
                                playedAtEpochMs = row.playedAtEpochMs,
                                album = hit.album ?: row.album,
                                coverUrl = hit.coverUrl,
                                itunesId = hit.itunesId,
                                itunesTrackUrl = hit.itunesTrackUrl,
                            )
                            rows[i] = row.copy(
                                album = hit.album ?: row.album,
                                coverUrl = hit.coverUrl,
                                itunesId = hit.itunesId,
                                itunesTrackUrl = hit.itunesTrackUrl,
                            )
                        }
                    }
                }
            }

            val listens = rows.map { row ->
                ListenHistoryItem(
                    playedAtEpochMs = row.playedAtEpochMs,
                    track = TrackSummary(
                        title = row.title,
                        artist = row.artist,
                        album = row.album,
                        coverUrl = row.coverUrl,
                        durationMs = row.durationMs,
                        itunesId = row.itunesId,
                        itunesTrackUrl = row.itunesTrackUrl,
                    ),
                    sourceApp = row.sourceApp,
                    playedMs = row.playedMs,
                )
            }
            val weekSinceMs = now - 7L * 86_400_000L
            val topArtistsThisWeek = listens
                .filter { it.playedAtEpochMs >= weekSinceMs && it.track.artist.isNotBlank() }
                .groupBy { it.track.artist.lowercase() }
                .values
                .sortedByDescending { it.size }
                .take(5)
                .map { group -> ArtistStat(artistName = group.first().track.artist, plays = group.size) }

            val peakHourLocal = listens
                .filter { it.playedAtEpochMs > 0L }
                .groupingBy {
                    val cal = java.util.Calendar.getInstance()
                    cal.timeInMillis = it.playedAtEpochMs
                    cal.get(java.util.Calendar.HOUR_OF_DAY)
                }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key

            val platformCounts = listens.groupingBy { it.sourceApp }.eachCount()
                .entries.sortedByDescending { it.value }
                .take(5)
                .map { PlatformStat(it.key, it.value) }
            val topTracksLocal = listens
                .filter { it.track.title.isNotBlank() }
                .groupBy { "${it.track.artist.lowercase()}::${it.track.title.lowercase()}" }
                .values
                .sortedByDescending { it.size }
                .take(5)
                .map { group -> TopTrackStat(track = group.first().track, plays = group.size) }

            val dayKeys = listens.filter { it.playedAtEpochMs > 0L }.map {
                val cal = java.util.Calendar.getInstance()
                cal.timeInMillis = it.playedAtEpochMs
                cal.get(java.util.Calendar.YEAR) * 1000 + cal.get(java.util.Calendar.DAY_OF_YEAR)
            }.distinct().sorted()
            var streak = 0
            if (dayKeys.isNotEmpty()) {
                val todayCal = java.util.Calendar.getInstance()
                val todayKey = todayCal.get(java.util.Calendar.YEAR) * 1000 + todayCal.get(java.util.Calendar.DAY_OF_YEAR)
                todayCal.add(java.util.Calendar.DAY_OF_YEAR, -1)
                val yesterdayKey = todayCal.get(java.util.Calendar.YEAR) * 1000 + todayCal.get(java.util.Calendar.DAY_OF_YEAR)
                if (dayKeys.last() >= yesterdayKey && dayKeys.last() <= todayKey) {
                    streak = 1
                    for (i in dayKeys.size - 2 downTo 0) {
                        if (dayKeys[i + 1] - dayKeys[i] == 1) streak++ else break
                    }
                }
            }

            return@runCatching UserProfileDetail(
                profile = UserProfile(
                    id = "local-me",
                    username = "local",
                    displayName = "Your listening",
                    sharing = false,
                    historyDays = historyDays,
                ),
                nowPlaying = null,
                recentListens = listens,
                topArtistsThisWeek = topArtistsThisWeek,
                stats = UserListeningStats(
                    totalListens = listens.size,
                    totalListenMs = listens.sumOf { it.playedMs },
                    uniqueTracks = listens.map { "${it.track.artist.lowercase()}::${it.track.title.lowercase()}" }.distinct().size,
                    uniqueArtists = listens.mapNotNull { it.track.artist.lowercase().takeIf(String::isNotBlank) }.distinct().size,
                    streakDays = streak,
                    peakHourLocal = peakHourLocal,
                    platformBreakdown = platformCounts,
                    topTracks = topTracksLocal,
                ),
                isFriend = false,
            )
        }
        val dto = sb.postgrest.rpc(
            "get_user_profile_detail",
            buildJsonObject { put("p_target_id", userId) },
        ).decodeAs<ProfileDetailDto>()
        val listens = dto.recentListens.map { l ->
            ListenHistoryItem(
                playedAtEpochMs = runCatching { Instant.parse(l.playedAt).toEpochMilliseconds() }.getOrDefault(0L),
                track = TrackSummary(
                    id = l.trackId,
                    title = l.title,
                    artist = l.artist,
                    album = l.album,
                    coverUrl = l.coverUrl,
                    durationMs = l.durationMs,
                    deezerId = l.deezerId,
                    itunesId = l.itunesId,
                    isrc = l.isrc,
                    itunesTrackUrl = l.itunesTrackUrl,
                ),
                sourceApp = l.sourceApp,
                playedMs = l.playedMs,
            )
        }
        val peakHourLocal = listens
            .filter { it.playedAtEpochMs > 0L }
            .groupingBy {
                val cal = java.util.Calendar.getInstance()
                cal.timeInMillis = it.playedAtEpochMs
                cal.get(java.util.Calendar.HOUR_OF_DAY)
            }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        val computedStats = if (dto.stats != null) {
            UserListeningStats(
                totalListens = dto.stats.totalListens,
                totalListenMs = dto.stats.totalListenMs,
                uniqueTracks = dto.stats.uniqueTracks,
                uniqueArtists = dto.stats.uniqueArtists,
                streakDays = dto.stats.streakDays,
                peakHourLocal = peakHourLocal,
                platformBreakdown = dto.stats.platformBreakdown.map { PlatformStat(it.sourceApp, it.plays) },
                topTracks = dto.stats.topTracks.map { t ->
                    TopTrackStat(
                        track = TrackSummary(
                            id = t.trackId,
                            title = t.title,
                            artist = t.artist,
                            album = t.album,
                            coverUrl = t.coverUrl,
                            durationMs = t.durationMs,
                            deezerId = t.deezerId,
                            itunesId = t.itunesId,
                            isrc = t.isrc,
                            itunesTrackUrl = t.itunesTrackUrl,
                        ),
                        plays = t.plays,
                    )
                },
            )
        } else {
            // Fallback when server RPC has not been updated yet: compute locally from recent listens.
            val platformCounts = listens.groupingBy { it.sourceApp }.eachCount()
                .entries.sortedByDescending { it.value }
                .take(5)
                .map { PlatformStat(it.key, it.value) }
            val topTracksLocal = listens
                .filter { it.track.title.isNotBlank() }
                .groupBy { "${it.track.artist.lowercase()}::${it.track.title.lowercase()}" }
                .values
                .sortedByDescending { it.size }
                .take(5)
                .map { group -> TopTrackStat(track = group.first().track, plays = group.size) }
            val dayKeys = listens.filter { it.playedAtEpochMs > 0L }.map {
                val cal = java.util.Calendar.getInstance()
                cal.timeInMillis = it.playedAtEpochMs
                cal.get(java.util.Calendar.YEAR) * 1000 + cal.get(java.util.Calendar.DAY_OF_YEAR)
            }.distinct().sorted()
            var streak = 0
            if (dayKeys.isNotEmpty()) {
                val todayCal = java.util.Calendar.getInstance()
                val todayKey = todayCal.get(java.util.Calendar.YEAR) * 1000 + todayCal.get(java.util.Calendar.DAY_OF_YEAR)
                todayCal.add(java.util.Calendar.DAY_OF_YEAR, -1)
                val yesterdayKey = todayCal.get(java.util.Calendar.YEAR) * 1000 + todayCal.get(java.util.Calendar.DAY_OF_YEAR)
                if (dayKeys.last() >= yesterdayKey && dayKeys.last() <= todayKey) {
                    streak = 1
                    for (i in dayKeys.size - 2 downTo 0) {
                        if (dayKeys[i + 1] - dayKeys[i] == 1) streak++ else break
                    }
                }
            }
            UserListeningStats(
                totalListens = listens.size,
                totalListenMs = listens.sumOf { it.playedMs },
                uniqueTracks = listens.map { "${it.track.artist.lowercase()}::${it.track.title.lowercase()}" }.distinct().size,
                uniqueArtists = listens.mapNotNull { it.track.artist.lowercase().takeIf(String::isNotBlank) }.distinct().size,
                streakDays = streak,
                peakHourLocal = peakHourLocal,
                platformBreakdown = platformCounts,
                topTracks = topTracksLocal,
            )
        }

        val nowPlayingItem = dto.nowPlaying?.let { np ->
            val sNow = runCatching { Instant.parse(np.serverNow).toEpochMilliseconds() }
                .getOrDefault(System.currentTimeMillis())
            np.toFeedItem(sNow)
        }

        UserProfileDetail(
            profile = UserProfile(
                id = dto.profile.id,
                username = dto.profile.username,
                displayName = dto.profile.displayName,
                sharing = dto.profile.sharing == 1,
                historyDays = dto.profile.historyDays,
                bio = dto.profile.bio.orEmpty(),
                vibeTag = dto.profile.vibeTag.orEmpty(),
                anthem = dto.profile.anthemTrack?.toAnthemTrackOrNull(),
                favoriteTracks = dto.profile.favoriteTracks
                    ?.mapNotNull { (it as? JsonObject)?.toTrackSummaryOrNull() }
                    .orEmpty(),
            ),
            nowPlaying = nowPlayingItem,
            recentListens = listens,
            topArtistsThisWeek = dto.topArtists.map { a ->
                ArtistStat(artistName = a.artistName, plays = a.plays, imageUrl = a.imageUrl)
            },
            stats = computedStats,
            isFriend = dto.isFriend,
        )
    }.mapSocialError()
}

class SettingsRepositoryImpl(
    private val prefs: UserPreferencesDataSource,
    private val packageOverrideDao: PackageOverrideDao,
    private val supabaseClient: SupabaseClient?,
) : SettingsRepository {
    override val privacySettings: Flow<UserPrivacySettings> = prefs.privacySettings
    override val onboardingCompleted: Flow<Boolean> = prefs.onboardingCompleted
    override val demoModeEnabled: Flow<Boolean> = prefs.demoModeEnabled
    override val packageOverrides: Flow<Map<String, Boolean>> =
        packageOverrideDao.observeAll().map { list -> list.associate { it.packageName to it.allowed } }

    override suspend fun setSharingEnabled(enabled: Boolean) {
        prefs.setSharingEnabled(enabled)
        syncProfilePatch(buildJsonObject { put("sharing", if (enabled) 1 else 0) })
    }

    override suspend fun setGhostUntil(epochMs: Long?) {
        prefs.setGhostUntil(epochMs)
        val patch = buildJsonObject {
            if (epochMs == null) {
                put("ghost_until", kotlinx.serialization.json.JsonNull)
            } else {
                put("ghost_until", Instant.fromEpochMilliseconds(epochMs).toString())
            }
        }
        syncProfilePatch(patch)
    }

    override suspend fun setYoutubeOptIn(optIn: Boolean) {
        prefs.setYoutubeOptIn(optIn)
    }

    override suspend fun setPreferredPlatform(platformId: String) {
        prefs.setPreferredPlatform(platformId)
    }

    override suspend fun setHistoryDays(days: Int) {
        prefs.setHistoryDays(days)
        syncProfilePatch(buildJsonObject { put("history_days", days.coerceIn(7, 365)) })
    }

    override suspend fun setScrobbleMode(mode: ScrobbleMode) {
        prefs.setScrobbleMode(mode)
    }

    override suspend fun setBackgroundSyncEnabled(enabled: Boolean) {
        prefs.setBackgroundSyncEnabled(enabled)
    }

    override suspend fun setPushNotificationsEnabled(enabled: Boolean) {
        prefs.setPushNotificationsEnabled(enabled)
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        prefs.setOnboardingCompleted(completed)
    }

    override suspend fun setDemoModeEnabled(enabled: Boolean) {
        prefs.setDemoModeEnabled(enabled)
    }

    override suspend fun setPackageOverride(packageName: String, label: String, allowed: Boolean) {
        packageOverrideDao.upsert(PackageOverrideEntity(packageName, label, allowed))
    }

    override suspend fun removePackageOverride(packageName: String) {
        packageOverrideDao.delete(packageName)
    }

    private suspend fun syncProfilePatch(patch: JsonObject) {
        val sb = supabaseClient ?: return
        val uid = sb.auth.currentUserOrNull()?.id ?: return
        runCatching {
            sb.from("profiles").update(patch) { filter { eq("id", uid) } }
        }
    }
}
