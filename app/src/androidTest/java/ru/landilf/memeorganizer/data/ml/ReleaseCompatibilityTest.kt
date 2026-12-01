package ru.landilf.memeorganizer.data.ml

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseCompatibilityTest {
    private val metadata = """{"schema_version":"1.2.0","release_tag":"v3.0.0-mobile","asset_name":"model.tar.gz","min_app_version_code":3000000,"max_app_version_code":3001000}"""

    @Test
    fun checksInclusiveRangeAndManifestAgreement() {
        val spec = ReleaseCompatibility.parse(JSONObject(metadata), "v3.0.0-mobile", "model.tar.gz")
        assertTrue(spec.supports(3000000))
        assertTrue(spec.supports(3001000))
        assertFalse(spec.supports(2999999))
        assertFalse(spec.supports(3001001))
        spec.requireSupported(3000000)
        assertThrows(IncompatibleModelException::class.java) { spec.requireSupported(3001001) }
        val manifest = JSONObject("""{"schema_version":"1.2.0","release_tag":"v3.0.0-mobile","compatibility":{"min_app_version_code":3000000,"max_app_version_code":3001000}}""")
        spec.validateManifest(manifest)
        manifest.getJSONObject("compatibility").put("max_app_version_code", JSONObject.NULL)
        assertThrows(IllegalArgumentException::class.java) { spec.validateManifest(manifest) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseCompatibility.parse(JSONObject(metadata), "v2.0.0-mobile", "model.tar.gz") }
    }
}
