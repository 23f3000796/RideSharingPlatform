package com.example.ridesharingapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/** A fully expanded bottom sheet with the app's rounded white surface and a light navigation bar. */
fun Context.bottomSheet(content: View): BottomSheetDialog = BottomSheetDialog(this, R.style.RhSheet).apply {
    setContentView(content)
    behavior.state = BottomSheetBehavior.STATE_EXPANDED
    behavior.skipCollapsed = true
    window?.let { WindowCompat.getInsetsController(it, content).isAppearanceLightNavigationBars = true }
    window?.setWindowAnimations(R.style.RhSheetAnim)
    // Spring up from below instead of the stock slide
    content.translationY = UiKit.dp(this@bottomSheet, 500).toFloat()
    setOnShowListener { content.springTo(DynamicAnimation.TRANSLATION_Y, 0f, 0.82f) }
    addPressFeedback(content)
    // The sheet's own white fills the space behind the navigation bar
    val bottom = content.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime())
        v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bottom + bars.bottom)
        insets
    }
}

/** A map marker drawn from a shape drawable. */
fun Context.marker(drawable: Int): BitmapDescriptor {
    val d = ContextCompat.getDrawable(this, drawable)!!
    val bitmap = Bitmap.createBitmap(d.intrinsicWidth, d.intrinsicHeight, Bitmap.Config.ARGB_8888)
    d.setBounds(0, 0, bitmap.width, bitmap.height)
    d.draw(Canvas(bitmap))
    return BitmapDescriptorFactory.fromBitmap(bitmap)
}
