package ru.landilf.memeorganizer.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppReleaseVersionTest {
    @Test
    fun convertsReleaseTagsToVersionCodes() {
        assertEquals(2_000_000L, releaseVersionCode("v2.0.0")!!)
        assertEquals(2_003_004L, releaseVersionCode("v2.3.4")!!)
        assertEquals(3_000_000L, releaseVersionCode("v3.0.0")!!)
    }

    @Test
    fun rejectsInvalidOrUnsupportedVersions() {
        assertNull(releaseVersionCode("2.0.0"))
        assertNull(releaseVersionCode("v2.0.0-rc1"))
        assertNull(releaseVersionCode("v2.1000.0"))
        assertNull(releaseVersionCode("v999999999999999999999999.0.0"))
    }
}
