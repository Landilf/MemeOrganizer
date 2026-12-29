package ru.landilf.memeorganizer.presentation.library

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.util.LruCache
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.domain.repository.SharePreferences
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS as TRANSITION_MS
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

internal val LocalSystemShareMenu = staticCompositionLocalOf { false }

internal data class ShareTarget(
    val component: ComponentName,
    val mime: String,
    val label: String,
    val info: ResolveInfo,
)

private data class ShareApps(
    val main: List<ShareTarget>,
    val extra: List<ShareTarget>,
    val preferences: SharePreferences,
    val catalog: ShareCatalog,
)

// Keep both sets of handlers while the sheet is open. Changing a preference only reroutes them.
private class ShareCatalog(val standard: List<ShareTarget>, val files: List<ShareTarget>) {
    val mediaPackages = standard.map { it.component.packageName }.toSet()
    val filePackages = files.map { it.component.packageName }.toSet()

    fun arrange(meme: Meme, preferences: SharePreferences): ShareApps {
        val actions =
            shareRoutes(meme.mimeType, standard, files, meme.mediaType, preferences.fileTypes) {
                    it.component.packageName
                }
                .map { it.first }
                .distinctBy { it.component }
                .sortedWith(
                    shareOrder(preferences.counts, { it.component.packageName }, { it.label })
                )
        val (visible, more) =
            actions.partition {
                isShareActionVisible(
                    it.component.packageName,
                    it.component.className,
                    preferences.visibility,
                )
            }
        return ShareApps(visible, more, preferences, this)
    }
}

private fun Context.shareTargets(meme: Meme, preferences: SharePreferences): ShareApps {
    val pm = packageManager
    fun matches(type: String) =
        pm.queryIntentActivities(
                Intent(Intent.ACTION_SEND).setType(type),
                PackageManager.MATCH_DEFAULT_ONLY,
            )
            .filter {
                val activity = it.activityInfo
                activity.exported &&
                    activity.packageName != packageName &&
                    (activity.permission == null ||
                        checkSelfPermission(activity.permission) ==
                            PackageManager.PERMISSION_GRANTED)
            }
            .map { info ->
                val activity = info.activityInfo
                ShareTarget(
                    ComponentName(activity.packageName, activity.name),
                    type,
                    info.loadLabel(pm).toString(),
                    info,
                )
            }
    return ShareCatalog(matches(meme.mimeType), matches(FILE_MIME)).arrange(meme, preferences)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareMenu(
    meme: Meme,
    loadPreferences: suspend () -> SharePreferences,
    saveAction: suspend (String, Boolean) -> Unit,
    saveTypes: suspend (String, Set<MemeMediaType>) -> Unit,
    onDismiss: () -> Unit,
    onShare: (ShareTarget) -> Unit,
) {
    var editing by rememberSaveable(meme.id) { mutableStateOf(false) }
    var selected by rememberSaveable(meme.id) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var targets by remember(meme.id, context) { mutableStateOf<Result<ShareApps>?>(null) }
    LaunchedEffect(meme.id, context) {
        targets =
            withContext(Dispatchers.IO) {
                runCatching { context.shareTargets(meme, loadPreferences()) }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        AppLogger.app {
                            "media.share.targets.failed type=${error.javaClass.simpleName}"
                        }
                    }
            }
    }
    val currentApps = targets?.getOrNull()
    suspend fun update(preferences: SharePreferences) {
        val catalog = currentApps?.catalog ?: return
        targets =
            Result.success(withContext(Dispatchers.Default) { catalog.arrange(meme, preferences) })
    }
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxHeight(0.85f)) {
            ShareHeader(meme, editing) { editing = !editing }
            ShareGrid(
                currentApps,
                targets?.isFailure == true,
                Modifier.weight(1f),
                editing,
                saving,
                onMove = { app, add ->
                    val preferences = currentApps?.preferences ?: return@ShareGrid
                    val action = app.component.flattenToString()
                    saving = true
                    scope.launch {
                        try {
                            saveAction(action, add)
                            update(
                                preferences.copy(
                                    visibility = preferences.visibility + (action to add)
                                )
                            )
                        } catch (_: IOException) {
                            Toast.makeText(
                                    context,
                                    R.string.library_share_save_error,
                                    Toast.LENGTH_SHORT,
                                )
                                .show()
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { app ->
                if (!saving) {
                    if (editing) selected = app.component.flattenToString() else onShare(app)
                }
            }
        }
        if (editing && currentApps != null && selected != null) {
            val app =
                (currentApps.main + currentApps.extra).firstOrNull {
                    it.component.flattenToString() == selected
                }
            if (app != null) {
                val name = app.component.packageName
                ShareTypeDialog(
                    label = app.label,
                    initial = currentApps.preferences.fileTypes[name] ?: defaultFileTypes(name),
                    current = meme.mediaType,
                    acceptsMedia = name in currentApps.catalog.mediaPackages,
                    acceptsFiles = name in currentApps.catalog.filePackages,
                    onDismiss = { selected = null },
                    onSave = { types ->
                        saveTypes(name, types)
                        val preferences = currentApps.preferences
                        update(
                            preferences.copy(fileTypes = preferences.fileTypes + (name to types))
                        )
                        selected = null
                    },
                )
            }
        }
    }
}

@Composable
private fun ShareGrid(
    apps: ShareApps?,
    failed: Boolean,
    modifier: Modifier,
    editing: Boolean,
    saving: Boolean,
    onMove: (ShareTarget, Boolean) -> Unit,
    onShare: (ShareTarget) -> Unit,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val iconSize = with(LocalDensity.current) { 48.dp.roundToPx() }
    val icons = remember(iconSize) { LruCache<ComponentName, ImageBitmap>(48) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(editing) {
        if (editing) {
            // Let the grid anchor the previous first tile after inserting the hint.
            withFrameNanos {}
            gridState.animateScrollToItem(0)
        }
    }
    LazyVerticalGrid(
        state = gridState,
        modifier = modifier,
        columns = GridCells.Adaptive(80.dp),
        contentPadding =
            PaddingValues(horizontal = AppSpacing.section, vertical = AppSpacing.element),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.subsection),
    ) {
        if (editing) {
            item(key = "edit-hint", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.library_share_edit_hint),
                    modifier =
                        Modifier.animateItem(
                            fadeInSpec = tween(TRANSITION_MS),
                            fadeOutSpec = tween(TRANSITION_MS),
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (apps == null || apps.main.isEmpty()) {
            item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.padding(AppSpacing.section), contentAlignment = Alignment.Center) {
                    when {
                        apps == null && !failed -> AppCircularProgressIndicator()
                        failed ->
                            Text(
                                stringResource(R.string.library_share_load_error),
                                color = MaterialTheme.colorScheme.error,
                            )
                        apps != null && apps.extra.isNotEmpty() ->
                            Text(stringResource(R.string.library_share_none_selected))
                        else -> Text(stringResource(R.string.library_share_empty))
                    }
                }
            }
        }
        if (apps != null) {
            fun tiles(targets: List<ShareTarget>, add: Boolean) {
                items(targets, key = { it.component.flattenToString() }) { app ->
                    ShareApp(
                        app = app,
                        modifier = Modifier.animateItem(placementSpec = tween(TRANSITION_MS)),
                        icons = icons,
                        iconSize = iconSize,
                        editing = editing,
                        add = add,
                        saving = saving,
                        onMove = { onMove(app, add) },
                        onClick = { onShare(app) },
                    )
                }
            }
            tiles(apps.main, false)
            if (apps.extra.isNotEmpty()) {
                // Keep the same full-width row and expansion state when editing changes.
                item(key = "hidden-toggle", span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(
                        modifier = Modifier.animateItem(placementSpec = tween(TRANSITION_MS)),
                        onClick = { showAll = !showAll },
                    ) {
                        Crossfade(
                            targetState =
                                when {
                                    editing -> R.string.library_share_extra
                                    showAll -> R.string.library_share_less
                                    else -> R.string.library_share_all
                                },
                            modifier =
                                Modifier.weight(1f, fill = false)
                                    .animateContentSize(tween(TRANSITION_MS)),
                            animationSpec = tween(TRANSITION_MS),
                        ) { title ->
                            ButtonLabel(stringResource(title))
                        }
                        Icon(
                            if (showAll) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            null,
                        )
                    }
                }
                if (showAll) tiles(apps.extra, true)
            }
        }
    }
}

@Composable
private fun ShareHeader(meme: Meme, editing: Boolean, onEdit: () -> Unit) {
    val context = LocalContext.current
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = AppSpacing.section, vertical = AppSpacing.element),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.subsection),
    ) {
        val uri =
            remember(meme.storedFileName) {
                Uri.fromFile(File(context.filesDir, "memes/${meme.storedFileName}"))
            }
        MediaThumbnail(uri, meme.mimeType, Modifier.size(56.dp).clip(MaterialTheme.shapes.medium))
        Column(Modifier.weight(1f)) {
            Crossfade(
                targetState = editing,
                animationSpec = tween(TRANSITION_MS),
                modifier = Modifier.animateContentSize(tween(TRANSITION_MS)),
            ) { edit ->
                Text(
                    stringResource(
                        if (edit) R.string.library_share_edit else R.string.library_share
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Text(
                meme.fileName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onEdit) {
            Crossfade(editing, animationSpec = tween(TRANSITION_MS)) { edit ->
                Icon(
                    if (edit) Icons.Default.Check else Icons.Default.Edit,
                    stringResource(
                        if (edit) R.string.library_share_done else R.string.library_share_edit
                    ),
                )
            }
        }
    }
}

@Composable
private fun ShareApp(
    app: ShareTarget,
    icons: LruCache<ComponentName, ImageBitmap>,
    iconSize: Int,
    modifier: Modifier,
    editing: Boolean,
    add: Boolean,
    saving: Boolean,
    onMove: () -> Unit,
    onClick: () -> Unit,
) {
    val manager = LocalContext.current.packageManager
    val cached = remember(icons, app.component) { icons.get(app.component) }
    val icon by
        produceState(cached, icons, app.component) {
            if (cached == null) {
                value =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                app.info
                                    .loadIcon(manager)
                                    .toBitmap(iconSize, iconSize)
                                    .asImageBitmap()
                            }
                            .getOrNull()
                            ?.also { icons.put(app.component, it) }
                    }
            }
        }
    Box(modifier = modifier) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(onClick = onClick)
                    .padding(AppSpacing.caption),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.element),
        ) {
            val bitmap = icon
            if (bitmap != null) Image(bitmap, null, Modifier.size(48.dp))
            else Icon(Icons.Default.Android, null, Modifier.size(48.dp))
            Text(
                app.label,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AnimatedVisibility(
            visible = editing,
            modifier = Modifier.align(Alignment.TopEnd),
            enter =
                fadeIn(tween(TRANSITION_MS)) + scaleIn(tween(TRANSITION_MS), initialScale = 0.75f),
            exit =
                fadeOut(tween(TRANSITION_MS)) + scaleOut(tween(TRANSITION_MS), targetScale = 0.75f),
        ) {
            IconButton(
                modifier = Modifier.size(28.dp),
                enabled = editing && !saving,
                onClick = onMove,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color =
                        if (add) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.errorContainer,
                ) {
                    Icon(
                        if (add) Icons.Default.Add else Icons.Default.Remove,
                        stringResource(
                            if (add) R.string.library_share_add else R.string.library_share_remove,
                            app.label,
                        ),
                        Modifier.padding(AppSpacing.caption).size(20.dp),
                    )
                }
            }
        }
    }
}
