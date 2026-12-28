package ru.landilf.memeorganizer.data.search

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EmbeddingCodecTest {
    @Test
    fun readsAndWritesLittleEndianFloats() {
        val bytes = byteArrayOf(0, 0, -128, 63, 0, 0, 0, -64)
        val vector = floatArrayOf(1f, -2f)
        assertArrayEquals(bytes, EmbeddingCodec.encode(vector))
        assertArrayEquals(vector, EmbeddingCodec.decode(bytes, 2), 0f)
    }

    @Test
    fun rejectsTruncatedAndOversizedVectors() {
        for (size in listOf(0, 7, 9, 12)) {
            assertThrows(IllegalArgumentException::class.java) {
                EmbeddingCodec.decode(ByteArray(size), 2)
            }
        }
    }

    @Test
    fun distinguishesOppositeAndOrthogonalUnitVectors() {
        val x = floatArrayOf(1f, 0f)
        assertEquals(-1f, EmbeddingCodec.cosine(x, floatArrayOf(-1f, 0f)), 0f)
        assertEquals(0f, EmbeddingCodec.cosine(x, floatArrayOf(0f, 1f)), 0f)
    }

    @Test
    fun clampsRoundingErrorsAtBothEnds() {
        val x = floatArrayOf(1f)
        assertEquals(1f, EmbeddingCodec.cosine(x, floatArrayOf(1.0000001f)), 0f)
        assertEquals(-1f, EmbeddingCodec.cosine(x, floatArrayOf(-1.0000001f)), 0f)
    }

    @Test
    fun refusesToCompareDifferentDimensions() {
        assertThrows(IllegalArgumentException::class.java) {
            EmbeddingCodec.cosine(floatArrayOf(1f), floatArrayOf(1f, 0f))
        }
    }
}
