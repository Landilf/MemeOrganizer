package ru.landilf.memeorganizer.data.update

import java.io.IOException
import javax.net.ssl.HttpsURLConnection

class GitHubHttpException(
    val statusCode: Int,
    val rateLimited: Boolean,
    val resetAtSeconds: Long?,
) :
    IOException(
        "GitHub HTTP $statusCode (rateLimited=$rateLimited, resetAtSeconds=$resetAtSeconds)"
    )

internal fun HttpsURLConnection.requireSuccessfulResponse() {
    val code = responseCode
    if (code in 200..299) return
    val remaining = getHeaderField("X-RateLimit-Remaining")
    throw GitHubHttpException(
        statusCode = code,
        rateLimited = code == 429 || (code == 403 && remaining == "0"),
        resetAtSeconds = getHeaderField("X-RateLimit-Reset")?.toLongOrNull(),
    )
}
