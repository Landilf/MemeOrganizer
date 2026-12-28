package ru.landilf.memeorganizer.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GraphBlue = Color(0xFF2D488D)
private val FrameGray = Color(0xFFC1C1C1)
private val LightBlue = Color(0xFF9FC5EC)
private val BlueContainer = Color(0xFFDCEAF8)
private val DeepBlue = Color(0xFF10265B)

private val LightColors =
    lightColorScheme(
        primary = GraphBlue,
        onPrimary = Color.White,
        primaryContainer = GraphBlue,
        onPrimaryContainer = Color.White,
        inversePrimary = LightBlue,
        secondary = GraphBlue,
        onSecondary = Color.White,
        secondaryContainer = GraphBlue,
        onSecondaryContainer = Color.White,
        tertiary = Color(0xFF435F78),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFD1E4F5),
        onTertiaryContainer = Color(0xFF102D43),
        background = Color.White,
        onBackground = Color.Black,
        surface = Color.White,
        onSurface = Color.Black,
        surfaceVariant = Color(0xFFEAEAEA),
        onSurfaceVariant = Color(0xFF44474F),
        surfaceTint = GraphBlue,
        inverseSurface = Color(0xFF2C3039),
        inverseOnSurface = Color.White,
        outline = Color(0xFF737780),
        outlineVariant = FrameGray,
        scrim = Color.Black,
        surfaceBright = Color.White,
        surfaceDim = Color(0xFFDDDDDD),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFAFAFA),
        surfaceContainer = Color(0xFFF3F3F3),
        surfaceContainerHigh = Color(0xFFECECEC),
        surfaceContainerHighest = Color(0xFFE4E4E4),
        primaryFixed = BlueContainer,
        primaryFixedDim = LightBlue,
        onPrimaryFixed = DeepBlue,
        onPrimaryFixedVariant = GraphBlue,
        secondaryFixed = Color(0xFFE0E4ED),
        secondaryFixedDim = FrameGray,
        onSecondaryFixed = Color(0xFF191F2B),
        onSecondaryFixedVariant = Color(0xFF3E4759),
        tertiaryFixed = Color(0xFFD1E4F5),
        tertiaryFixedDim = Color(0xFFB3C8DA),
        onTertiaryFixed = Color(0xFF102D43),
        onTertiaryFixedVariant = Color(0xFF29465E),
    )

private val DarkColors =
    darkColorScheme(
        primary = LightBlue,
        onPrimary = Color(0xFF102657),
        primaryContainer = LightBlue,
        onPrimaryContainer = DeepBlue,
        inversePrimary = GraphBlue,
        secondary = LightBlue,
        onSecondary = DeepBlue,
        secondaryContainer = LightBlue,
        onSecondaryContainer = DeepBlue,
        tertiary = Color(0xFFB3C8DA),
        onTertiary = Color(0xFF163449),
        tertiaryContainer = Color(0xFF29465E),
        onTertiaryContainer = Color(0xFFD1E4F5),
        background = Color.Black,
        onBackground = Color.White,
        surface = Color(0xFF121212),
        onSurface = Color.White,
        surfaceVariant = Color(0xFF404145),
        onSurfaceVariant = Color(0xFFCACACA),
        surfaceTint = LightBlue,
        inverseSurface = Color(0xFFE8E8E8),
        inverseOnSurface = Color(0xFF202124),
        outline = Color(0xFF94979E),
        outlineVariant = Color(0xFF45474D),
        scrim = Color.Black,
        surfaceBright = Color(0xFF383838),
        surfaceDim = Color(0xFF121212),
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF1A1A1A),
        surfaceContainer = Color(0xFF202020),
        surfaceContainerHigh = Color(0xFF2B2B2B),
        surfaceContainerHighest = Color(0xFF353535),
        primaryFixed = BlueContainer,
        primaryFixedDim = LightBlue,
        onPrimaryFixed = DeepBlue,
        onPrimaryFixedVariant = GraphBlue,
        secondaryFixed = Color(0xFFE0E4ED),
        secondaryFixedDim = FrameGray,
        onSecondaryFixed = Color(0xFF191F2B),
        onSecondaryFixedVariant = Color(0xFF3E4759),
        tertiaryFixed = Color(0xFFD1E4F5),
        tertiaryFixedDim = Color(0xFFB3C8DA),
        onTertiaryFixed = Color(0xFF102D43),
        onTertiaryFixedVariant = Color(0xFF29465E),
    )
private val AppShapes =
    Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

@Composable
fun MemeOrganizerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = AppShapes,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun appTopBarColors() =
    TopAppBarDefaults.topAppBarColors(
        navigationIconContentColor = MaterialTheme.colorScheme.primary,
        actionIconContentColor = MaterialTheme.colorScheme.primary,
    )
