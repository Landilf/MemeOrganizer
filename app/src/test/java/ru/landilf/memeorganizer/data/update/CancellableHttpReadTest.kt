package ru.landilf.memeorganizer.data.update

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.URL
import java.security.Principal
import java.security.cert.Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellableHttpReadTest {
    @Test
    fun cancellingBlockedReadDisconnectsConnection() = runBlocking {
        val started = CountDownLatch(1)
        val disconnected = CountDownLatch(1)
        val connection =
            object : HttpsURLConnection(URL("https://example.com")) {
                override fun getResponseCode(): Int = 200

                override fun getInputStream(): InputStream {
                    started.countDown()
                    disconnected.await(5, TimeUnit.SECONDS)
                    return ByteArrayInputStream(byteArrayOf())
                }

                override fun disconnect() {
                    disconnected.countDown()
                }

                override fun usingProxy() = false

                override fun connect() = Unit

                override fun getCipherSuite(): String = ""

                override fun getLocalCertificates(): Array<Certificate>? = null

                override fun getServerCertificates(): Array<Certificate> = emptyArray()

                override fun getPeerPrincipal(): Principal? = null

                override fun getLocalPrincipal(): Principal? = null
            }
        val job = launch { readHttpText(connection) }
        assertTrue(withContext(Dispatchers.IO) { started.await(5, TimeUnit.SECONDS) })
        withTimeout(5.seconds) { job.cancelAndJoin() }
        assertTrue(withContext(Dispatchers.IO) { disconnected.await(5, TimeUnit.SECONDS) })
    }
}
