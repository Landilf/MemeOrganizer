package ru.landilf.memeorganizer.presentation.library

import java.text.Collator
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType

internal const val FILE_MIME = "application/octet-stream"

// Telegram's image share flow can flatten animated GIFs to JPEG.
internal fun defaultFileTypes(name: String): Set<MemeMediaType> =
    if (name == "org.telegram.messenger" || name == "org.telegram.messenger.web")
        setOf(MemeMediaType.Gif)
    else emptySet()

internal fun <T> shareRoutes(
    mime: String,
    standard: List<T>,
    files: List<T>,
    type: MemeMediaType,
    choices: Map<String, Set<MemeMediaType>>,
    packageOf: (T) -> String,
): List<Pair<T, String>> {
    val mediaPackages = standard.map(packageOf).toSet()
    val preferred =
        files.filter {
            val name = packageOf(it)
            name !in mediaPackages || type in (choices[name] ?: defaultFileTypes(name))
        }
    val replaced = preferred.map(packageOf).toSet()
    return standard.filterNot { packageOf(it) in replaced }.map { it to mime } +
        preferred.map { it to FILE_MIME }
}

internal fun isShareActionVisible(
    packageName: String,
    className: String,
    visibility: Map<String, Boolean>,
): Boolean = visibility["$packageName/$className"] ?: visibility[packageName] ?: true

internal fun <T> shareOrder(
    counts: Map<String, Long>,
    packageOf: (T) -> String,
    label: (T) -> String,
): Comparator<T> =
    compareByDescending<T> { counts[packageOf(it)] ?: 0L }
        .thenBy(Collator.getInstance(), label)
        .thenBy(packageOf)
