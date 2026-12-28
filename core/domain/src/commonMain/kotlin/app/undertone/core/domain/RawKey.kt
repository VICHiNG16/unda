package app.undertone.core.domain

expect fun normalizeNfkc(input: String): String

expect fun sha256(bytes: ByteArray): ByteArray

object RawKey {
    private const val UNIT_SEPARATOR = '\u001f'

    fun normalizePart(value: String): String =
        normalizeNfkc(value)
            .lowercase()
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    fun computeBytes(artist: String, title: String): ByteArray {
        val canonical = buildString {
            append(normalizePart(artist))
            append(UNIT_SEPARATOR)
            append(normalizePart(title))
        }
        return sha256(canonical.encodeToByteArray())
    }

    fun computeHex(artist: String, title: String): String =
        computeBytes(artist, title).toHexLower()

    private fun ByteArray.toHexLower(): String {
        val digits = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = digits[v ushr 4]
            out[i * 2 + 1] = digits[v and 0x0F]
        }
        return out.concatToString()
    }

    private val WHITESPACE_REGEX = Regex("\\s+")
}
