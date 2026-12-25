package ru.landilf.memeorganizer.data.update

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val Context.appUpdateDataStore by preferencesDataStore("app_update")

data class AppRelease(
    val tag: String,
    val versionCode: Long,
    val url: String,
    val size: Long,
    val sha256: String?,
)

sealed interface AppUpdateCheck {
    data object UpToDate : AppUpdateCheck

    data object Offline : AppUpdateCheck

    data class Available(val release: AppRelease) : AppUpdateCheck
}

class AppUpdateOfflineException : IllegalStateException("No internet connection")

class AppUpdateIncompatibleException :
    IllegalStateException("APK package, version or signature does not match")

internal fun releaseVersionCode(tag: String): Long? {
    val match = Regex("v(\\d+)\\.(\\d+)\\.(\\d+)").matchEntire(tag) ?: return null
    val parts = match.groupValues.drop(1).map { it.toLongOrNull() ?: return null }
    if (parts[0] > 2_100 || parts[1] >= 1_000 || parts[2] >= 1_000) return null
    return parts[0] * 1_000_000 + parts[1] * 1_000 + parts[2]
}

@Singleton
class GitHubAppUpdater
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val notifier: UpdateNotifier,
) {
    suspend fun check(manual: Boolean, intervalMillis: Long): AppUpdateCheck =
        withContext(Dispatchers.IO) {
            if (!isOnline()) {
                if (!manual) context.appUpdateDataStore.edit { it[PENDING_CHECK] = true }
                return@withContext AppUpdateCheck.Offline
            }
            val preferences = context.appUpdateDataStore.data.first()
            val lastCheck = preferences[LAST_SUCCESSFUL_CHECK]
            if (
                !manual &&
                    preferences[PENDING_CHECK] != true &&
                    lastCheck != null &&
                    System.currentTimeMillis() - lastCheck in 0 until intervalMillis
            )
                return@withContext AppUpdateCheck.UpToDate
            val release = JSONObject(readHttpText(openConnection(LATEST_URL)))
            check(!release.optBoolean("draft") && !release.optBoolean("prerelease"))
            val tag = release.getString("tag_name")
            val versionCode = requireNotNull(releaseVersionCode(tag)) { "Invalid release tag" }
            val installed = context.packageManager.getPackageInfo(context.packageName, 0)
            val installedCode =
                if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode
                else {
                    @Suppress("DEPRECATION") installed.versionCode.toLong()
                }
            if (versionCode <= installedCode) {
                recordSuccessfulCheck()
                return@withContext AppUpdateCheck.UpToDate
            }
            if (!manual && context.appUpdateDataStore.data.first()[DISMISSED_TAG] == tag) {
                recordSuccessfulCheck()
                return@withContext AppUpdateCheck.UpToDate
            }
            val assets = release.getJSONArray("assets")
            val apk =
                (0 until assets.length())
                    .map { assets.getJSONObject(it) }
                    .single { it.getString("name") == "MemeOrganizer.apk" }
            val url = apk.getString("browser_download_url")
            require(url.startsWith("https://github.com/Landilf/MemeOrganizer/releases/download/"))
            val size = apk.getLong("size")
            require(size > 0 && size <= MAX_APK_BYTES)
            val digest =
                apk.optString("digest").removePrefix("sha256:").takeIf {
                    it.matches(Regex("[0-9a-fA-F]{64}"))
                }
            recordSuccessfulCheck()
            AppUpdateCheck.Available(AppRelease(tag, versionCode, url, size, digest))
        }

    suspend fun dismiss(release: AppRelease) {
        context.appUpdateDataStore.edit { it[DISMISSED_TAG] = release.tag }
    }

    private suspend fun recordSuccessfulCheck() {
        context.appUpdateDataStore.edit {
            it[LAST_SUCCESSFUL_CHECK] = System.currentTimeMillis()
            it.remove(PENDING_CHECK)
        }
    }

    suspend fun download(release: AppRelease, progress: (Long, Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            notifier.track(UpdateKind.App, release.tag) {
                if (!isOnline()) throw AppUpdateOfflineException()
                val directory =
                    File(context.cacheDir, "app_update").apply { check(mkdirs() || isDirectory) }
                val temp = File(directory, "download.tmp")
                val apk = File(directory, "MemeOrganizer.apk")
                try {
                    val connection = openConnection(release.url)
                    try {
                        check(connection.responseCode in 200..299) { "Cannot download app release" }
                        val digest = MessageDigest.getInstance("SHA-256")
                        var downloaded = 0L
                        var lastReported = 0L
                        connection.inputStream.use { input ->
                            temp.outputStream().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    downloaded += count
                                    check(downloaded <= release.size && downloaded <= MAX_APK_BYTES)
                                    digest.update(buffer, 0, count)
                                    output.write(buffer, 0, count)
                                    if (
                                        downloaded - lastReported >= 256 * 1024 ||
                                            downloaded == release.size
                                    ) {
                                        progress(downloaded, release.size)
                                        runCatching {
                                            notifier.progress(
                                                UpdateKind.App,
                                                downloaded,
                                                release.size,
                                            )
                                        }
                                        lastReported = downloaded
                                    }
                                }
                            }
                        }
                        check(downloaded == release.size) { "Incomplete APK download" }
                        val hash =
                            digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                        check(
                            release.sha256 == null || hash.equals(release.sha256, ignoreCase = true)
                        )
                    } finally {
                        connection.disconnect()
                    }
                    validateApk(temp, release.versionCode)
                    check(!apk.exists() || apk.delete())
                    check(temp.renameTo(apk))
                    apk
                } finally {
                    temp.delete()
                }
            }
        }

    private fun validateApk(file: File, versionCode: Long) {
        val manager = context.packageManager
        @Suppress("DEPRECATION")
        val flags =
            if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val archive =
            manager.getPackageArchiveInfo(file.absolutePath, flags)
                ?: throw AppUpdateIncompatibleException()
        val installed = manager.getPackageInfo(context.packageName, flags)
        @Suppress("DEPRECATION")
        val apkVersion =
            if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode
            else archive.versionCode.toLong()
        @Suppress("DEPRECATION")
        val apkSignatures =
            if (Build.VERSION.SDK_INT >= 28) archive.signingInfo?.apkContentsSigners
            else archive.signatures
        @Suppress("DEPRECATION")
        val currentSignatures =
            if (Build.VERSION.SDK_INT >= 28) installed.signingInfo?.apkContentsSigners
            else installed.signatures
        if (
            archive.packageName != context.packageName ||
                apkVersion != versionCode ||
                apkSignatures.isNullOrEmpty() ||
                currentSignatures.isNullOrEmpty() ||
                apkSignatures.toSet() != currentSignatures.toSet()
        )
            throw AppUpdateIncompatibleException()
    }

    private fun isOnline(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return false
        return manager
            .getNetworkCapabilities(network)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun openConnection(url: String): HttpsURLConnection {
        require(url.startsWith("https://"))
        return (URL(url).openConnection() as HttpsURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "MemeOrganizer-Android")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
    }

    private companion object {
        const val LATEST_URL = "https://api.github.com/repos/Landilf/MemeOrganizer/releases/latest"
        const val MAX_APK_BYTES = 512L * 1024 * 1024
        val DISMISSED_TAG = stringPreferencesKey("dismissed_app_release_tag")
        val LAST_SUCCESSFUL_CHECK = longPreferencesKey("last_successful_check_ms")
        val PENDING_CHECK = booleanPreferencesKey("pending_check")
    }
}
