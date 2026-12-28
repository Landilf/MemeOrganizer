package ru.landilf.memeorganizer.data.update

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal fun Context.hasInternetCapability(): Boolean {
    val manager = getSystemService(ConnectivityManager::class.java)
    val network = manager.activeNetwork ?: return false
    return manager
        .getNetworkCapabilities(network)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

internal fun openGitHubConnection(url: String): HttpsURLConnection {
    require(url.startsWith("https://")) { "Only HTTPS releases are supported" }
    return (URL(url).openConnection() as HttpsURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "MemeOrganizer-Android")
        setRequestProperty("Accept", "application/vnd.github+json")
    }
}
