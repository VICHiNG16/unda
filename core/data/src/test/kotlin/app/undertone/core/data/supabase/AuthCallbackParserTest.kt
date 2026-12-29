package app.undertone.core.data.supabase

import io.github.jan.supabase.auth.OtpType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthCallbackParserTest {
    @Test
    fun parsesLocalhostFragmentSessionTokens() {
        val parsed = AuthCallbackParser.parse(
            "http://localhost:3000/#access_token=eyJ123&refresh_token=ref456&type=signup",
        )
        assertEquals(
            ParsedAuthInput.SessionTokens(accessToken = "eyJ123", refreshToken = "ref456"),
            parsed,
        )
    }

    @Test
    fun parsesCustomSchemeFragmentSessionTokens() {
        val undaParsed = AuthCallbackParser.parse(
            "unda://login-callback#access_token=abc&refresh_token=def",
        )
        assertEquals(
            ParsedAuthInput.SessionTokens(accessToken = "abc", refreshToken = "def"),
            undaParsed,
        )
        val legacyParsed = AuthCallbackParser.parse(
            "undertone://login-callback#access_token=abc&refresh_token=def",
        )
        assertEquals(
            ParsedAuthInput.SessionTokens(accessToken = "abc", refreshToken = "def"),
            legacyParsed,
        )
    }

    @Test
    fun parsesVerifyTokenQueryForSignup() {
        val parsed = AuthCallbackParser.parse(
            "https://zzfojudsmiqvotytgbvq.supabase.co/auth/v1/verify?token=de8476&type=signup&redirect_to=http://localhost:3000",
        )
        assertEquals(
            ParsedAuthInput.VerifyTokenHash(tokenHash = "de8476", otpType = OtpType.Email.SIGNUP),
            parsed,
        )
    }

    @Test
    fun parsesVerifyTokenHashForMagicLink() {
        val parsed = AuthCallbackParser.parse(
            "https://zzfojudsmiqvotytgbvq.supabase.co/auth/v1/verify?token_hash=99aa&type=magiclink",
        )
        assertEquals(
            ParsedAuthInput.VerifyTokenHash(tokenHash = "99aa", otpType = OtpType.Email.MAGIC_LINK),
            parsed,
        )
    }

    @Test
    fun parsesPlainOtpCodeRemovingSpacesAndHyphens() {
        val parsed = AuthCallbackParser.parse("123 456")
        assertEquals(ParsedAuthInput.PlainOtpCode("123456"), parsed)
    }

    @Test
    fun mapsFriendlyErrorMessages() {
        assertTrue(
            AuthCallbackParser.friendlyErrorMessage(RuntimeException("Invalid login credentials"))
                .contains("Incorrect email/username or password"),
        )
        assertTrue(
            AuthCallbackParser.friendlyErrorMessage(
                RuntimeException("""{"error":"email_exists","message":"Already exists"}"""),
            ).contains("already exists"),
        )
        assertTrue(
            AuthCallbackParser.friendlyErrorMessage(RuntimeException("over_email_send_rate_limit"))
                .contains("Too many email requests"),
        )
        assertTrue(
            AuthCallbackParser.friendlyErrorMessage(RuntimeException("same_password"))
                .contains("different from your current password"),
        )
        assertTrue(
            AuthCallbackParser.friendlyErrorMessage(RuntimeException("otp_expired"))
                .contains("expired"),
        )
    }

    @Test
    fun detectsPasswordRecoveryCallback() {
        assertTrue(
            AuthCallbackParser.isPasswordRecoveryCallback(
                "unda://login-callback#access_token=abc&refresh_token=def&type=recovery",
            ),
        )
        assertTrue(
            !AuthCallbackParser.isPasswordRecoveryCallback(
                "unda://login-callback#access_token=abc&refresh_token=def&type=recovery_done",
            ),
        )
        assertTrue(
            !AuthCallbackParser.isPasswordRecoveryCallback(
                "https://viching16.github.io/unda/auth/v1/verify?token_hash=99aa&type=magiclink",
            ),
        )
    }
}
