package ru.landilf.memeorganizer.data.ml

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.pm.PackageInfoCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.update.readHttpText
import ru.landilf.memeorganizer.data.update.requireSuccessfulResponse
import ru.landilf.memeorganizer.data.update.UpdateNotifier
import ru.landilf.memeorganizer.data.update.UpdateKind
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection

private val Context.modelUpdateDataStore by preferencesDataStore("model_update")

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
    val compatibility: ReleaseCompatibility? = null
)

sealed interface ModelUpdateCheck {
    data object UpToDate : ModelUpdateCheck
    data object Offline : ModelUpdateCheck
    data class Available(val release: ModelRelease) : ModelUpdateCheck
}

sealed interface ModelDownloadProgress {
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : ModelDownloadProgress
    data object Installing : ModelDownloadProgress
}

class ModelUpdateOfflineException : IllegalStateException("No internet connection")
class MissingModelCompatibilityException : IllegalStateException("Release compatibility metadata is missing")

@Singleton
class GitHubModelUpdater @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val installer: LocalModelInstaller,
    private val notifier: UpdateNotifier
) {
    private val downloadMutex = Mutex()
    suspend fun checkForUpdate(manual: Boolean, intervalMillis: Long): ModelUpdateCheck = withContext(Dispatchers.IO) {
        if (!isOnline()) {
            if (!manual) context.modelUpdateDataStore.edit { it[PENDING_CHECK] = true }
            return@withContext ModelUpdateCheck.Offline
        }
        val preferences = context.modelUpdateDataStore.data.first()
        val lastCheck = preferences[LAST_SUCCESSFUL_CHECK]
        val installedTag = installer.activePackage()?.releaseTag
        if (!manual && installedTag != null && preferences[PENDING_CHECK] != true && lastCheck != null &&
            System.currentTimeMillis() - lastCheck in 0 until intervalMillis
        ) return@withContext ModelUpdateCheck.UpToDate
        val release = latestCompatibleRelease()
        context.modelUpdateDataStore.edit { stored ->
            stored[LAST_SUCCESSFUL_CHECK] = System.currentTimeMillis()
            stored.remove(PENDING_CHECK)
            if (installedTag == null) stored.remove(INSTALLED_TAG) else stored[INSTALLED_TAG] =
                installedTag
        }
        if (release == null) return@withContext ModelUpdateCheck.UpToDate
        val dismissedTag = preferences[DISMISSED_TAG]
        if (installedTag != null && compareVersions(
                release.tag,
                installedTag
            ) <= 0
        ) return@withContext ModelUpdateCheck.UpToDate
        if (!manual && dismissedTag == release.tag) return@withContext ModelUpdateCheck.UpToDate
        ModelUpdateCheck.Available(release)
    }

    /**
     * Lists installable model bundles for the developer picker. Unlike automatic updates, this
     * intentionally includes prereleases and allows selecting an older package.
     */
    suspend fun availableReleases(): List<ModelRelease> = withContext(Dispatchers.IO) {
        if (!isOnline()) throw ModelUpdateOfflineException()
        val releases = loadReleasePages()
        releases.mapNotNull { release ->
            if (release.getBoolean("draft")) return@mapNotNull null
            runCatching { release.toModelRelease(loadChecksum = false) }
                .onFailure { error ->
                    AppLogger.ml {
                        "update.release.skip tag=${release.optString("tag_name")} type=${error.javaClass.simpleName}"
                    }
                }
                .getOrNull()
        }.sortedWith { left, right -> compareVersions(right.tag, left.tag) }
    }

    /** Resolves compatibility before the developer is asked to confirm a download. */
    suspend fun checkReleaseCompatibility(release: ModelRelease): ModelRelease = withContext(Dispatchers.IO) {
        if (!isOnline()) throw ModelUpdateOfflineException()
        val url = release.compatibilityUrl ?: throw MissingModelCompatibilityException()
        val compatibility = ReleaseCompatibility.parse(JSONObject(downloadText(url)), release.tag, release.archiveName)
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        compatibility.requireSupported(PackageInfoCompat.getLongVersionCode(packageInfo))
        release.copy(compatibility = compatibility)
    }

    suspend fun dismiss(release: ModelRelease) {
        context.modelUpdateDataStore.edit { it[DISMISSED_TAG] = release.tag }
    }

    suspend fun recordInstalledTag(tag: String?) {
        if (tag == null) return
        context.modelUpdateDataStore.edit { it[INSTALLED_TAG] = tag }
    }

    suspend fun downloadAndInstall(
        release: ModelRelease,
        onProgress: (ModelDownloadProgress) -> Unit
    ) = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            notifier.track(UpdateKind.Model, release.tag) {
                if (!isOnline()) throw ModelUpdateOfflineException()
                AppLogger.ml { "update.download.start tag=${release.tag} bytes=${release.archiveSizeBytes}" }
                val compatibility = release.compatibility ?: release.compatibilityUrl?.let {
                    ReleaseCompatibility.parse(JSONObject(downloadText(it)), release.tag, release.archiveName)
                }
                val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                compatibility?.requireSupported(PackageInfoCompat.getLongVersionCode(packageInfo))
                val archiveSha256 = release.archiveSha256
                    ?: checksumFor(downloadText(release.checksumsUrl), release.archiveName)
                require(archiveSha256.matches(Regex("[0-9a-fA-F]{64}"))) { "Invalid archive SHA-256" }
                val directory = File(context.filesDir, "model-download")
                check(directory.isDirectory || directory.mkdirs()) { "Cannot create model download directory" }
                val archive = File(directory, "$archiveSha256.part")
                directory.listFiles()?.filter { it != archive }?.forEach { it.delete() }
                downloadArchive(release, archive) { downloaded, total ->
                    onProgress(ModelDownloadProgress.Downloading(downloaded, total))
                    runCatching { notifier.progress(UpdateKind.Model, downloaded, total) }
                }
                onProgress(ModelDownloadProgress.Installing)
                runCatching { notifier.progress(UpdateKind.Model, release.archiveSizeBytes, release.archiveSizeBytes, installing = true) }
                if (!verifyArchive(archive, archiveSha256)) {
                    archive.delete()
                    throw IOException("Downloaded model archive checksum mismatch")
                }
                archive.inputStream().use { input ->
                    installer.installDownloaded(input, archiveSha256, release.tag, compatibility) {}
                }
                archive.delete()
                context.modelUpdateDataStore.edit {
                    it[INSTALLED_TAG] = release.tag
                    it.remove(DISMISSED_TAG)
                }
                AppLogger.ml { "update.download.done tag=${release.tag}" }
            }
        }
    }

    private suspend fun downloadArchive(
        release: ModelRelease,
        archive: File,
        report: (Long, Long) -> Unit
    ) {
        val total = release.archiveSizeBytes
        require(total > 0) { "Invalid model archive size" }
        if (archive.length() > total) check(archive.delete()) { "Cannot reset model download" }
        var retries = 0
        while (archive.length() < total) {
            currentCoroutineContext().ensureActive()
            val offset = archive.length()
            report(offset, total)
            val connection = openConnection(release.archiveUrl)
            try {
                if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
                val status = networkRead { connection.responseCode }
                val append = when {
                    status == HttpsURLConnection.HTTP_PARTIAL && offset > 0 -> {
                        val range = connection.getHeaderField("Content-Range").orEmpty()
                        if (!isValidModelDownloadRange(range, offset, total)) {
                            check(archive.delete()) { "Cannot reset invalid model download" }
                            throw IOException("Invalid model download range")
                        }
                        true
                    }
                    status == HttpsURLConnection.HTTP_OK -> false
                    else -> {
                        connection.requireSuccessfulResponse()
                        throw IOException("Unexpected model download response: HTTP $status")
                    }
                }
                var downloaded = if (append) offset else 0L
                var lastReported = downloaded - REPORT_INTERVAL
                if (!append) report(0, total)
                networkRead { connection.inputStream }.buffered().use { input ->
                    archive.outputStreamForDownload(append).buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = networkRead { input.read(buffer) }
                            if (count < 0) break
                            if (downloaded + count > total) throw IOException("Model archive exceeds expected size")
                            output.write(buffer, 0, count)
                            downloaded += count
                            if (downloaded - lastReported >= REPORT_INTERVAL || downloaded == total) {
                                lastReported = downloaded
                                report(downloaded, total)
                            }
                        }
                    }
                }
                if (downloaded != total) throw ModelDownloadNetworkException(EOFException("Model download ended prematurely"))
            } catch (error: ModelDownloadNetworkException) {
                val retryDelay = modelDownloadRetryDelay(retries) ?: throw error
                retries++
                AppLogger.ml { "update.download.retry attempt=$retries delay_ms=$retryDelay type=${error.cause?.javaClass?.simpleName}" }
                connection.disconnect()
                delay(retryDelay)
            } finally {
                connection.disconnect()
            }
        }
        report(total, total)
    }

    private fun File.outputStreamForDownload(append: Boolean) = java.io.FileOutputStream(this, append)

    private suspend fun verifyArchive(archive: File, expected: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        archive.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }

    private suspend fun latestCompatibleRelease(): ModelRelease? {
        val candidates = loadReleasePages()
            .filter { !it.getBoolean("draft") && !it.getBoolean("prerelease") }
            .mapNotNull { json -> runCatching { json.toModelRelease(loadChecksum = false) }.getOrNull() }
            .sortedWith { left, right -> compareVersions(right.tag, left.tag) }
        val appVersion = PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
        for (candidate in candidates) {
            val url = candidate.compatibilityUrl ?: continue
            // Network and malformed metadata errors are surfaced, not treated as incompatibility.
            val compatibility = ReleaseCompatibility.parse(JSONObject(downloadText(url)), candidate.tag, candidate.archiveName)
            if (compatibility.supports(appVersion)) return candidate.copy(compatibility = compatibility)
        }
        return null
    }

    private suspend fun loadReleasePages(): List<JSONObject> = collectReleasePages { page ->
        val json = org.json.JSONArray(readHttpText(openConnection("$ALL_RELEASES_URL&page=$page")))
        List(json.length()) { index -> json.getJSONObject(index) }
    }

    private fun JSONObject.toModelRelease(loadChecksum: Boolean): ModelRelease {
        val tag = getString("tag_name")
        require(VERSION_PATTERN.matches(tag)) { "Unsupported model release tag" }
        val assets = getJSONArray("assets")
        fun asset(predicate: (String) -> Boolean): JSONObject? = (0 until assets.length())
            .asSequence().map { assets.getJSONObject(it) }
            .firstOrNull { predicate(it.getString("name")) }

        val archive =
            requireNotNull(asset { it.endsWith(".tar.gz") }) { "Model archive is missing" }
        val checksums = requireNotNull(asset {
            it.equals(
                "SHA256SUMS.txt",
                ignoreCase = true
            )
        }) { "SHA256SUMS.txt is missing" }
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
            archiveSha256 = if (loadChecksum) {
                checksumFor(downloadText(checksumsUrl), archiveName)
            } else {
                null
            }
        )
    }

    private fun downloadText(url: String): String {
        val connection = openConnection(url)
        return try {
            connection.requireSuccessfulResponse()
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun checksumFor(contents: String, archiveName: String): String = contents.lineSequence()
        .mapNotNull { line -> CHECKSUM_PATTERN.matchEntire(line.trim()) }
        .firstOrNull { it.groupValues[2].removePrefix("*") == archiveName }
        ?.groupValues?.get(1)?.lowercase()
        ?: error("Archive checksum is missing")

    private fun openConnection(url: String): HttpsURLConnection {
        require(url.startsWith("https://")) { "Only HTTPS releases are supported" }
        return (URL(url).openConnection() as HttpsURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MemeOrganizer-Android")
            setRequestProperty("Accept-Encoding", "identity")
        }
    }

    private fun isOnline(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(network)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun compareVersions(left: String, right: String): Int {
        val l =
            requireNotNull(VERSION_PATTERN.matchEntire(left)).groupValues.drop(1).map(String::toInt)
        val r = requireNotNull(VERSION_PATTERN.matchEntire(right)).groupValues.drop(1)
            .map(String::toInt)
        return l.zip(r).firstOrNull { it.first != it.second }?.let { it.first.compareTo(it.second) }
            ?: 0
    }

    private companion object {
        const val ALL_RELEASES_URL =
            "https://api.github.com/repos/alexo375/meme-organizer/releases?per_page=100"
        val INSTALLED_TAG = stringPreferencesKey("installed_model_release_tag")
        val DISMISSED_TAG = stringPreferencesKey("dismissed_model_release_tag")
        val LAST_SUCCESSFUL_CHECK = longPreferencesKey("last_successful_check_ms")
        val PENDING_CHECK = booleanPreferencesKey("pending_check")
        val VERSION_PATTERN = Regex("v(\\d+)\\.(\\d+)\\.(\\d+)-mobile")
        val CHECKSUM_PATTERN = Regex("([0-9a-fA-F]{64})\\s+(.+)")
        const val REPORT_INTERVAL = 256L * 1024L
    }
}

class ModelDownloadNetworkException(cause: IOException) : IOException(cause)

private inline fun <T> networkRead(block: () -> T): T = try {
    block()
} catch (error: IOException) {
    if (error is SocketException || error is SocketTimeoutException || error is UnknownHostException || error is EOFException) {
        throw ModelDownloadNetworkException(error)
    }
    throw error
}

private fun modelDownloadRetryDelay(retries: Int): Long? = when (retries) {
    0 -> 15_000L
    1 -> 30_000L
    else -> null
}

internal fun isValidModelDownloadRange(value: String, offset: Long, total: Long): Boolean {
    val match = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(value) ?: return false
    val start = match.groupValues[1].toLongOrNull() ?: return false
    val end = match.groupValues[2].toLongOrNull() ?: return false
    val size = match.groupValues[3].toLongOrNull() ?: return false
    return start == offset && size == total && end >= start && end < total
}

/** Fetch all pages before sorting: GitHub's release order is not semantic version order. */
internal suspend fun <T> collectReleasePages(fetch: suspend (Int) -> List<T>): List<T> {
    val releases = mutableListOf<T>()
    var page = 1
    while (true) {
        currentCoroutineContext().ensureActive()
        val results = fetch(page)
        if (results.isEmpty()) return releases
        releases.addAll(results)
        check(page < Int.MAX_VALUE) { "Too many release pages" }
        page++
    }
}
