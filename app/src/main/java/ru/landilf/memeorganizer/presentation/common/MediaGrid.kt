package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun MediaGrid(
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.() -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(MEDIA_GRID_COLUMNS),
        modifier = modifier,
        state = state,
        contentPadding = PaddingValues(AppSpacing.mediaGrid),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.mediaGrid),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.mediaGrid),
        content = content,
    )
}
