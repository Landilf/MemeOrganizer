package ru.landilf.memeorganizer.data.ml

import org.json.JSONObject

data class ModelRelease(
    val tag: String,
    val title: String,
    val isPrerelease: Boolean,
    val archiveName: String,
    val archiveUrl: String,
    val archiveSizeBytes: Long,
    val checksumsUrl: String,
    val archiveSha256: String? = null,
    val compatibilityUrl: String? = null,
    val compatibility: ReleaseCompatibility? = null,
)

private val VERSION_PATTERN = Regex("v(\\d+)\\.(\\d+)\\.(\\d+)-mobile")
private val CHECKSUM_PATTERN = Regex("([0-9a-fA-F]{64})\\s+(.+)")

internal fun selectCompatibleRelease(
    releases: List<JSONObject>,
    appVersion: Long,
    downloadText: (String) -> String,
): ModelRelease? {
    val candidates =
        releases
            .filter { !it.getBoolean("draft") && !it.getBoolean("prerelease") }
            .mapNotNull { json -> runCatching { json.toModelRelease() }.getOrNull() }
            .sortedWith { left, right -> compareVersions(right.tag, left.tag) }
    for (candidate in candidates) {
        val url = candidate.compatibilityUrl ?: continue
        // Network and malformed metadata errors are surfaced, not treated as incompatibility.
        val compatibility =
            ReleaseCompatibility.parse(
                JSONObject(downloadText(url)),
                candidate.tag,
                candidate.archiveName,
            )
        if (compatibility.supports(appVersion)) return candidate.copy(compatibility = compatibility)
    }
    return null
}

internal fun JSONObject.toModelRelease(): ModelRelease {
    val tag = getString("tag_name")
    require(VERSION_PATTERN.matches(tag)) { "Unsupported model release tag" }
    val assets = getJSONArray("assets")
    fun asset(predicate: (String) -> Boolean): JSONObject? =
        (0 until assets.length())
            .asSequence()
            .map { assets.getJSONObject(it) }
            .firstOrNull { predicate(it.getString("name")) }

    val archive = requireNotNull(asset { it.endsWith(".tar.gz") }) { "Model archive is missing" }
    val checksums =
        requireNotNull(asset { it.equals("SHA256SUMS.txt", ignoreCase = true) }) {
            "SHA256SUMS.txt is missing"
        }
    val archiveName = archive.getString("name")
    val checksumsUrl = checksums.getString("browser_download_url")
    return ModelRelease(
        tag = tag,
        title = optString("name").ifBlank { tag },
        isPrerelease = getBoolean("prerelease"),
        archiveName = archiveName,
        archiveUrl = archive.getString("browser_download_url"),
        archiveSizeBytes = archive.getLong("size"),
        checksumsUrl = checksumsUrl,
        compatibilityUrl = asset { it == "compatibility.json" }?.getString("browser_download_url"),
    )
}

internal fun checksumFor(contents: String, archiveName: String): String =
    contents
        .lineSequence()
        .mapNotNull { line -> CHECKSUM_PATTERN.matchEntire(line.trim()) }
        .firstOrNull { it.groupValues[2].removePrefix("*") == archiveName }
        ?.groupValues
        ?.get(1)
        ?.lowercase() ?: error("Archive checksum is missing")

internal fun compareVersions(left: String, right: String): Int {
    val l = requireNotNull(VERSION_PATTERN.matchEntire(left)).groupValues.drop(1).map(String::toInt)
    val r =
        requireNotNull(VERSION_PATTERN.matchEntire(right)).groupValues.drop(1).map(String::toInt)
    return l.zip(r).firstOrNull { it.first != it.second }?.let { it.first.compareTo(it.second) }
        ?: 0
}

private val retryDelaysMs = listOf(3_000L, 7_000L, 15_000L)

internal class ModelDownloadRetries(initialBytes: Long) {
    private var furthestBytes = initialBytes
    var attempt = 0
        private set

    fun nextDelayMs(savedBytes: Long): Long? {
        // A server ignoring Range may send the same prefix on every reconnect.
        if (savedBytes > furthestBytes) {
            furthestBytes = savedBytes
            attempt = 0
        }
        val delayMs = retryDelaysMs.getOrNull(attempt) ?: return null
        attempt++
        return delayMs
    }
}

data class ModelDownloadRetry(val attempt: Int, val retryAtElapsedMs: Long) {
    val totalAttempts: Int
        get() = retryDelaysMs.size

    fun secondsRemaining(nowElapsedMs: Long): Int =
        (((retryAtElapsedMs - nowElapsedMs).coerceAtLeast(0L) + 999L) / 1000L).toInt()
}

internal fun canSkipModelCheck(
    manual: Boolean,
    installedTag: String?,
    pending: Boolean,
    lastCheck: Long?,
    now: Long,
    intervalMillis: Long,
): Boolean =
    !manual &&
        installedTag != null &&
        !pending &&
        lastCheck != null &&
        now - lastCheck in 0 until intervalMillis

internal fun shouldOfferModel(
    tag: String,
    installedTag: String?,
    dismissedTag: String?,
    manual: Boolean,
): Boolean =
    (installedTag == null || compareVersions(tag, installedTag) > 0) &&
        (manual || dismissedTag != tag)
