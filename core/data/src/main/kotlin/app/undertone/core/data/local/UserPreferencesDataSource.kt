package app.undertone.core.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.undertone.core.model.ScrobbleMode
import app.undertone.core.model.StreamingPlatform
import app.undertone.core.model.UserPrivacySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.undertoneDataStore: DataStore<Preferences> by preferencesDataStore(name = "undertone_prefs")

class UserPreferencesDataSource(private val context: Context) {
    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_SEQ = longPreferencesKey("device_seq")
        val SHARING_ENABLED = booleanPreferencesKey("sharing_enabled")
        val GHOST_UNTIL = longPreferencesKey("ghost_until_epoch_ms")
        val YOUTUBE_OPT_IN = booleanPreferencesKey("youtube_opt_in")
        val PREFERRED_PLATFORM = stringPreferencesKey("preferred_platform")
        val HISTORY_DAYS = intPreferencesKey("history_days")
        val SCROBBLE_MODE = stringPreferencesKey("scrobble_mode")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val DEMO_MODE = booleanPreferencesKey("demo_mode_enabled")
    }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.undertoneDataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        context.undertoneDataStore.edit { it[Keys.DEVICE_ID] = created }
        return created
    }

    suspend fun nextDeviceSeq(): Long {
        var next = 1L
        context.undertoneDataStore.edit { prefs ->
            next = (prefs[Keys.DEVICE_SEQ] ?: 0L) + 1L
            prefs[Keys.DEVICE_SEQ] = next
        }
        return next
    }

    val privacySettings: Flow<UserPrivacySettings> = context.undertoneDataStore.data.map { prefs ->
        val ghost = prefs[Keys.GHOST_UNTIL]?.takeIf { it > 0L }
        UserPrivacySettings(
            sharingEnabled = prefs[Keys.SHARING_ENABLED] ?: true,
            ghostUntilEpochMs = ghost,
            youtubeOptIn = prefs[Keys.YOUTUBE_OPT_IN] ?: false,
            preferredPlatform = StreamingPlatform.fromId(prefs[Keys.PREFERRED_PLATFORM] ?: "spotify"),
            historyDays = prefs[Keys.HISTORY_DAYS] ?: 30,
            scrobbleMode = runCatching {
                ScrobbleMode.valueOf(prefs[Keys.SCROBBLE_MODE] ?: ScrobbleMode.STANDARD_LASTFM.name)
            }.getOrDefault(ScrobbleMode.STANDARD_LASTFM),
        )
    }

    val onboardingCompleted: Flow<Boolean> =
        context.undertoneDataStore.data.map { it[Keys.ONBOARDING_DONE] ?: false }

    val demoModeEnabled: Flow<Boolean> =
        context.undertoneDataStore.data.map {
            it[Keys.DEMO_MODE] ?: !app.undertone.core.data.supabase.SupabaseProvider.isConfigured
        }

    suspend fun setSharingEnabled(enabled: Boolean) {
        context.undertoneDataStore.edit { it[Keys.SHARING_ENABLED] = enabled }
    }

    suspend fun setGhostUntil(epochMs: Long?) {
        context.undertoneDataStore.edit {
            if (epochMs == null) it.remove(Keys.GHOST_UNTIL) else it[Keys.GHOST_UNTIL] = epochMs
        }
    }

    suspend fun setYoutubeOptIn(optIn: Boolean) {
        context.undertoneDataStore.edit { it[Keys.YOUTUBE_OPT_IN] = optIn }
    }

    suspend fun setPreferredPlatform(platformId: String) {
        context.undertoneDataStore.edit { it[Keys.PREFERRED_PLATFORM] = platformId }
    }

    suspend fun setHistoryDays(days: Int) {
        context.undertoneDataStore.edit { it[Keys.HISTORY_DAYS] = days.coerceIn(7, 365) }
    }

    suspend fun setScrobbleMode(mode: ScrobbleMode) {
        context.undertoneDataStore.edit { it[Keys.SCROBBLE_MODE] = mode.name }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.undertoneDataStore.edit { it[Keys.ONBOARDING_DONE] = completed }
    }

    suspend fun setDemoModeEnabled(enabled: Boolean) {
        context.undertoneDataStore.edit { it[Keys.DEMO_MODE] = enabled }
    }
}
