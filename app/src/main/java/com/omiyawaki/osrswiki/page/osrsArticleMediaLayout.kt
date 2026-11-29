package com.omiyawaki.osrswiki.page

import android.graphics.RectF
import kotlin.math.min

object osrsArticleMediaLayout {
    const val HORIZONTAL_MARGIN_DP = 20f
    const val TOP_CHROME_DP = 56f
    const val BOTTOM_CHROME_DP = 72f
    const val PIXEL_ART_MAX_SIDE_PX = 128

    fun availableViewport(
        width: Float,
        height: Float,
        density: Float,
        safeLeft: Float = 0f,
        safeTop: Float = 0f,
        safeRight: Float = 0f,
        safeBottom: Float = 0f
    ): RectF {
        val hMargin = HORIZONTAL_MARGIN_DP * density
        val top = TOP_CHROME_DP * density
        val bottom = BOTTOM_CHROME_DP * density
        return RectF(
            safeLeft + hMargin,
            safeTop + top,
            width - safeRight - hMargin,
            height - safeBottom - bottom
        )
    }

    fun fittedRect(
        imageWidth: Float,
        imageHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        density: Float,
        safeLeft: Float = 0f,
        safeTop: Float = 0f,
        safeRight: Float = 0f,
        safeBottom: Float = 0f
    ): RectF {
        val available = availableViewport(
            viewportWidth,
            viewportHeight,
            density,
            safeLeft,
            safeTop,
            safeRight,
            safeBottom
        )
        if (imageWidth <= 0f || imageHeight <= 0f || available.width() <= 0f || available.height() <= 0f) {
            return RectF()
        }
        val scale = min(available.width() / imageWidth, available.height() / imageHeight)
        val width = imageWidth * scale
        val height = imageHeight * scale
        return RectF(
            available.centerX() - width / 2f,
            available.centerY() - height / 2f,
            available.centerX() + width / 2f,
            available.centerY() + height / 2f
        )
    }

    fun isUpscaling(
        sourceWidth: Float,
        sourceHeight: Float,
        destWidth: Float,
        destHeight: Float
    ): Boolean {
        if (sourceWidth <= 0f || sourceHeight <= 0f) {
            return false
        }
        return destWidth > sourceWidth + 0.5f || destHeight > sourceHeight + 0.5f
    }

    fun usesNearestNeighborUpscaling(
        sourceWidth: Int,
        sourceHeight: Int,
        destWidth: Float,
        destHeight: Float
    ): Boolean = isUpscaling(
        sourceWidth.toFloat(),
        sourceHeight.toFloat(),
        destWidth,
        destHeight
    )
}
