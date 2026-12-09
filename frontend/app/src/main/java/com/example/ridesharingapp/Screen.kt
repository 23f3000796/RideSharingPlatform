package com.example.ridesharingapp

import android.app.Activity
import android.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.widget.NestedScrollView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams

/** Art and maps run under a transparent status bar with dark icons; the navigation bar stays light. */
fun ComponentActivity.drawUnderStatusBar() = enableEdgeToEdge(
    statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
    navigationBarStyle = SystemBarStyle.light(getColor(R.color.background_light), getColor(R.color.primary_dark_blue)),
)

/** Fades in a plain strip behind the status bar once the page has scrolled under it. */
fun Activity.scrimOnScroll(scroll: NestedScrollView) {
    val content = findViewById<ViewGroup>(android.R.id.content)
    val scrim = View(this).apply { setBackgroundColor(getColor(R.color.background_light)); alpha = 0f }
    content.addView(scrim, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
    scroll.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
        val height = ViewCompat.getRootWindowInsets(content)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        if (scrim.layoutParams.height != height) scrim.updateLayoutParams { this.height = height }
        val fade = (y / (UiKit.dp(this, 160).toFloat())).coerceIn(0f, 1f)
        scrim.alpha = fade
        // Dark icons are needed on the pale strip
        WindowCompat.getInsetsController(window, content).isAppearanceLightStatusBars = fade > 0.5f
    })
}

/** Moves a view down by the status bar height, on top of the margin it has in XML. */
fun View.marginBelowStatusBar() {
    val base = (layoutParams as ViewGroup.MarginLayoutParams).topMargin
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
        v.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = base + top }
        insets
    }
}
