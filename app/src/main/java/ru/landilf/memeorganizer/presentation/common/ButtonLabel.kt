package ru.landilf.memeorganizer.presentation.common

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign

@Composable
internal fun ButtonLabel(text: String, color: Color = Color.Unspecified) {
    Text(text, color = color, textAlign = TextAlign.Center)
}
