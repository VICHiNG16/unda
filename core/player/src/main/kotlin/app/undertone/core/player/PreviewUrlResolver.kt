package app.undertone.core.player

import app.undertone.core.model.TrackRef
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class ResolvedPreview(
    val url: String,
    val providerLabel: String, // "Deezer" or "Apple Music"
)

class DeezerHttp200Exception(val code: Int, override val message: String) : Exception(message)

@Serializable
private data class DeezerErrorBody(val code: Int = 0, val message: String = "")

@Serializable
private data class DeezerTrackPayload(
    val preview: String? = null,
    val error: DeezerErrorBody? = null,
)

@Serializable
private data class ItunesLookupPayload(
    val results: List<ItunesTrackItem> = emptyList(),
)

@Serializable
private data class ItunesTrackItem(
    @SerialName("previewUrl") val previewUrl: String? = null,
)

/**
 * Fetches fresh 30s preview URLs at play-time (Deezer hdnea tokens expire quickly).
 * Explicitly detects Deezer HTTP-200 {"error":{...}} payloads and falls back to iTunes.
 */
class PreviewUrlResolver(
    private val httpClient: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun resolve(track: TrackRef): ResolvedPreview? {
        track.deezerId?.let { id ->
            val dzUrl = runCatching { fetchDeezerPreview(id) }.getOrNull()
            if (!dzUrl.isNullOrBlank()) {
                return ResolvedPreview(url = dzUrl, providerLabel = "Deezer")
            }
        }
        track.itunesId?.let { id ->
            val itUrl = runCatching { fetchItunesLookup(id) }.getOrNull()
            if (!itUrl.isNullOrBlank()) {
                return ResolvedPreview(url = itUrl, providerLabel = "Apple Music")
            }
        }
        val query = "${track.artist} ${track.title}".trim()
        if (query.isNotEmpty()) {
            val fallback = runCatching { fetchItunesSearch(query) }.getOrNull()
            if (!fallback.isNullOrBlank()) {
                return ResolvedPreview(url = fallback, providerLabel = "Apple Music")
            }
        }
        return null
    }

    suspend fun fetchDeezerPreview(deezerId: Long): String? {
        val text = httpClient.get("https://api.deezer.com/track/$deezerId").bodyAsText()
        val parsed = json.decodeFromString<DeezerTrackPayload>(text)
        if (parsed.error != null) {
            throw DeezerHttp200Exception(parsed.error.code, parsed.error.message)
        }
        return parsed.preview?.takeIf { it.isNotBlank() }
    }

    private suspend fun fetchItunesLookup(itunesId: Long): String? {
        val text = httpClient.get("https://itunes.apple.com/lookup?id=$itunesId").bodyAsText()
        return json.decodeFromString<ItunesLookupPayload>(text).results
            .firstOrNull()?.previewUrl?.takeIf { it.isNotBlank() }
    }

    private suspend fun fetchItunesSearch(term: String): String? {
        val encoded = term.encodeURLParameter()
        val text = httpClient.get("https://itunes.apple.com/search?entity=song&limit=1&term=$encoded").bodyAsText()
        return json.decodeFromString<ItunesLookupPayload>(text).results
            .firstOrNull()?.previewUrl?.takeIf { it.isNotBlank() }
    }
}
