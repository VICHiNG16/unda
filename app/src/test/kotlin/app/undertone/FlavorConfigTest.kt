package app.undertone

import org.junit.Assert.assertEquals
import org.junit.Test

class FlavorConfigTest {
    @Test
    fun flavorNameMatchesDistributionBuild() {
        assertEquals(BuildConfig.FLAVOR_NAME == "play", BuildConfig.GOOGLE_SIGN_IN_ENABLED)
    }
}
