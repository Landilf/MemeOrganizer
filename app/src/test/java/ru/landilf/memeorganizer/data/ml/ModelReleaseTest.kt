package ru.landilf.memeorganizer.data.ml

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ModelReleaseTest {
    private val archive = "package.tar.gz"
    private val metadata = mutableMapOf<String, JSONObject>()
    private val requested = mutableListOf<String>()

    private fun release(version: String, min: Long = 1, max: Long? = null): JSONObject {
        val tag = "v$version-mobile"
        val assets = JSONArray()
        for (name in listOf(archive, "SHA256SUMS.txt", "compatibility.json")) {
            assets.put(
                JSONObject()
                    .put("name", name)
                    .put("size", 100)
                    .put("browser_download_url", "https://example.org/$tag/$name")
            )
        }
        metadata[tag] = ReleaseCompatibility("1.0.0", tag, archive, min, max).toJson()
        return JSONObject()
            .put("tag_name", tag)
            .put("assets", assets)
            .put("draft", false)
            .put("prerelease", false)
    }

    private fun select(vararg releases: JSONObject) =
        selectCompatibleRelease(releases.toList(), 1000000) { url ->
            val tag = url.removeSuffix("/compatibility.json").substringAfterLast('/')
            requested.add(tag)
            metadata.getValue(tag).toString()
        }

    @Test
    fun checksNewestFirstAndStopsAtFirstCompatibleVersion() {
        val model = select(release("0.1.0"), release("1.0.1", 1000000), release("2.0.0", 2000000))
        assertEquals("v1.0.1-mobile", model?.tag)
        assertEquals(1000000L, model?.compatibility?.minVersion)
        assertEquals(listOf("v2.0.0-mobile", "v1.0.1-mobile"), requested)
    }

    @Test
    fun patchNumbersAreComparedNumerically() {
        assertEquals("v1.0.10-mobile", select(release("1.0.9"), release("1.0.10"))?.tag)
    }

    @Test
    fun newerMinorVersionBeatsHigherPatchNumber() {
        assertEquals("v1.10.0-mobile", select(release("1.9.99"), release("1.10.0"))?.tag)
    }

    @Test
    fun ignoresDraftsAndPrereleasesBeforeFetchingMetadata() {
        assertNull(
            select(release("1.0.0").put("draft", true), release("1.1.0").put("prerelease", true))
        )
        assertEquals(emptyList<String>(), requested)
    }

    @Test
    fun missingCompatibilityAssetDoesNotHideOlderRelease() {
        val newer = release("2.0.0")
        newer.getJSONArray("assets").remove(2)
        assertEquals("v1.0.0-mobile", select(newer, release("1.0.0"))?.tag)
        assertEquals(listOf("v1.0.0-mobile"), requested)
    }

    @Test
    fun noMatchWhenAppIsOutsideBothRanges() {
        assertNull(select(release("0.1.0", max = 999999), release("2.0.0", min = 1000001)))
    }

    @Test
    fun malformedTagAndIncompleteAssetsDoNotBlockValidReleases() {
        val missingArchive = release("2.0.0")
        missingArchive.getJSONArray("assets").remove(0)
        val missingChecksum = release("3.0.0")
        missingChecksum.getJSONArray("assets").remove(1)
        assertEquals(
            "v1.0.0-mobile",
            select(release("bad"), missingArchive, missingChecksum, release("1.0.0"))?.tag,
        )
    }

    @Test
    fun mismatchedMetadataIsReportedInsteadOfFallingBack() {
        val latest = release("2.0.0")
        metadata.getValue("v2.0.0-mobile").put("release_tag", "v1.0.0-mobile")
        assertThrows(IllegalArgumentException::class.java) { select(latest, release("1.0.0")) }
        assertEquals(listOf("v2.0.0-mobile"), requested)
    }

    @Test
    fun networkFailureIsNotReportedAsNoUpdate() {
        assertThrows(IOException::class.java) {
            selectCompatibleRelease(listOf(release("1.0.0")), 1000000) { throw IOException() }
        }
    }

    @Test
    fun checksumMatchesExactArchiveAndSupportsBinaryMarker() {
        val hash = "AB".repeat(32)
        val sums = "${"0".repeat(64)}  $archive.old\r\n$hash  *$archive\r\n"
        assertEquals(hash.lowercase(), checksumFor(sums, archive))
    }

    @Test
    fun refusesTruncatedOrUnrelatedChecksums() {
        val sums = "${"a".repeat(63)}  $archive\n${"b".repeat(64)}  other.tar.gz"
        assertThrows(IllegalStateException::class.java) { checksumFor(sums, archive) }
    }

    @Test
    fun retriesTwiceWithIncreasingDelays() {
        assertEquals(15000L, modelDownloadRetryDelay(0))
        assertEquals(30000L, modelDownloadRetryDelay(1))
        assertNull(modelDownloadRetryDelay(2))
    }
}
