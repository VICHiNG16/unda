package app.undertone.core.domain

import java.security.MessageDigest
import java.text.Normalizer

actual fun normalizeNfkc(input: String): String =
    Normalizer.normalize(input, Normalizer.Form.NFKC)

actual fun sha256(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)
