package app.undertone.core.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialRepositorySemverTest {

    @Test
    fun comparesCoreVersions() {
        assertTrue(isNewerSemver("v0.8.0", "0.7.0"))
        assertTrue(isNewerSemver("1.0.0", "0.99.99"))
        assertTrue(isNewerSemver("0.7.1", "0.7"))
        assertFalse(isNewerSemver("0.7.0", "v0.7.0"))
        assertFalse(isNewerSemver("0.6.9", "0.7.0"))
    }

    @Test
    fun comparesPreReleaseVersions() {
        assertTrue(isNewerSemver("0.3.0", "0.3.0-beta1"))
        assertFalse(isNewerSemver("0.3.0-beta1", "0.3.0"))
        assertTrue(isNewerSemver("0.3.0-beta2", "0.3.0-beta1"))
        assertTrue(isNewerSemver("0.3.0-beta10", "0.3.0-beta2"))
        assertTrue(isNewerSemver("0.3.0-rc.1", "0.3.0-beta.2"))
        assertTrue(isNewerSemver("0.3.0-beta.1", "0.3.0-beta"))
        assertFalse(isNewerSemver("0.3.0-beta1", "0.3.0-beta1"))
        assertFalse(isNewerSemver("0.3.0-alpha1", "0.3.0-beta1"))
        assertFalse(isNewerSemver("0.3.0-beta1", "0.3.0-beta2"))
        assertTrue(isNewerSemver("0.3.0+build.2", "0.3.0-beta1+build.1"))
    }

    @Test
    fun extractsTagFromGithubRedirect() {
        assertEquals(
            "v0.9.3",
            extractTagFromGithubRedirect("https://github.com/VICHiNG16/unda/releases/tag/v0.9.3"),
        )
        assertEquals(
            "v1.0.0-beta.1",
            extractTagFromGithubRedirect("/VICHiNG16/unda/releases/tag/v1.0.0-beta.1?ref=app#top"),
        )
        assertEquals(
            "v1.0.0+1",
            extractTagFromGithubRedirect("https://github.com/VICHiNG16/unda/releases/tag/v1.0.0%2B1"),
        )
        assertNull(extractTagFromGithubRedirect("https://github.com/VICHiNG16/unda/releases"))
        assertNull(extractTagFromGithubRedirect("   "))
        assertNull(extractTagFromGithubRedirect(null))
    }

    @Test
    fun extractsGithubAssetSha256() {
        val hash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        assertEquals(hash, extractGithubAssetSha256("sha256:${hash.uppercase()}"))
        assertEquals(hash, extractGithubAssetSha256("SHA256:$hash"))
        assertNull(extractGithubAssetSha256("md5:$hash"))
        assertNull(extractGithubAssetSha256("sha256:tooshort"))
        assertNull(extractGithubAssetSha256(null))
    }

    @Test
    fun extractsSha256FromSumsAndNotes() {
        val fossHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val playHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        val sums = """
            $playHash  unda-v0.9.3-play.apk
            $fossHash  unda-v0.9.3-foss.apk
        """.trimIndent()
        assertEquals(fossHash, extractSha256FromText(sums, "unda-v0.9.3-foss.apk"))
        assertEquals(fossHash, extractSha256FromText("SHA-256: $fossHash", null))
        assertNull(extractSha256FromText("no checksum here", null))
    }
}
