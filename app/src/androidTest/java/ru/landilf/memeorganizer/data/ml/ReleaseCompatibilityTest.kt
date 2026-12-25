package ru.landilf.memeorganizer.data.ml

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseCompatibilityTest {
    private val metadata =
        """{"schema_version":"0.1.0","release_tag":"v3.0.0-mobile","asset_name":"model.tar.gz","min_app_version_code":3000000,"max_app_version_code":3001000}"""

    @Test
    fun checksInclusiveRangeAndReleaseTag() {
        val spec = ReleaseCompatibility.parse(JSONObject(metadata), "v3.0.0-mobile", "model.tar.gz")
        assertTrue(spec.supports(3000000))
        assertTrue(spec.supports(3001000))
        assertFalse(spec.supports(2999999))
        assertFalse(spec.supports(3001001))
        spec.requireSupported(3000000)
        assertThrows(IncompatibleModelException::class.java) { spec.requireSupported(3001001) }
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseCompatibility.parse(JSONObject(metadata), "v2.0.0-mobile", "model.tar.gz")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseCompatibility.parse(
                JSONObject(metadata).put("schema_version", "3.0"),
                "v3.0.0-mobile",
                "model.tar.gz",
            )
        }
        val current = JSONObject(MODEL_TEST_COMPATIBILITY)
        val currentSpec =
            ReleaseCompatibility.parse(
                current,
                "v0.1.0-mobile",
                "meme-organizer-mobile-v0.1.0.tar.gz",
            )
        assertTrue(currentSpec.supports(1000))
        assertFalse(currentSpec.supports(999))
    }
}
