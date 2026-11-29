package com.omiyawaki.osrswiki.page

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class osrsArticleMediaUrlResolverTest {
    @Test
    fun thumbPathConvertsToOriginalUpload() {
        val thumb = Uri.parse(
            "https://oldschool.runescape.wiki/images/thumb/8/8a/Abyssal_whip.png/300px-Abyssal_whip.png"
        )
        assertEquals(
            "https://oldschool.runescape.wiki/images/8/8a/Abyssal_whip.png",
            osrsArticleMediaUrlResolver.originalUri(thumb).toString()
        )
    }

    @Test
    fun svgThumbKeepsSvgFilename() {
        val thumb = Uri.parse(
            "https://oldschool.runescape.wiki/images/thumb/1/1e/Coins_detail.svg/120px-Coins_detail.svg.png"
        )
        assertEquals(
            "https://oldschool.runescape.wiki/images/1/1e/Coins_detail.svg",
            osrsArticleMediaUrlResolver.originalUri(thumb).toString()
        )
    }

    @Test
    fun fileAndMediaImageUrisAreMediaFiles() {
        assertTrue(
            osrsArticleMediaUrlResolver.isMediaFileUri(
                Uri.parse("https://oldschool.runescape.wiki/w/File:Abyssal_whip_detail.png")
            )
        )
        assertTrue(
            osrsArticleMediaUrlResolver.isMediaFileUri(
                Uri.parse("https://oldschool.runescape.wiki/w/Media:Abyssal_whip_detail.png")
            )
        )
        assertTrue(
            osrsArticleMediaUrlResolver.isMediaFileUri(
                Uri.parse("https://oldschool.runescape.wiki/images/Abyssal_whip_detail.png")
            )
        )
    }

    @Test
    fun specialAndAudioUrisAreNotMediaFiles() {
        assertFalse(
            osrsArticleMediaUrlResolver.isMediaFileUri(
                Uri.parse("https://oldschool.runescape.wiki/w/Special:Random")
            )
        )
        assertFalse(
            osrsArticleMediaUrlResolver.isMediaFileUri(
                Uri.parse("https://oldschool.runescape.wiki/w/File:Sea_Shanty_2.ogg")
            )
        )
        assertFalse(
            osrsArticleMediaUrlResolver.isMediaFileUri(
                Uri.parse("https://oldschool.runescape.wiki/w/Abyssal_whip")
            )
        )
    }

    @Test
    fun sessionParsesGalleryPayload() {
        val payload = """
            {"index":1,"items":[
              {"thumbnailUrl":"https://oldschool.runescape.wiki/images/thumb/a/ab/One.png/120px-One.png","originalUrl":"https://oldschool.runescape.wiki/images/a/ab/One.png","fileTitle":"File:One.png","caption":"First"},
              {"thumbnailUrl":"https://oldschool.runescape.wiki/images/thumb/c/cd/Two.png/120px-Two.png","originalUrl":"https://oldschool.runescape.wiki/images/c/cd/Two.png","fileTitle":"File:Two.png","caption":"Second"}
            ]}
        """.trimIndent()
        val session = osrsArticleMediaViewerSession.parse(payload)!!
        assertEquals(2, session.items.size)
        assertEquals(1, session.initialIndex)
        assertEquals("Second", session.items[1].caption)
    }

    @Test
    fun fittedRectStaysInsideViewportWithMargins() {
        val fitted = osrsArticleMediaLayout.fittedRect(
            imageWidth = 1287f,
            imageHeight = 1485f,
            viewportWidth = 1080f,
            viewportHeight = 2400f,
            density = 2.75f
        )
        assertTrue(fitted.width() > 0f)
        assertTrue(fitted.left >= osrsArticleMediaLayout.HORIZONTAL_MARGIN_DP * 2.75f - 0.5f)
        assertTrue(fitted.right <= 1080f - osrsArticleMediaLayout.HORIZONTAL_MARGIN_DP * 2.75f + 0.5f)
        assertTrue(fitted.top >= osrsArticleMediaLayout.TOP_CHROME_DP * 2.75f - 0.5f)
        assertTrue(fitted.bottom <= 2400f - osrsArticleMediaLayout.BOTTOM_CHROME_DP * 2.75f + 0.5f)
    }

    @Test
    fun samplingUsesNearestWhenDestinationIsLargerThanNative() {
        assertTrue(
            osrsArticleMediaLayout.usesNearestNeighborUpscaling(26, 29, destWidth = 260f, destHeight = 290f)
        )
        assertTrue(
            osrsArticleMediaLayout.isUpscaling(200f, 240f, destWidth = 400f, destHeight = 480f)
        )
        assertFalse(
            osrsArticleMediaLayout.isUpscaling(1287f, 1485f, destWidth = 350f, destHeight = 404f)
        )
        assertTrue(osrsArticleMediaLayout.PIXEL_ART_MAX_SIDE_PX == 128)
    }

    @Test
    fun nearestNeighborKeepsAdjacentPixelsIdenticalInsideATexel() {
        val source = osrsArticleMediaPixelArt.checkerboard(2)
        val nearest = osrsArticleMediaPixelArt.renderScaled(source, 40, 40, filterBitmap = false)
        val (left, right) = osrsArticleMediaPixelArt.adjacentPixelsInsideTexel(
            nearest,
            sourceWidth = 2,
            sourceHeight = 2,
            texelX = 0,
            texelY = 0
        )
        assertEquals(left, right)
        assertEquals(android.graphics.Color.RED, left)
    }

    @Test
    fun nearestNeighborIdentityForImageAtLeast128pxAtFittedScaleAnd2xZoom() {
        val source = osrsArticleMediaPixelArt.checkerboard(200)
        assertTrue(maxOf(source.width, source.height) >= osrsArticleMediaLayout.PIXEL_ART_MAX_SIDE_PX)
        val fitted = osrsArticleMediaPixelArt.renderScaled(source, 600, 600, filterBitmap = false)
        val (fittedLeft, fittedRight) = osrsArticleMediaPixelArt.adjacentPixelsInsideTexel(
            fitted,
            sourceWidth = 200,
            sourceHeight = 200,
            texelX = 40,
            texelY = 40
        )
        assertEquals(fittedLeft, fittedRight)
        val zoomed = osrsArticleMediaPixelArt.renderScaled(source, 1200, 1200, filterBitmap = false)
        val (zoomedLeft, zoomedRight) = osrsArticleMediaPixelArt.adjacentPixelsInsideTexel(
            zoomed,
            sourceWidth = 200,
            sourceHeight = 200,
            texelX = 40,
            texelY = 40
        )
        assertEquals(zoomedLeft, zoomedRight)
        assertTrue(osrsArticleMediaLayout.isUpscaling(200f, 200f, 600f, 600f))
        assertTrue(osrsArticleMediaLayout.isUpscaling(200f, 200f, 1200f, 1200f))
    }

    @Test
    fun sharedMediaViewerScriptMatchesPlatformCopyAndIsOriginal() {
        val root = repositoryRoot()
        val shared = File(root, "shared/js/osrs_article_media_viewer.js").readText()
        val android = File(root, "platforms/android/app/src/main/assets/web/osrs_article_media_viewer.js").readText()
        assertEquals(shared, android)
        assertTrue(shared.contains("window.osrsCollectArticleMedia"))
        assertTrue(shared.contains("articleLinkWrapsImage"))
        assertFalse(shared.contains("mw.util"))
        val htmlBuilder = File(root, "platforms/android/app/src/main/java/com/omiyawaki/osrswiki/page/PageHtmlBuilder.kt").readText()
        assertTrue(htmlBuilder.contains("web/osrs_article_media_viewer.js"))
    }

    private fun repositoryRoot(): File {
        var dir = File(".").canonicalFile
        repeat(12) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "platforms/android").isDirectory) {
                return dir
            }
            dir = dir.parentFile ?: error("Could not locate repository root")
        }
        error("Could not locate repository root from cwd")
    }
}
