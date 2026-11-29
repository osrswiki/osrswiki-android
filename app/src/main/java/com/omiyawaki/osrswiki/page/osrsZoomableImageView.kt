package com.omiyawaki.osrswiki.page

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewParent
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.OverScroller
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class osrsZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {
    interface Listener {
        fun onDismissDrag(progress: Float)
        fun onDismissReleased(shouldDismiss: Boolean)
    }

    var listener: Listener? = null

    private val imageMatrixValues = Matrix()
    private val displayRect = RectF()
    private val scaleDetector = ScaleGestureDetector(context, ScaleListener())
    private val gestureDetector = GestureDetector(context, GestureListener())
    private val scroller = OverScroller(context)
    private val interpolator = AccelerateDecelerateInterpolator()

    private var minScale = 1f
    private var maxScale = 4f
    private var currentScale = 1f
    private var isDismissing = false
    private var dismissTranslationY = 0f
    private var restDragY = 0f
    private var usesNearestNeighbor = false
    private var hasFittedMatrix = false
    private var downX = 0f
    private var downY = 0f
    private val pixelArtPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    init {
        scaleType = ScaleType.MATRIX
        isClickable = true
        setBackgroundColor(Color.BLACK)
        alpha = 0f
    }

    fun resetZoom() {
        currentScale = minScale
        dismissTranslationY = 0f
        translationY = 0f
        applyFitMatrix()
    }

    fun zoomInFromRest() {
        if (width == 0 || height == 0) {
            return
        }
        zoomTo(min(2.5f, maxScale), width / 2f, height / 2f)
    }

    fun isAtRestingScale(): Boolean = currentScale <= minScale + 0.01f

    fun isFittedForDisplay(): Boolean = hasFittedMatrix && drawable != null

    override fun setImageDrawable(drawable: android.graphics.drawable.Drawable?) {
        hasFittedMatrix = false
        alpha = 0f
        super.setImageDrawable(drawable)
        scaleType = ScaleType.MATRIX
        applyFitMatrix()
        updateSampling()
        post {
            applyFitMatrix()
            updateSampling()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (!hasFittedMatrix) {
            canvas.drawColor(Color.BLACK)
            return
        }
        val drawable = drawable
        if (drawable == null || !usesNearestNeighbor) {
            super.onDraw(canvas)
            return
        }
        canvas.save()
        canvas.concat(imageMatrix)
        val bitmap = (drawable as? BitmapDrawable)?.bitmap
        if (bitmap != null && !bitmap.isRecycled) {
            canvas.drawBitmap(bitmap, 0f, 0f, pixelArtPaint)
        } else {
            drawable.isFilterBitmap = false
            applyFilterRecursively(drawable, false)
            drawable.draw(canvas)
        }
        canvas.restore()
    }

    fun snapshotDisplay(): Bitmap? {
        if (width <= 0 || height <= 0 || !hasFittedMatrix) {
            return null
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        return bitmap
    }

    private fun applyFilterRecursively(drawable: android.graphics.drawable.Drawable, filter: Boolean) {
        drawable.isFilterBitmap = filter
        if (drawable is android.graphics.drawable.LayerDrawable) {
            for (index in 0 until drawable.numberOfLayers) {
                drawable.getDrawable(index)?.let { applyFilterRecursively(it, filter) }
            }
        }
    }

    fun currentDisplayRect(): RectF = mappedRect()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyFitMatrix()
    }

    override fun canScrollHorizontally(direction: Int): Boolean {
        if (!hasFittedMatrix || isAtRestingScale()) {
            return false
        }
        val rect = mappedRect()
        return if (direction > 0) {
            rect.right > width + 1f
        } else {
            rect.left < -1f
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                updateParentIntercept(dx = 0f, dy = 0f, isMove = false)
            }
            MotionEvent.ACTION_MOVE -> {
                updateParentIntercept(event.x - downX, event.y - downY, isMove = true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent.requestDisallowInterceptTouchEvent(false)
                if (isDismissing) {
                    val shouldDismiss = dismissTranslationY > height * 0.18f
                    listener?.onDismissReleased(shouldDismiss)
                    if (!shouldDismiss) {
                        dismissTranslationY = 0f
                        animate().translationY(0f).setDuration(180).start()
                        listener?.onDismissDrag(0f)
                    }
                    isDismissing = false
                    restDragY = 0f
                }
            }
        }
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        return true
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            imageMatrixValues.postTranslate(
                scroller.currX - displayRect.left,
                scroller.currY - displayRect.top
            )
            constrainAndApply()
            postInvalidateOnAnimation()
        }
    }

    private fun updateParentIntercept(dx: Float, dy: Float, isMove: Boolean) {
        val parentView: ViewParent = parent ?: return
        if (scaleDetector.isInProgress) {
            parentView.requestDisallowInterceptTouchEvent(true)
            return
        }
        if (isAtRestingScale()) {
            val verticalDismiss = isMove && abs(dy) > abs(dx)
            parentView.requestDisallowInterceptTouchEvent(verticalDismiss)
            return
        }
        val direction = if (dx < 0) 1 else -1
        parentView.requestDisallowInterceptTouchEvent(canScrollHorizontally(direction))
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            if (isDismissing) {
                return false
            }
            val factor = detector.scaleFactor
            val next = (currentScale * factor).coerceIn(minScale, maxScale)
            val applied = next / currentScale
            currentScale = next
            imageMatrixValues.postScale(applied, applied, detector.focusX, detector.focusY)
            constrainAndApply()
            return true
        }
    }

    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            restDragY = 0f
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val target = if (currentScale > minScale + 0.05f) minScale else min(2.5f, maxScale)
            zoomTo(target, e.x, e.y)
            return true
        }

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float
        ): Boolean {
            if (scaleDetector.isInProgress) {
                return false
            }
            if (isAtRestingScale()) {
                if (abs(distanceY) > abs(distanceX)) {
                    isDismissing = true
                    restDragY -= distanceY
                    dismissTranslationY = max(0f, restDragY)
                    translationY = dismissTranslationY
                    listener?.onDismissDrag((dismissTranslationY / height).coerceIn(0f, 1f))
                    return true
                }
                return false
            }
            imageMatrixValues.postTranslate(-distanceX, -distanceY)
            constrainAndApply()
            return true
        }

        override fun onFling(
            e1: MotionEvent?,
            e2: MotionEvent,
            velocityX: Float,
            velocityY: Float
        ): Boolean {
            if (isAtRestingScale()) {
                return false
            }
            val rect = mappedRect()
            scroller.fling(
                rect.left.toInt(),
                rect.top.toInt(),
                velocityX.toInt(),
                velocityY.toInt(),
                (width - rect.width()).toInt(),
                0,
                (height - rect.height()).toInt(),
                0
            )
            postInvalidateOnAnimation()
            return true
        }
    }

    private fun zoomTo(target: Float, focusX: Float, focusY: Float) {
        val start = currentScale
        val animator = android.animation.ValueAnimator.ofFloat(0f, 1f)
        animator.duration = 220
        animator.interpolator = interpolator
        animator.addUpdateListener { animation ->
            val fraction = animation.animatedValue as Float
            val next = start + (target - start) * fraction
            val applied = next / currentScale
            currentScale = next
            imageMatrixValues.postScale(applied, applied, focusX, focusY)
            constrainAndApply()
        }
        animator.start()
    }

    private fun applyFitMatrix() {
        val drawable = drawable ?: return
        if (width == 0 || height == 0) {
            hasFittedMatrix = false
            alpha = 0f
            return
        }
        scaleType = ScaleType.MATRIX
        val dw = drawable.intrinsicWidth.toFloat().takeIf { it > 0 } ?: return
        val dh = drawable.intrinsicHeight.toFloat().takeIf { it > 0 } ?: return
        val fitted = osrsArticleMediaLayout.fittedRect(
            imageWidth = dw,
            imageHeight = dh,
            viewportWidth = width.toFloat(),
            viewportHeight = height.toFloat(),
            density = resources.displayMetrics.density
        )
        if (fitted.width() <= 0f || fitted.height() <= 0f) {
            return
        }
        val scale = fitted.width() / dw
        minScale = 1f
        currentScale = 1f
        imageMatrixValues.reset()
        imageMatrixValues.postScale(scale, scale)
        imageMatrixValues.postTranslate(fitted.left, fitted.top)
        imageMatrix = imageMatrixValues
        hasFittedMatrix = true
        alpha = 1f
        updateSampling()
    }

    private fun constrainAndApply() {
        val rect = mappedRect()
        var dx = 0f
        var dy = 0f
        if (isAtRestingScale()) {
            val available = osrsArticleMediaLayout.availableViewport(
                width.toFloat(),
                height.toFloat(),
                resources.displayMetrics.density
            )
            if (rect.width() <= available.width()) {
                dx = available.centerX() - rect.centerX()
            } else {
                if (rect.left > available.left) dx = available.left - rect.left
                if (rect.right < available.right) dx = available.right - rect.right
            }
            if (rect.height() <= available.height()) {
                dy = available.centerY() - rect.centerY()
            } else {
                if (rect.top > available.top) dy = available.top - rect.top
                if (rect.bottom < available.bottom) dy = available.bottom - rect.bottom
            }
        } else {
            if (rect.width() <= width) {
                dx = (width - rect.width()) / 2f - rect.left
            } else {
                if (rect.left > 0) dx = -rect.left
                if (rect.right < width) dx = width - rect.right
            }
            if (rect.height() <= height) {
                dy = (height - rect.height()) / 2f - rect.top
            } else {
                if (rect.top > 0) dy = -rect.top
                if (rect.bottom < height) dy = height - rect.bottom
            }
        }
        imageMatrixValues.postTranslate(dx, dy)
        imageMatrix = imageMatrixValues
        updateSampling()
    }

    private fun updateSampling() {
        val drawable = drawable ?: return
        if (!hasFittedMatrix) {
            return
        }
        val rect = mappedRect()
        val upscaling = osrsArticleMediaLayout.isUpscaling(
            drawable.intrinsicWidth.toFloat(),
            drawable.intrinsicHeight.toFloat(),
            rect.width(),
            rect.height()
        )
        if (upscaling == usesNearestNeighbor && layerType == if (upscaling) LAYER_TYPE_SOFTWARE else LAYER_TYPE_HARDWARE) {
            drawable.isFilterBitmap = !upscaling
            applyFilterRecursively(drawable, !upscaling)
            return
        }
        usesNearestNeighbor = upscaling
        drawable.isFilterBitmap = !upscaling
        applyFilterRecursively(drawable, !upscaling)
        if (drawable is android.graphics.drawable.BitmapDrawable) {
            drawable.setFilterBitmap(!upscaling)
            drawable.paint.isFilterBitmap = !upscaling
        }
        setLayerType(
            if (upscaling) LAYER_TYPE_SOFTWARE else LAYER_TYPE_HARDWARE,
            if (upscaling) pixelArtPaint else null
        )
        invalidate()
    }

    private fun mappedRect(): RectF {
        val drawable = drawable ?: return displayRect.apply { setEmpty() }
        displayRect.set(0f, 0f, drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())
        imageMatrixValues.mapRect(displayRect)
        return displayRect
    }
}
