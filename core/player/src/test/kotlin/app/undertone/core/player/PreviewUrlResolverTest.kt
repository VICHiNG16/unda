package app.undertone.core.player

import app.undertone.core.model.TrackRef
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewUrlResolverTest {
    @Test
    fun returnsDeezerPreviewWhenAvailable() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"preview":"https://cdns-preview.dzcdn.net/test.mp3?hdnea=exp=999"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val resolver = PreviewUrlResolver(HttpClient(engine))
        val res = resolver.resolve(TrackRef(title = "One More Time", artist = "Daft Punk", deezerId = 3135553L))
        assertNotNull(res)
        assertEquals("Deezer", res!!.providerLabel)
        assertEquals("https://cdns-preview.dzcdn.net/test.mp3?hdnea=exp=999", res.url)
    }

    @Test
    fun fallsBackToItunesWhenDeezerReturnsHttp200QuotaError() = runTest {
        val engine = MockEngine { req ->
            val url = req.url.toString()
            if ("api.deezer.com" in url) {
                respond(
                    content = """{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            } else {
                respond(
                    content = """{"results":[{"previewUrl":"https://audio-ssl.itunes.apple.com/sample.m4a"}]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        }
        val resolver = PreviewUrlResolver(HttpClient(engine))
        val res = resolver.resolve(TrackRef(title = "One More Time", artist = "Daft Punk", deezerId = 3135553L, itunesId = 697195787L))
        assertNotNull(res)
        assertEquals("Apple Music", res!!.providerLabel)
        assertEquals("https://audio-ssl.itunes.apple.com/sample.m4a", res.url)
    }

    @Test
    fun returnsNullWhenBothProvidersHaveNoPreview() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"results":[]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val resolver = PreviewUrlResolver(HttpClient(engine))
        val res = resolver.resolve(TrackRef(title = "Unknown", artist = "Nobody"))
        assertNull(res)
    }
}
