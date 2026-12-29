package app.undertone.core.data.supabase

import io.github.jan.supabase.auth.OtpType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder

sealed interface ParsedAuthInput {
    data class SessionTokens(val accessToken: String, val refreshToken: String) : ParsedAuthInput
    data class VerifyTokenHash(val tokenHash: String, val otpType: OtpType.Email) : ParsedAuthInput
    data class PlainOtpCode(val code: String) : ParsedAuthInput
}

object AuthCallbackParser {
    const val REDIRECT_URL = "unda://login-callback"
    const val ANDROID_AUTH_BRIDGE_URL = "https://viching16.github.io/unda/?client=android"
    const val ANDROID_RECOVERY_BRIDGE_URL = "https://viching16.github.io/unda/?mode=recovery&client=android"

    private val json = Json { ignoreUnknownKeys = true }

    fun isPasswordRecoveryCallback(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return false
        val params = extractParams(trimmed)
        val type = params["type"]?.lowercase()
        val mode = params["mode"]?.lowercase()
        if (type == "recovery_done" || mode == "recovery_done") return false
        return type == "recovery" || mode == "recovery"
    }

    fun parse(rawInput: String): ParsedAuthInput {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Enter the code or paste the link from your email.")
        }

        val looksLikeUrlOrParams = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("unda://", ignoreCase = true) ||
            trimmed.startsWith("undertone://", ignoreCase = true) ||
            "access_token=" in trimmed ||
            "token_hash=" in trimmed ||
            "token=" in trimmed ||
            "error_code=" in trimmed

        if (!looksLikeUrlOrParams) {
            val cleaned = trimmed.replace(" ", "").replace("-", "")
            return ParsedAuthInput.PlainOtpCode(cleaned)
        }

        val params = extractParams(trimmed)

        val errMsg = params["error_description"] ?: params["error_code"] ?: params["error"]
        if (!errMsg.isNullOrBlank()) {
            throw IllegalStateException(errMsg)
        }

        val accessToken = params["access_token"]?.takeIf { it.isNotBlank() }
        if (accessToken != null) {
            return ParsedAuthInput.SessionTokens(
                accessToken = accessToken,
                refreshToken = params["refresh_token"].orEmpty(),
            )
        }

        val hash = params["token_hash"]?.takeIf { it.isNotBlank() }
            ?: params["token"]?.takeIf { it.isNotBlank() }
        if (hash != null) {
            val otpType = when (params["type"]?.lowercase()) {
                "signup" -> OtpType.Email.SIGNUP
                "magiclink" -> OtpType.Email.MAGIC_LINK
                "recovery" -> OtpType.Email.RECOVERY
                "invite" -> OtpType.Email.INVITE
                "email_change" -> OtpType.Email.EMAIL_CHANGE
                else -> OtpType.Email.EMAIL
            }
            return ParsedAuthInput.VerifyTokenHash(tokenHash = hash, otpType = otpType)
        }

        val cleaned = trimmed.replace(" ", "").replace("-", "")
        return ParsedAuthInput.PlainOtpCode(cleaned)
    }

    private fun extractParams(input: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val hashIndex = input.indexOf('#')
        val beforeHash = if (hashIndex >= 0) input.substring(0, hashIndex) else input
        val fragment = if (hashIndex >= 0) input.substring(hashIndex + 1) else ""

        val queryIndex = beforeHash.indexOf('?')
        val query = when {
            queryIndex >= 0 -> beforeHash.substring(queryIndex + 1)
            !beforeHash.contains("://") && beforeHash.contains('=') -> beforeHash
            else -> ""
        }

        parseKeyValues(query, result)
        parseKeyValues(fragment, result)
        return result
    }

    private fun parseKeyValues(segment: String, target: MutableMap<String, String>) {
        if (segment.isBlank()) return
        for (pair in segment.split('&')) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val key = decode(pair.substring(0, eqIdx)).lowercase()
            val value = decode(pair.substring(eqIdx + 1))
            if (key.isNotEmpty() && value.isNotEmpty()) {
                target[key] = value
            }
        }
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)

    fun friendlyErrorMessage(t: Throwable): String {
        val msg = t.message.orEmpty()
        val lower = msg.lowercase()
        val extractedJsonMessage = extractJsonMessage(msg)

        return when {
            "email_exists" in lower || "already registered" in lower || "already been registered" in lower ->
                "An account with this email already exists. Switch to Sign in."
            "username_taken" in lower || "profiles_username_key" in lower ->
                "That username is already taken. Choose another one."
            "invalid_username" in lower ->
                "Invalid username: use 3-24 characters (letters, numbers, . or _)."
            "invalid_credentials" in lower || "invalid login credentials" in lower ->
                "Incorrect email/username or password. If you don't have a password account yet, choose Create account."
            "over_email_send_rate_limit" in lower || "email rate limit" in lower || "rate_limit" in lower || "429" in lower ->
                "Too many email requests. Wait a minute and try again, or sign in with password / Google."
            "same_password" in lower || "different from the old password" in lower ->
                "New password must be different from your current password."
            "otp_expired" in lower || "expired" in lower || "one-time token not found" in lower || "token has expired" in lower ->
                "That link or code has expired or was already used. Request a new one or use Email + Password."
            "unsupported_provider" in lower || "provider is not enabled" in lower || ("validation_failed" in lower && "google" in lower) ->
                "Google Sign-In is not enabled on the Supabase server yet. Enable Google in Dashboard -> Authentication -> Sign In / Providers."
            "cancelled" in lower || "canceled" in lower ->
                "Google sign-in was cancelled."
            "unable to resolve host" in lower || "failed to connect" in lower || "timeout" in lower || "network" in lower ->
                "Could not reach the server. Check your internet connection."
            !extractedJsonMessage.isNullOrBlank() -> extractedJsonMessage
            else -> msg.lineSequence().firstOrNull()?.take(180)?.ifBlank { null }
                ?: "Sign-in failed. Please try again."
        }
    }

    private fun extractJsonMessage(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val candidate = raw.substring(start, end + 1)
        return runCatching {
            val obj = json.parseToJsonElement(candidate).jsonObject
            obj["message"]?.jsonPrimitive?.content
                ?: obj["msg"]?.jsonPrimitive?.content
                ?: obj["error_description"]?.jsonPrimitive?.content
        }.getOrNull()
    }
}
