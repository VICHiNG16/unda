package app.undertone.core.data.supabase

import android.content.Context
import app.undertone.core.data.BuildConfig
import app.undertone.core.data.local.OutboxDao
import app.undertone.core.data.local.PendingListenEntity
import app.undertone.core.data.local.PendingNowPlayingEntity
import app.undertone.core.data.local.UserPreferencesDataSource
import app.undertone.core.data.sync.RemoteOutboxTransport
import app.undertone.core.data.sync.RemoteSyncResult
import app.undertone.core.domain.RawKey
import com.russhwolf.settings.SharedPreferencesSettings
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.CodeVerifierCache
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.SettingsCodeVerifierCache
import io.github.jan.supabase.auth.SettingsSessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.realtime.Realtime
import io.ktor.client.statement.HttpResponse
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Non-null wrapper around an optional [SupabaseClient] so Koin never returns null from a `single {}`
 * factory (Koin 4 throws IllegalStateException / InstanceCreationException on null singletons).
 */
class SupabaseClientHolder(val client: SupabaseClient?)

object SupabaseProvider {
    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotBlank()

    fun createHolder(
        context: Context? = null,
        sessionManager: SessionManager? = null,
        codeVerifierCache: CodeVerifierCache? = null,
        enableLifecycleCallbacks: Boolean = false,
    ): SupabaseClientHolder {
        val result = runCatching {
            createClientOrNull(
                context = context,
                sessionManager = sessionManager,
                codeVerifierCache = codeVerifierCache,
                enableLifecycleCallbacks = enableLifecycleCallbacks,
            )
        }
        result.exceptionOrNull()?.let { err ->
            System.err.println("Unda Supabase init failed: ${err::class.java.name}: ${err.message}")
        }
        return SupabaseClientHolder(result.getOrNull())
    }

    fun createClientOrNull(
        context: Context? = null,
        sessionManager: SessionManager? = null,
        codeVerifierCache: CodeVerifierCache? = null,
        enableLifecycleCallbacks: Boolean = false,
    ): SupabaseClient? {
        if (!isConfigured) return null
        val sharedPrefsSettings = context?.let {
            SharedPreferencesSettings(
                it.applicationContext.getSharedPreferences(
                    "undertone_supabase_auth",
                    Context.MODE_PRIVATE,
                ),
            )
        }
        val resolvedSessionManager: SessionManager = sessionManager
            ?: sharedPrefsSettings?.let(::SettingsSessionManager)
            ?: MemorySessionManager()
        val resolvedCodeVerifierCache: CodeVerifierCache = codeVerifierCache
            ?: sharedPrefsSettings?.let(::SettingsCodeVerifierCache)
            ?: MemoryCodeVerifierCache()
        return createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
        ) {
            install(Auth) {
                this.sessionManager = resolvedSessionManager
                this.codeVerifierCache = resolvedCodeVerifierCache
                this.alwaysAutoRefresh = true
                this.autoLoadFromStorage = true
                this.autoSaveToStorage = true
                this.enableLifecycleCallbacks = enableLifecycleCallbacks
                this.scheme = "unda"
                this.host = "login-callback"
            }
            install(Postgrest)
            install(Functions)
            install(Realtime)
        }
    }
}

@Serializable
private data class PublishNowPlayingResponse(
    @SerialName("track_id") val trackId: String? = null,
    @SerialName("needs_resolution") val needsResolution: Boolean = false,
)

class SupabaseOutboxTransport(
    private val client: SupabaseClient?,
) : RemoteOutboxTransport {
    private suspend fun ensureValidSession(sb: SupabaseClient): Boolean {
        runCatching { sb.auth.awaitInitialization() }
        val session = sb.auth.currentSessionOrNull() ?: return false
        val expiresSoon = session.expiresAt <= Clock.System.now() + 45.seconds
        if (expiresSoon && session.refreshToken.isNotBlank()) {
            runCatching { sb.auth.refreshCurrentSession() }
        }
        return sb.auth.currentSessionOrNull() != null || sb.auth.currentUserOrNull() != null
    }

    private suspend fun executeWithAuthRetry(
        sb: SupabaseClient,
        block: suspend () -> RemoteSyncResult,
    ): RemoteSyncResult {
        return try {
            block()
        } catch (t: Throwable) {
            val classified = classifyError(t)
            val refreshToken = sb.auth.currentSessionOrNull()?.refreshToken
            if (classified == RemoteSyncResult.AuthRequired && !refreshToken.isNullOrBlank()) {
                val refreshed = runCatching { sb.auth.refreshCurrentSession() }.isSuccess
                if (refreshed) {
                    return try {
                        block()
                    } catch (retryErr: Throwable) {
                        classifyError(retryErr)
                    }
                }
            }
            classified
        }
    }

    override suspend fun publishNowPlaying(
        entity: PendingNowPlayingEntity,
        deviceId: String,
    ): RemoteSyncResult {
        val sb = client ?: return RemoteSyncResult.Success() // Demo/offline mode
        if (!ensureValidSession(sb)) return RemoteSyncResult.AuthRequired

        return executeWithAuthRetry(sb) {
            val payload = buildJsonObject {
                put("p_title", entity.title)
                put("p_artist", entity.artist)
                put("p_duration_ms", entity.durationMs?.toInt() ?: 0)
                put("p_position_ms", entity.positionMs.toInt())
                put("p_speed", entity.speed)
                put("p_state", entity.stateCode)
                put("p_source_app", entity.sourceApp)
                put("p_source_pkg", entity.pkg)
                put("p_device_id", deviceId)
                put("p_device_seq", entity.deviceSeq)
            }
            val result = sb.postgrest.rpc("publish_now_playing", payload)
                .decodeList<PublishNowPlayingResponse>()
                .firstOrNull()
            RemoteSyncResult.Success(needsResolution = result?.needsResolution == true)
        }
    }

    override suspend fun reportListens(items: List<PendingListenEntity>): RemoteSyncResult {
        val sb = client ?: return RemoteSyncResult.Success()
        if (!ensureValidSession(sb)) return RemoteSyncResult.AuthRequired

        return executeWithAuthRetry(sb) {
            val arr = JsonArray(
                items.map { item ->
                    buildJsonObject {
                        put("played_at", Instant.fromEpochMilliseconds(item.playedAtEpochMs).toString())
                        put("artist", item.artist)
                        put("title", item.title)
                        put("duration_ms", item.durationMs?.toInt() ?: 0)
                        put("played_ms", item.playedMs.toInt())
                        put("source_app", item.sourceApp)
                        put("source_pkg", item.pkg)
                    }
                },
            )
            sb.postgrest.rpc("report_listens", JsonObject(mapOf("p_items" to arr)))
            RemoteSyncResult.Success()
        }
    }

    override suspend fun pokeResolveTrack(artist: String, title: String) {
        val sb = client ?: return
        if (!ensureValidSession(sb)) return
        val rawKeyHex = RawKey.computeHex(artist, title)
        val body = buildJsonObject {
            put("raw_key_hex", rawKeyHex)
        }
        sb.functions.invoke("resolve-track", body)
    }

    override suspend fun drainResolutionQueue() {
        val sb = client ?: return
        if (!ensureValidSession(sb)) return
        val body = buildJsonObject { put("batch", 15) }
        sb.functions.invoke("resolve-track", body)
    }

    private fun classifyError(t: Throwable): RemoteSyncResult {
        val msg = t.message.orEmpty().lowercase()
        return when {
            "unauthenticated" in msg || "401" in msg || "jwt" in msg -> RemoteSyncResult.AuthRequired
            "22023" in msg || "invalid_" in msg || "empty_metadata" in msg || "batch_too_large" in msg -> {
                RemoteSyncResult.PermanentError
            }
            else -> RemoteSyncResult.RetryableError
        }
    }
}
