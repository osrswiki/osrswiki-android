package com.omiyawaki.osrswiki.page

import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.omiyawaki.osrswiki.history.db.HistoryEntry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class osrsArticleMediaViewerInstrumentedTest {
    @Test
    fun tappingInfoboxImageOpensNativeViewer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<PageActivity>(
            PageActivity.newIntent(
                context = context,
                pageTitle = "Abyssal whip",
                pageId = null,
                source = HistoryEntry.SOURCE_SEARCH
            )
        ).use { scenario ->
            var activity: PageActivity? = null
            scenario.onActivity { activity = it }
            val deadline = SystemClock.elapsedRealtime() + 45_000
            var ready = false
            while (!ready && SystemClock.elapsedRealtime() < deadline) {
                ready = evaluate(
                    activity!!,
                    "String(!!window.osrsCollectArticleMedia && window.osrsCollectArticleMedia().length > 0)"
                ) == "true"
                if (!ready) SystemClock.sleep(250)
            }
            assertTrue("Abyssal whip did not finish rendering with media viewer script", ready)

            val countRaw = evaluate(activity!!, "String(window.osrsCollectArticleMedia().length)")
            val count = countRaw.toIntOrNull() ?: -1
            assertTrue("expected a small content gallery, got $countRaw", count in 1..40)

            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            val screenshotDir = File(context.cacheDir, "media-viewer-screenshots").apply { mkdirs() }
            device.takeScreenshot(File(screenshotDir, "a-article-with-image.png"))

            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("settings put secure immersive_mode_confirmations confirmed")
                .close()
            val tap = tapInfoboxImage(activity!!, device)
            assertTrue("expected a real infobox tap, got $tap", tap.startsWith("tapped"))

            val viewerDeadline = SystemClock.elapsedRealtime() + 8_000
            var visible = false
            while (!visible && SystemClock.elapsedRealtime() < viewerDeadline) {
                var found = false
                scenario.onActivity { current ->
                    found = current.supportFragmentManager.findFragmentByTag(osrsArticleMediaViewerFragment.TAG) != null ||
                        current.supportFragmentManager.fragments.any { fragment ->
                            fragment is osrsArticleMediaViewerFragment ||
                                fragment.childFragmentManager.findFragmentByTag(osrsArticleMediaViewerFragment.TAG) != null
                        }
                }
                visible = found
                if (!visible) SystemClock.sleep(150)
            }
            assertTrue("native media viewer fragment did not appear after infobox tap ($tap)", visible)

            val fitDeadline = SystemClock.elapsedRealtime() + 6_000
            var fitted = false
            var fitDump = "unset"
            while (!fitted && SystemClock.elapsedRealtime() < fitDeadline) {
                scenario.onActivity { current ->
                    val fragment = mediaViewerFragment(current)
                    val image = fragment?.currentImageView()
                    if (image == null || image.width == 0 || image.drawable == null) {
                        fitDump = "missing image view fragment=${fragment != null}"
                        return@onActivity
                    }
                    val rect = image.currentDisplayRect()
                    fitDump =
                        "rect=$rect view=${image.width}x${image.height} drawable=${image.drawable.intrinsicWidth}x${image.drawable.intrinsicHeight}"
                    fitted = rect.width() > 8f &&
                        rect.height() > 8f &&
                        rect.left >= 8f &&
                        rect.top >= 8f &&
                        rect.right <= image.width - 8f &&
                        rect.bottom <= image.height - 8f
                }
                if (!fitted) SystemClock.sleep(150)
            }
            assertTrue("fitted image must sit inside the viewer with letterboxing ($fitDump)", fitted)

            var pixelDump = "unset"
            var crisp = false
            scenario.onActivity { current ->
                val image = viewerImage(current) ?: return@onActivity
                val drawable = image.drawable ?: return@onActivity
                val srcW = drawable.intrinsicWidth
                val srcH = drawable.intrinsicHeight
                val rect = image.currentDisplayRect()
                pixelDump = "intrinsic=${srcW}x${srcH} view=${image.width}x${image.height} rect=$rect"
                assertTrue(
                    "whip sprite must stay at native size, not a Glide-upscaled bitmap ($pixelDump)",
                    srcW in 8..127 && srcH in 8..127
                )
                val snapshot = image.snapshotDisplay() ?: return@onActivity
                val (left, right) = osrsArticleMediaPixelArt.adjacentPixelsInsideDisplayedTexel(
                    snapshot = snapshot,
                    displayRect = rect,
                    sourceWidth = srcW,
                    sourceHeight = srcH,
                    texelX = srcW / 2,
                    texelY = srcH / 2
                )
                pixelDump += " samples=${Integer.toHexString(left)},${Integer.toHexString(right)}"
                crisp = left == right
            }
            assertTrue("nearest-neighbor upscale must keep adjacent pixels inside a source texel identical ($pixelDump)", crisp)

            dismissFullscreenHint(device)
            device.takeScreenshot(File(screenshotDir, "b-viewer-letterboxed.png"))
            device.takeScreenshot(File(screenshotDir, "e-small-sprite-crisp.png"))
            val display = device.displayWidth to device.displayHeight
            scenario.onActivity { current ->
                viewerImage(current)?.zoomInFromRest()
            }
            SystemClock.sleep(450)
            dismissFullscreenHint(device)
            device.takeScreenshot(File(screenshotDir, "c-viewer-zoomed.png"))
            var zoomedDump = "unset"
            var zoomedCrisp = false
            scenario.onActivity { current ->
                val image = viewerImage(current) ?: return@onActivity
                val drawable = image.drawable ?: return@onActivity
                val rect = image.currentDisplayRect()
                val srcW = drawable.intrinsicWidth
                val srcH = drawable.intrinsicHeight
                zoomedDump = "intrinsic=${srcW}x${srcH} rect=$rect"
                if (rect.width() > srcW + 0.5f || rect.height() > srcH + 0.5f) {
                    val snapshot = image.snapshotDisplay() ?: return@onActivity
                    val (left, right) = osrsArticleMediaPixelArt.adjacentPixelsInsideDisplayedTexel(
                        snapshot = snapshot,
                        displayRect = rect,
                        sourceWidth = srcW,
                        sourceHeight = srcH,
                        texelX = srcW / 2,
                        texelY = srcH / 2
                    )
                    zoomedDump += " samples=${Integer.toHexString(left)},${Integer.toHexString(right)}"
                    zoomedCrisp = left == right
                } else {
                    zoomedCrisp = true
                    zoomedDump += " not-upscaled"
                }
            }
            assertTrue("zoomed upscale must stay nearest-neighbor ($zoomedDump)", zoomedCrisp)
            scenario.onActivity { current ->
                viewerImage(current)?.resetZoom()
            }
            SystemClock.sleep(450)
            dismissFullscreenHint(device)
            scenario.onActivity { current ->
                mediaViewerFragment(current)?.startFrameProbe()
            }
            device.swipe(
                (display.first * 0.82).toInt(),
                display.second / 2,
                (display.first * 0.18).toInt(),
                display.second / 2,
                18
            )

            val pageTwoDeadline = SystemClock.elapsedRealtime() + 12_000
            var pageTwoDump = "unset"
            var pageTwoVisible = false
            while (!pageTwoVisible && SystemClock.elapsedRealtime() < pageTwoDeadline) {
                var position = ""
                scenario.onActivity { current ->
                    position = viewerPosition(current)
                    val drawable = viewerImage(current)?.drawable
                    pageTwoDump =
                        "position=$position drawable=${drawable?.intrinsicWidth}x${drawable?.intrinsicHeight}"
                    pageTwoVisible = position.startsWith("2 /") &&
                        drawable != null &&
                        (drawable.intrinsicWidth > 8) &&
                        (drawable.intrinsicHeight > 8)
                }
                if (!pageTwoVisible && position.startsWith("3 /")) {
                    device.swipe(
                        (display.first * 0.28).toInt(),
                        display.second / 2,
                        (display.first * 0.72).toInt(),
                        display.second / 2,
                        35
                    )
                } else if (!pageTwoVisible && position.startsWith("1 /")) {
                    device.swipe(
                        (display.first * 0.72).toInt(),
                        display.second / 2,
                        (display.first * 0.28).toInt(),
                        display.second / 2,
                        35
                    )
                }
                if (!pageTwoVisible) SystemClock.sleep(200)
            }
            assertTrue("page 2 must show a non-null drawable within 12s ($pageTwoDump)", pageTwoVisible)

            val originalDeadline = SystemClock.elapsedRealtime() + 15_000
            var originalDump = "unset"
            var originalReady = false
            while (!originalReady && SystemClock.elapsedRealtime() < originalDeadline) {
                scenario.onActivity { current ->
                    val image = viewerImage(current)
                    val loading = mediaViewerFragment(current)?.currentLoadingView()
                    val drawable = image?.drawable
                    originalDump =
                        "loading=${loading?.visibility} drawable=${drawable?.intrinsicWidth}x${drawable?.intrinsicHeight} rect=${image?.currentDisplayRect() ?: RectF()}"
                    originalReady = loading?.visibility != View.VISIBLE &&
                        drawable != null &&
                        drawable.intrinsicWidth >= 80
                }
                if (!originalReady) SystemClock.sleep(150)
            }
            assertTrue("page 2 original (or large thumb) must replace the blank/loading state ($originalDump)", originalReady)
            var hitchDump = "unset"
            scenario.onActivity { current ->
                val probe = mediaViewerFragment(current)?.stopFrameProbe()
                hitchDump =
                    "frames=${probe?.frameCount} janky=${probe?.jankyFrameCount} maxNs=${probe?.maxFrameNs}"
            }
            File(screenshotDir, "paging-hitch-metrics.txt").writeText(hitchDump + "\n")
            device.takeScreenshot(File(screenshotDir, "d-viewer-next-image.png"))
        }
    }

    @Test
    fun nearestNeighborIdentityForImageAtLeast128pxAtFittedScaleAnd2xZoom() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val source = osrsArticleMediaPixelArt.checkerboard(200)
        var view: osrsZoomableImageView? = null
        instrumentation.runOnMainSync {
            val created = osrsZoomableImageView(context)
            created.measure(
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY)
            )
            created.layout(0, 0, 2000, 2000)
            created.setImageDrawable(BitmapDrawable(context.resources, source))
            view = created
        }
        instrumentation.waitForIdleSync()
        SystemClock.sleep(50)
        var fittedLeft = 0
        var fittedRight = 1
        instrumentation.runOnMainSync {
            val image = view ?: return@runOnMainSync
            val fittedSnapshot = image.snapshotDisplay() ?: return@runOnMainSync
            val rect = image.currentDisplayRect()
            val scaleX = rect.width() / 200f
            val scaleY = rect.height() / 200f
            val texelX = ((image.width / 2f - rect.left) / scaleX).toInt().coerceIn(2, 197)
            val texelY = ((image.height / 2f - rect.top) / scaleY).toInt().coerceIn(2, 197)
            val samples = osrsArticleMediaPixelArt.adjacentPixelsInsideDisplayedTexel(
                snapshot = fittedSnapshot,
                displayRect = rect,
                sourceWidth = 200,
                sourceHeight = 200,
                texelX = texelX,
                texelY = texelY
            )
            fittedLeft = samples.first
            fittedRight = samples.second
        }
        assertTrue(
            "fitted >=128px upscale must keep adjacent destination pixels identical ($fittedLeft vs $fittedRight)",
            fittedLeft == fittedRight && fittedLeft != 0
        )
        instrumentation.runOnMainSync {
            view?.zoomInFromRest()
        }
        SystemClock.sleep(450)
        instrumentation.waitForIdleSync()
        var zoomedLeft = 0
        var zoomedRight = 1
        var zoomedRect = RectF()
        instrumentation.runOnMainSync {
            val image = view ?: return@runOnMainSync
            zoomedRect = image.currentDisplayRect()
            val zoomedSnapshot = image.snapshotDisplay() ?: return@runOnMainSync
            val scaleX = zoomedRect.width() / 200f
            val scaleY = zoomedRect.height() / 200f
            val texelX = ((image.width / 2f - zoomedRect.left) / scaleX).toInt().coerceIn(2, 197)
            val texelY = ((image.height / 2f - zoomedRect.top) / scaleY).toInt().coerceIn(2, 197)
            val samples = osrsArticleMediaPixelArt.adjacentPixelsInsideDisplayedTexel(
                snapshot = zoomedSnapshot,
                displayRect = zoomedRect,
                sourceWidth = 200,
                sourceHeight = 200,
                texelX = texelX,
                texelY = texelY
            )
            zoomedLeft = samples.first
            zoomedRight = samples.second
        }
        assertTrue(
            "2x zoom of a 200px image in a 2000px view must remain an upscale ($zoomedRect)",
            zoomedRect.width() > 200f + 0.5f || zoomedRect.height() > 200f + 0.5f
        )
        assertTrue(
            "zoomed >=128px upscale must keep adjacent destination pixels identical ($zoomedLeft vs $zoomedRight)",
            zoomedLeft == zoomedRight && zoomedLeft != 0
        )
    }

    private fun viewerImage(activity: PageActivity): osrsZoomableImageView? {
        return mediaViewerFragment(activity)?.currentImageView()
    }

    private fun viewerPosition(activity: PageActivity): String {
        return mediaViewerFragment(activity)?.dialog
            ?.findViewById<TextView>(com.omiyawaki.osrswiki.R.id.osrs_media_viewer_position)
            ?.text
            ?.toString()
            .orEmpty()
    }

    private fun dismissFullscreenHint(device: UiDevice) {
        val gotIt = device.findObject(By.text("Got it"))
        if (gotIt != null) {
            gotIt.click()
            SystemClock.sleep(250)
        }
    }

    private fun mediaViewerFragment(activity: PageActivity): osrsArticleMediaViewerFragment? {
        activity.supportFragmentManager.fragments.forEach { fragment ->
            if (fragment is osrsArticleMediaViewerFragment) {
                return fragment
            }
            fragment.childFragmentManager.fragments.forEach { child ->
                if (child is osrsArticleMediaViewerFragment) {
                    return child
                }
            }
        }
        return activity.supportFragmentManager.findFragmentByTag(
            osrsArticleMediaViewerFragment.TAG
        ) as? osrsArticleMediaViewerFragment
    }

    private fun tapInfoboxImage(activity: PageActivity, device: UiDevice): String {
        val payload = evaluate(
            activity,
            """
            (function(){
              var img = document.querySelector('.infobox-image img') ||
                document.querySelector('.infobox a[href*="File:"] img');
              if (!img) return 'missing-image';
              var r = img.getBoundingClientRect();
              if (r.width < 4 || r.height < 4) return 'tiny:' + r.width + 'x' + r.height;
              return [
                r.left + r.width/2,
                r.top + r.height/2,
                r.width,
                r.height,
                window.innerWidth,
                window.innerHeight
              ].join(',');
            })()
            """.trimIndent()
        )
        val parts = payload.split(',')
        if (parts.size != 6) {
            return payload
        }
        val loc = IntArray(2)
        val latch = CountDownLatch(1)
        var webView: View? = null
        var viewWidth = 0
        var viewHeight = 0
        activity.runOnUiThread {
            webView = activity.supportFragmentManager.fragments
                .filterIsInstance<PageFragment>()
                .firstOrNull()
                ?.view
                ?.findViewById(com.omiyawaki.osrswiki.R.id.page_web_view)
            webView?.getLocationOnScreen(loc)
            viewWidth = webView?.width ?: 0
            viewHeight = webView?.height ?: 0
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
        if (webView == null || viewWidth <= 0 || viewHeight <= 0) {
            return "missing-webview"
        }
        val innerWidth = parts[4].toFloat()
        val innerHeight = parts[5].toFloat()
        if (innerWidth <= 0f || innerHeight <= 0f) {
            return "bad-viewport:$payload"
        }
        val viewX = parts[0].toFloat() * viewWidth / innerWidth
        val viewY = parts[1].toFloat() * viewHeight / innerHeight
        val x = loc[0] + viewX.toInt()
        val y = loc[1] + viewY.toInt()
        device.click(x, y)
        return "tapped:$x,$y css=${parts[0]},${parts[1]} view=$viewWidth,$viewHeight"
    }

    private fun evaluate(activity: PageActivity, script: String): String {
        val latch = CountDownLatch(1)
        var result = ""
        activity.runOnUiThread {
            val fragment = activity.supportFragmentManager.fragments
                .filterIsInstance<PageFragment>()
                .firstOrNull()
            val webView = fragment?.view?.findViewById<android.webkit.WebView>(com.omiyawaki.osrswiki.R.id.page_web_view)
            if (webView == null) {
                result = "missing-webview"
                latch.countDown()
                return@runOnUiThread
            }
            webView.evaluateJavascript(script) { value ->
                result = value?.trim('"') ?: "null"
                latch.countDown()
            }
        }
        latch.await(8, TimeUnit.SECONDS)
        return result
    }
}
