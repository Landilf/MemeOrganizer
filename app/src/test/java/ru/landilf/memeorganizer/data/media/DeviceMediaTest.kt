package ru.landilf.memeorganizer.data.media

import java.io.ByteArrayInputStream
import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceMediaTest {
    @Test
    fun shortReadsAndBufferBoundariesMatchImportDigest() = runTest {
        for (size in listOf(0, 1, 65535, 65536, 65537, 131077)) {
            val bytes = ByteArray(size) { it.toByte() }
            val stream =
                object : ByteArrayInputStream(bytes) {
                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                        super.read(buffer, offset, minOf(19, length))
                }
            assertEquals(
                MessageDigest.getInstance("SHA-256").digest(bytes).toHexString(),
                stream.mediaHash(),
            )
        }
    }
}
