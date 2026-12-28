package app.undertone

import app.undertone.core.data.repository.AuthRepositoryImpl
import app.undertone.core.data.supabase.SupabaseClientHolder
import app.undertone.core.data.supabase.SupabaseProvider
import app.undertone.core.domain.repository.AuthRepository
import io.github.jan.supabase.auth.MemorySessionManager
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

class KoinStartupRegressionTest {
    @Test
    fun koinResolvesNullSupabaseHolderWithoutCrashing() {
        val testModule = module {
            single { SupabaseClientHolder(client = null) }
            single<AuthRepository> { AuthRepositoryImpl(get<SupabaseClientHolder>().client, prefs = null) }
        }
        val koin = startKoin { modules(testModule) }.koin
        try {
            val holder: SupabaseClientHolder = koin.get()
            val auth: AuthRepository = koin.get()
            assertNull(holder.client)
            assertNotNull(auth)
        } finally {
            stopKoin()
        }
    }

    @Test
    fun koinResolvesConfiguredSupabaseHolderSafely() {
        val testModule = module {
            single { SupabaseProvider.createHolder(sessionManager = MemorySessionManager()) }
        }
        val koin = startKoin { modules(testModule) }.koin
        try {
            val holder: SupabaseClientHolder = koin.get()
            val defaultHolder = SupabaseProvider.createHolder()
            if (SupabaseProvider.isConfigured) {
                assertNotNull(holder.client)
                assertNotNull(defaultHolder.client)
            } else {
                assertNull(holder.client)
                assertNull(defaultHolder.client)
            }
        } finally {
            stopKoin()
        }
    }
}
