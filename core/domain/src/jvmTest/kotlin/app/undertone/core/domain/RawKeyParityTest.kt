package app.undertone.core.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RawKeyParityTest {
    @Serializable
    private data class VectorFile(val rawKeyVectors: List<RawKeyVector>)

    @Serializable
    private data class RawKeyVector(
        val artist: String,
        val title: String,
        val expectedHex: String,
    )

    @Test
    fun matchesSharedMatchingVectorsJson() {
        val candidates = listOf(
            File("../../fixtures/matching-vectors.json"),
            File("../fixtures/matching-vectors.json"),
            File("fixtures/matching-vectors.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate fixtures/matching-vectors.json from ${File(".").absolutePath}")

        val json = Json { ignoreUnknownKeys = true }
        val data = json.decodeFromString<VectorFile>(file.readText())
        assertTrue(data.rawKeyVectors.isNotEmpty(), "Expected non-empty rawKeyVectors")

        for (v in data.rawKeyVectors) {
            val actual = RawKey.computeHex(v.artist, v.title)
            assertEquals(v.expectedHex, actual, "rawKey mismatch for artist='${v.artist}' title='${v.title}'")
        }
    }
}
