package ru.landilf.memeorganizer.presentation.library

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType

class SharePolicyTest {
    private val telegram = "org.telegram.messenger"
    private val web = "org.telegram.messenger.web"

    @Test
    fun gifUsesFileHandlerOnlyForKnownTelegramPackages() {
        val apps = listOf(telegram, web, "other", "$telegram.clone")
        val routes = shareRoutes("image/gif", apps, apps, MemeMediaType.Gif, emptyMap()) { it }
        assertEquals(4, routes.size)
        assertEquals(
            mapOf(
                telegram to FILE_MIME,
                web to FILE_MIME,
                "other" to "image/gif",
                "$telegram.clone" to "image/gif",
            ),
            routes.toMap(),
        )
    }

    @Test
    fun fallsBackToImageIfFileHandlerIsUnavailable() {
        assertEquals(
            listOf(telegram to "image/gif"),
            shareRoutes("image/gif", listOf(telegram), emptyList(), MemeMediaType.Gif, emptyMap()) {
                it
            },
        )
    }

    @Test
    fun selectsTheActivityThatAcceptsFiles() {
        val routes =
            shareRoutes(
                "IMAGE/GIF",
                listOf("photo"),
                listOf("document"),
                MemeMediaType.Gif,
                emptyMap(),
            ) {
                telegram
            }
        assertEquals(listOf("document" to FILE_MIME), routes)
    }

    @Test
    fun leavesOtherMediaAlone() {
        for (mime in listOf("image/jpeg", "video/mp4")) {
            assertEquals(
                listOf(telegram to mime),
                shareRoutes(
                    mime,
                    listOf(telegram),
                    listOf(telegram),
                    if (mime.startsWith("video")) MemeMediaType.Video else MemeMediaType.Image,
                    emptyMap(),
                ) {
                    it
                },
            )
        }
    }

    @Test
    fun fileOnlyReceiverRemainsReachable() {
        assertEquals(
            listOf("only" to FILE_MIME),
            shareRoutes(
                "image/jpeg",
                emptyList(),
                listOf("only"),
                MemeMediaType.Image,
                emptyMap(),
            ) {
                it
            },
        )
    }

    @Test
    fun explicitEmptySelectionDisablesTelegramGifDefault() {
        val apps = listOf(telegram)
        assertEquals(
            listOf(telegram to "image/gif"),
            shareRoutes("image/gif", apps, apps, MemeMediaType.Gif, mapOf(telegram to emptySet())) {
                it
            },
        )
    }

    @Test
    fun overridesAreScopedToPackageAndMediaType() {
        val choices = mapOf("a" to setOf(MemeMediaType.Video))
        val apps = listOf("a", "b")
        val videos = shareRoutes("video/mp4", apps, apps, MemeMediaType.Video, choices) { it }
        assertEquals(mapOf("a" to FILE_MIME, "b" to "video/mp4"), videos.toMap())
        val images = shareRoutes("image/png", apps, apps, MemeMediaType.Image, choices) { it }
        assertEquals(apps.map { it to "image/png" }, images)
    }

    @Test
    fun frequencyWinsWithAlphabeticalTiesAndUnusedAppsLast() {
        val apps = listOf("Z", "A", "C", "D", "B")
        val counts = mapOf("C" to 5L, "D" to 12L, "B" to 5L, "missing" to 100L)
        val sorted = apps.sortedWith(shareOrder(counts, { it }, { it }))
        assertEquals(listOf("D", "B", "C", "A", "Z"), sorted)
    }

    @Test
    fun allActionsAreVisibleWithoutManualChoices() {
        assertEquals(true, isShareActionVisible("com.vkontakte.android", "Stories", emptyMap()))
        assertEquals(true, isShareActionVisible("other", "Share", emptyMap()))
    }

    @Test
    fun restoredActionRemainsVisible() {
        val choices = mapOf("app/a" to true)
        assertEquals(true, isShareActionVisible("app", "a", choices))
    }

    @Test
    fun hidingOneActionDoesNotHideAnotherFromSameApp() {
        val choices = mapOf("app/a" to false)
        assertEquals(false, isShareActionVisible("app", "a", choices))
        assertEquals(true, isShareActionVisible("app", "b", choices))
    }

    @Test
    fun explicitChoiceOverridesOldPackageHide() {
        val choices = mapOf("app" to false, "app/b" to true)
        assertEquals(false, isShareActionVisible("app", "a", choices))
        assertEquals(true, isShareActionVisible("app", "b", choices))
    }
}
