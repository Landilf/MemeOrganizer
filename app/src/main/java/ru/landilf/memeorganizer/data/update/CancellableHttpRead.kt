package ru.landilf.memeorganizer.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.resumeWithException

/** Disconnect on cancellation without blocking the caller on network I/O. */
internal suspend fun readHttpText(connection: HttpsURLConnection): String =
    suspendCancellableCoroutine { continuation ->
        val executor = Dispatchers.IO.asExecutor()
        continuation.invokeOnCancellation { executor.execute { connection.disconnect() } }
        executor.execute {
            try {
                if (!continuation.isActive) return@execute
                connection.requireSuccessfulResponse()
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                continuation.resumeWith(Result.success(text))
            } catch (error: Exception) {
                continuation.resumeWithException(error)
            } finally {
                connection.disconnect()
            }
        }
    }
