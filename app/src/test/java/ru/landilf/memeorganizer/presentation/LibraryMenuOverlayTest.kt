package ru.landilf.memeorganizer.presentation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryMenuOverlayTest {
    private val safe = IntRect(48, 24, 760, 336)
    private val sort = Rect(520f, 32f, 568f, 80f)
    private val add = Rect(688f, 184f, 744f, 240f)

    @Test
    fun sortOpensBelowItsButtonAndImportAbove() {
        val size = IntSize(280, 144)
        assertEquals(
            IntOffset(288, 80),
            libraryMenuOffset(sort, false, safe, size, LayoutDirection.Ltr),
        )
        assertEquals(
            IntOffset(464, 40),
            libraryMenuOffset(add, true, safe, size, LayoutDirection.Ltr),
        )
    }

    @Test
    fun tallMenusStayBetweenSystemBars() {
        val tall = IntSize(280, 300)
        assertEquals(
            IntOffset(288, 36),
            libraryMenuOffset(sort, false, safe, tall, LayoutDirection.Ltr),
        )
        assertEquals(
            IntOffset(464, 24),
            libraryMenuOffset(add, true, safe, tall, LayoutDirection.Ltr),
        )
    }

    @Test
    fun sideInsetsLimitBothLayoutDirections() {
        val size = IntSize(280, 144)
        val left = Rect(56f, 32f, 104f, 80f)
        assertEquals(48, libraryMenuOffset(left, false, safe, size, LayoutDirection.Ltr).x)
        assertEquals(56, libraryMenuOffset(left, false, safe, size, LayoutDirection.Rtl).x)
        assertEquals(480, libraryMenuOffset(add, true, safe, size, LayoutDirection.Rtl).x)
    }
}
