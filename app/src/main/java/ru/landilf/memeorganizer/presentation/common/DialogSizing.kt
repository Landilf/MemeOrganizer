package ru.landilf.memeorganizer.presentation.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp

/** Leaves space for the dialog title, actions and screen margins. */
@Composable
fun dialogListMaxHeight(): Dp {
    val height = LocalWindowInfo.current.containerSize.height
    return with(LocalDensity.current) { height.toDp() * 0.6f }
}
