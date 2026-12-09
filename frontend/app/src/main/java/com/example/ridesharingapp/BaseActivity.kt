package com.example.ridesharingapp

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.max

/** The designs are 360dp wide: on wider screens everything is drawn proportionally larger. */
abstract class BaseActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        val current = newBase.resources.configuration
        // The short side, so rotating does not change the size of things
        val scale = (current.smallestScreenWidthDp / DESIGN_WIDTH_DP).coerceAtMost(MAX_SCALE)
        if (scale <= 1f) {
            super.attachBaseContext(newBase)
            return
        }
        // A small system font setting would shrink the design; larger settings still apply
        val larger = Configuration().apply {
            fontScale = max(current.fontScale, 1.0f)
            densityDpi = (current.densityDpi * scale).toInt()
            screenWidthDp = (current.screenWidthDp / scale).toInt()
            screenHeightDp = (current.screenHeightDp / scale).toInt()
            smallestScreenWidthDp = (current.smallestScreenWidthDp / scale).toInt()
        }
        super.attachBaseContext(newBase.createConfigurationContext(larger))
    }

    private companion object {
        const val DESIGN_WIDTH_DP = 360f
        const val MAX_SCALE = 1.18f
    }
}
