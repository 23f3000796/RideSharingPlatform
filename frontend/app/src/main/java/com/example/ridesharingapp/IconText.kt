package com.example.ridesharingapp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.SpannableStringBuilder
import android.text.style.ReplacementSpan
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat

/** A vector icon sitting in a line of text; [color] null follows the text's own colour. */
private fun iconSpan(context: Context, icon: Int, color: Int?, gap: Int): ReplacementSpan {
    val drawable = DrawableCompat.wrap(ContextCompat.getDrawable(context, icon)!!.mutate())
    drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
    return object : ReplacementSpan() {
        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            // A line made only of this span would otherwise have no height and not be drawn
            fm?.let { paint.getFontMetricsInt(it) }
            return drawable.bounds.width() + gap * 2
        }

        override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            val centre = y + (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2
            DrawableCompat.setTint(drawable, color ?: paint.color)
            canvas.save()
            canvas.translate(x + gap, centre - drawable.bounds.height() / 2f)
            drawable.draw(canvas)
            canvas.restore()
        }
    }
}

/** Label followed by a vector icon, both centred together, in the label's colour. */
fun TextView.setTextWithIcon(label: String, icon: Int) {
    contentDescription = label.ifEmpty { "Next" }
    text = SpannableStringBuilder(label).append("i", iconSpan(context, icon, null, if (label.isEmpty()) 0 else UiKit.dp(context, 3)), 0)
}

/** "Pickup [arrow] Drop" with short place names; screen readers hear "to". */
fun Context.routeText(from: String, to: String): CharSequence =
    SpannableStringBuilder(UiKit.shortPlace(from))
        .append(" to ", iconSpan(this, R.drawable.rh_ic_forward, null, UiKit.dp(this, 5)), 0)
        .append(UiKit.shortPlace(to))
