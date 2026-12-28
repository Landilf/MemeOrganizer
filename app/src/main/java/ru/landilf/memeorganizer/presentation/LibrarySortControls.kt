package ru.landilf.memeorganizer.presentation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.common.MenuItemPadding
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun LibrarySortPanel(
    appSettings: AppSettings,
    sortMenuExpanded: Boolean,
    onLibrarySortSelected: (LibrarySort) -> Unit,
    onLibrarySortDirectionSelected: (SortDirection) -> Unit,
) {
    AnimatedExpander(expanded = appSettings.expandableSortMenu && sortMenuExpanded) {
        Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .selectableGroup()
                        .padding(horizontal = AppSpacing.element, vertical = AppSpacing.element),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.element),
            ) {
                LibrarySort.entries.forEach { sort ->
                    SortExpanderOption(
                        sort = sort,
                        selected = sort == appSettings.librarySort,
                        direction = appSettings.librarySortDirection,
                        onClick = {
                            if (sort == appSettings.librarySort) {
                                onLibrarySortDirectionSelected(
                                    appSettings.librarySortDirection.next()
                                )
                            } else {
                                onLibrarySortSelected(sort)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SortMenuOption(
    sort: LibrarySort,
    selected: LibrarySort,
    direction: SortDirection,
    iconOnRight: Boolean,
    onSortSelected: (LibrarySort) -> Unit,
    onDirectionSelected: (SortDirection) -> Unit,
) {
    DropdownMenuItem(
        text = {
            val directionIcon: @Composable () -> Unit = {
                Box(Modifier.size(24.dp)) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = sort == selected,
                        enter = fadeIn(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS)),
                        exit = fadeOut(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS)),
                    ) {
                        SortDirectionIcon(direction = direction)
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.element),
            ) {
                if (!iconOnRight) directionIcon()
                Text(
                    text = stringResource(sort.label),
                    modifier = Modifier.weight(1f).basicMarquee(iterations = Int.MAX_VALUE),
                    style = MaterialTheme.typography.titleSmall,
                    color =
                        if (sort == selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                if (iconOnRight) directionIcon()
            }
        },
        onClick = {
            if (sort == selected) onDirectionSelected(direction.next()) else onSortSelected(sort)
        },
        contentPadding = MenuItemPadding,
    )
}

@Composable
private fun SortExpanderOption(
    sort: LibrarySort,
    selected: Boolean,
    direction: SortDirection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val icon =
        when (sort) {
            LibrarySort.AddedAt -> Icons.Default.CalendarToday
            LibrarySort.UsageCount -> Icons.Default.BarChart
            LibrarySort.MediaType -> Icons.Default.PermMedia
        }
    val directionDescription =
        stringResource(
            if (direction == SortDirection.Ascending) R.string.library_sort_ascending
            else R.string.library_sort_descending
        )
    Surface(
        modifier =
            modifier
                .semantics { if (selected) stateDescription = directionDescription }
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color =
            if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface,
        contentColor =
            if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.primary,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 112.dp)
                    .padding(horizontal = AppSpacing.caption, vertical = AppSpacing.element),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top,
        ) {
            Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp))
                if (selected) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).size(24.dp),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector =
                                    if (direction == SortDirection.Ascending)
                                        Icons.Default.ArrowUpward
                                    else Icons.Default.ArrowDownward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(AppSpacing.caption))
            Text(
                text = stringResource(sort.label),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}
