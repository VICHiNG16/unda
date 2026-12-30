package app.undertone

import android.app.Application
import androidx.room.Room
import app.undertone.core.data.local.MIGRATION_1_2
import app.undertone.core.data.local.UndertoneDatabase
import app.undertone.core.data.local.UserPreferencesDataSource
import app.undertone.core.data.repository.AuthRepositoryImpl
import app.undertone.core.data.repository.FeedRepositoryImpl
import app.undertone.core.data.repository.FriendsRepositoryImpl
import app.undertone.core.data.repository.OutboxRepositoryImpl
import app.undertone.core.data.repository.SettingsRepositoryImpl
import app.undertone.core.data.repository.SocialRepositoryImpl
import app.undertone.core.data.supabase.SupabaseClientHolder
import app.undertone.core.data.supabase.SupabaseProvider
import app.undertone.core.detection.DetectionCoordinator
import app.undertone.core.domain.repository.AuthRepository
import app.undertone.core.domain.repository.FeedRepository
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.domain.repository.OutboxRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.domain.repository.SocialRepository
import app.undertone.core.player.PreviewPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

val appModule = module {
    single {
        Room.databaseBuilder(
            androidContext(),
            UndertoneDatabase::class.java,
            "undertone.db",
        )
            .addMigrations(MIGRATION_1_2)
            .fallbackToDestructiveMigration()
            .build()
    }
    single { get<UndertoneDatabase>().outboxDao() }
    single { get<UndertoneDatabase>().localListenDao() }
    single { get<UndertoneDatabase>().feedCacheDao() }
    single { get<UndertoneDatabase>().packageOverrideDao() }
    single { UserPreferencesDataSource(androidContext()) }
    single { SupabaseProvider.createHolder(context = androidContext()) }

    single<OutboxRepository> {
        OutboxRepositoryImpl(
            context = androidContext(),
            outboxDao = get(),
            prefs = get(),
            supabaseClient = get<SupabaseClientHolder>().client,
            localListenDao = get(),
        )
    }
    single<AuthRepository> {
        AuthRepositoryImpl(
            client = get<SupabaseClientHolder>().client,
            prefs = get(),
            localListenDao = get(),
        )
    }
    single<FeedRepository> { FeedRepositoryImpl(get<SupabaseClientHolder>().client, get(), get()) }
    single<FriendsRepository> {
        FriendsRepositoryImpl(
            client = get<SupabaseClientHolder>().client,
            prefs = get(),
            localListenDao = get(),
            outboxDao = get(),
        )
    }
    single<SettingsRepository> { SettingsRepositoryImpl(get(), get(), get<SupabaseClientHolder>().client) }
    single<SocialRepository> { SocialRepositoryImpl(get<SupabaseClientHolder>().client, get(), get()) }

    single { DetectionCoordinator(outboxRepository = get(), ownPackageName = androidContext().packageName, context = androidContext()) }
    single { PreviewPlayer(androidContext()) }
    single { AppUpdateInstaller(androidContext()) }
}

class UndertoneApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val koin = startKoin {
            androidContext(this@UndertoneApp)
            modules(appModule)
        }.koin

        // Keep DetectionCoordinator's package classifier, sharing/ghost gate & scrobble mode synchronized.
        val settings: SettingsRepository = koin.get()
        val coordinator: DetectionCoordinator = koin.get()
        appScope.launch {
            AppUpdateInstaller.cleanupUpdateCache(this@UndertoneApp, abandonStaleSessions = true)
        }
        appScope.launch {
            combine(settings.privacySettings, settings.packageOverrides) { privacy, overrides ->
                Triple(privacy, overrides.filterValues { it }.keys, overrides.filterValues { !it }.keys)
            }.collect { (privacy, allowed, excluded) ->
                val ghostActive = privacy.ghostUntilEpochMs != null &&
                    privacy.ghostUntilEpochMs!! > System.currentTimeMillis()
                coordinator.updateClassifierConfig(
                    youtubeOptIn = privacy.youtubeOptIn,
                    userAllowed = allowed,
                    userExcluded = excluded,
                    sharingAllowed = privacy.sharingEnabled && !ghostActive,
                    scrobbleMode = privacy.scrobbleMode,
                )
                UndaBackgroundService.syncServiceState(
                    context = this@UndertoneApp,
                    enabled = privacy.backgroundSyncEnabled,
                )
            }
        }
    }
}
