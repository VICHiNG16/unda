package app.undertone.core.data.repository

import org.junit.Assert.assertFalse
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
}
