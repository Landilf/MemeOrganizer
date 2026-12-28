package ru.landilf.memeorganizer.data.ml

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReleaseCompatibilityJvmTest {
    private val tag = "v1.0.0-mobile"
    private val archive = "meme-organizer-mobile-v1.0.0.tar.gz"
    private val metadata =
        JSONObject()
            .put("schema_version", "1.0.0")
            .put("release_tag", tag)
            .put("asset_name", archive)
            .put("min_app_version_code", 1000000)

    @Test
    fun unboundedReleaseSurvivesPersistenceAndRejectsOlderApps() {
        val spec = ReleaseCompatibility.parse(metadata, tag, archive)
        val restored =
            ReleaseCompatibility.parse(JSONObject(spec.toJson().toString()), tag, archive)
        assertEquals(spec, restored)
        restored.requireSupported(1000000)
        restored.requireSupported(Long.MAX_VALUE)
        assertThrows(IncompatibleModelException::class.java) { restored.requireSupported(999999) }
    }

    @Test
    fun rejectsMetadataForAnotherArchiveWithinSameRelease() {
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseCompatibility.parse(metadata, tag, "other.tar.gz")
        }
    }

    @Test
    fun rejectsInvertedOrNonPositiveVersionRanges() {
        metadata.put("max_app_version_code", 999999)
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseCompatibility.parse(metadata, tag, archive)
        }
        metadata.put("min_app_version_code", 0)
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseCompatibility.parse(metadata, tag, archive)
        }
    }
}
