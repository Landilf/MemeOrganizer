package ru.landilf.memeorganizer.presentation.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Leaves space for the dialog title, actions and screen margins. */
@Composable
fun dialogListMaxHeight(): Dp = LocalConfiguration.current.screenHeightDp.dp * 0.6f
