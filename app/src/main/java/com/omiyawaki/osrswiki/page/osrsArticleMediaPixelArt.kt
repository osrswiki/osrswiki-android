package com.omiyawaki.osrswiki.page

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

object osrsArticleMediaPixelArt {
    fun checkerboard(size: Int = 2): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val colors = intArrayOf(Color.RED, Color.BLUE, Color.GREEN, Color.WHITE)
        var index = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                bitmap.setPixel(x, y, colors[index % colors.size])
                index += 1
            }
        }
        return bitmap
    }

    fun renderScaled(
        source: Bitmap,
        destWidth: Int,
        destHeight: Int,
        filterBitmap: Boolean
    ): Bitmap {
        if (!filterBitmap) {
            val out = Bitmap.createBitmap(destWidth, destHeight, Bitmap.Config.ARGB_8888)
            for (y in 0 until destHeight) {
                val sourceY = (y * source.height) / destHeight
                for (x in 0 until destWidth) {
                    val sourceX = (x * source.width) / destWidth
                    out.setPixel(x, y, source.getPixel(sourceX, sourceY))
                }
            }
            return out
        }
        val out = Bitmap.createBitmap(destWidth, destHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            isFilterBitmap = true
            isAntiAlias = false
            isDither = false
        }
        canvas.drawBitmap(source, null, Rect(0, 0, destWidth, destHeight), paint)
        return out
    }

    fun adjacentPixelsInsideTexel(
        rendered: Bitmap,
        sourceWidth: Int,
        sourceHeight: Int,
        texelX: Int,
        texelY: Int
    ): Pair<Int, Int> {
        val scaleX = rendered.width.toFloat() / sourceWidth.toFloat()
        val scaleY = rendered.height.toFloat() / sourceHeight.toFloat()
        require(scaleX >= 3f && scaleY >= 3f) {
            "need at least 3 destination pixels per source texel"
        }
        val x1 = (texelX * scaleX + 1f).toInt()
        val x2 = ((texelX + 1) * scaleX - 2f).toInt()
        val y = (texelY * scaleY + scaleY / 2f).toInt()
        return rendered.getPixel(x1, y) to rendered.getPixel(x2, y)
    }

    fun adjacentPixelsInsideDisplayedTexel(
        snapshot: Bitmap,
        displayRect: RectF,
        sourceWidth: Int,
        sourceHeight: Int,
        texelX: Int,
        texelY: Int
    ): Pair<Int, Int> {
        val scaleX = displayRect.width() / sourceWidth.toFloat()
        val scaleY = displayRect.height() / sourceHeight.toFloat()
        require(scaleX >= 3f && scaleY >= 3f) {
            "need at least 3 destination pixels per source texel, got $scaleX x $scaleY"
        }
        val x1 = (displayRect.left + texelX * scaleX + 1f).toInt().coerceIn(0, snapshot.width - 1)
        val x2 = (displayRect.left + (texelX + 1) * scaleX - 2f).toInt().coerceIn(0, snapshot.width - 1)
        val y = (displayRect.top + texelY * scaleY + scaleY / 2f).toInt().coerceIn(0, snapshot.height - 1)
        return snapshot.getPixel(x1, y) to snapshot.getPixel(x2, y)
    }
}
