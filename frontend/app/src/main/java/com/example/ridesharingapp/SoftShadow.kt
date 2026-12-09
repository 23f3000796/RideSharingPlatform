package com.example.ridesharingapp

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup

/**
 * A rounded surface with a large, tinted, CSS-like shadow. Elevation cannot do this, and
 * Paint.setShadowLayer needs API 28, so the blur is drawn once into a small bitmap.
 */
private class SoftShadow(
    private val fill: Int,
    private val radius: Float,
    private val offsetY: Float,
    private val blur: Float,
    private val shadow: Int,
) : Drawable() {
    private var bitmap: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()

    override fun onBoundsChange(bounds: Rect) {
        bitmap = null
    }

    // Lets the shadow be drawn outside the view
    override fun getDirtyBounds(): Rect = Rect(bounds).apply {
        inset(-blur.toInt(), -blur.toInt())
        bottom += offsetY.toInt()
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val image = bitmap ?: render().also { bitmap = it }
        target.set(bounds.left - blur, bounds.top - blur + offsetY, bounds.right + blur, bounds.bottom + blur + offsetY)
        paint.color = 0xFF000000.toInt()
        canvas.drawBitmap(image, null, target, paint)
        paint.color = fill
        target.set(bounds)
        canvas.drawRoundRect(target, radius, radius, paint)
    }

    private fun render(): Bitmap {
        val w = ((bounds.width() + 2 * blur) / SCALE).toInt().coerceAtLeast(1)
        val h = ((bounds.height() + 2 * blur) / SCALE).toInt().coerceAtLeast(1)
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = shadow
            // 0.866 turns a CSS blur radius into the matching BlurMaskFilter radius
            maskFilter = BlurMaskFilter(blur * 0.866f / SCALE, BlurMaskFilter.Blur.NORMAL)
        }
        val inset = blur / SCALE
        Canvas(image).drawRoundRect(inset, inset, w - inset, h - inset, radius / SCALE, radius / SCALE, brush)
        return image
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val SCALE = 4f
    }
}

/** Sizes are in dp, matching a CSS box-shadow of "0 [offsetY] [blur] [shadow]". */
fun View.softShadow(fill: Int, radius: Int, offsetY: Int, blur: Int, shadow: Int) {
    val d = resources.displayMetrics.density
    val padding = intArrayOf(paddingLeft, paddingTop, paddingRight, paddingBottom)
    background = SoftShadow(fill, radius * d, offsetY * d, blur * d, shadow)
    setPadding(padding[0], padding[1], padding[2], padding[3])
    elevation = 0f
    var parent = parent
    while (parent is ViewGroup) {
        parent.clipChildren = false
        parent.clipToPadding = false
        parent = parent.parent
    }
}
