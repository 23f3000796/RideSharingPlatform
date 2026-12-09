package com.example.ridesharingapp

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.ridesharingapp.databinding.ActivitySplashBinding

class SplashActivity : BaseActivity() {

    private lateinit var binding: ActivitySplashBinding
    private var animator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Timeline is in percent of the 4.5s design in splash_reference.html; it is settled at 52%
        animator = ValueAnimator.ofFloat(0f, END).apply {
            duration = (END * 45).toLong()
            interpolator = LinearInterpolator()
            addUpdateListener { render(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    val next = if (LocalPrefs.onboarded) LoginActivity::class.java else OnboardingActivity::class.java
                    startActivity(Intent(this@SplashActivity, next))
                    finish()
                }
            })
        }
        render(0f)
        animator?.start()
    }

    override fun onDestroy() {
        animator?.removeAllListeners()
        animator?.cancel()
        super.onDestroy()
    }

    private fun render(t: Float) = with(binding) {
        val dp = resources.displayMetrics.density
        val swapped = t >= 38f

        val wipe = track(t, 3f to 0f, 15f to 1f)
        road.clipBounds = Rect(0, 0, (road.width * wipe).toInt(), road.height)
        road.alpha = if (swapped) 0f else 1f

        drop(pinBig, t, swapped, 0.30f, 0.78f, 12f, 23f, 28f, 33f, 14f)
        drop(pinSmall, t, swapped, 0.72f, 0.80f, 18f, 29f, 33f, 37f, 11f)
        full.alpha = if (swapped) 1f else 0f

        glow.alpha = track(t, 0f to 0f, 40f to 1f)
        listOf(ring1 to 0f, ring2 to 5f).forEach { (ring, delay) ->
            val r = t - delay
            ring.alpha = track(r, 24f to 0f, 30f to 0.55f, 47f to 0f)
            ring.scaleX = track(r, 24f to 0.45f, 47f to 1.55f)
            ring.scaleY = ring.scaleX
        }

        name.alpha = track(t, 32f to 0f, 46f to 1f)
        name.translationY = track(t, 32f to 22f, 46f to 0f) * dp
        name.letterSpacing = track(t, 32f to 0.12f, 46f to -0.04f)
        tagline.alpha = track(t, 40f to 0f, END to 1f)
        tagline.translationY = track(t, 40f to 14f, END to 0f) * dp
    }

    /** Falls from above, squashes on landing, bounces once. */
    private fun drop(
        pin: View, t: Float, swapped: Boolean, px: Float, py: Float,
        start: Float, land: Float, bounce: Float, rest: Float, height: Float
    ) {
        val dp = resources.displayMetrics.density
        pin.pivotX = pin.width * px
        pin.pivotY = pin.height * py
        pin.alpha = if (swapped) 0f else track(t, start to 0f, land to 1f)
        pin.translationY = track(t, start to -150f, land to 0f, bounce to -height, rest to 0f) * dp
        pin.scaleX = track(t, start to 1f, land to 1.08f, bounce to 0.97f, rest to 1f)
        pin.scaleY = track(t, start to 1f, land to 0.9f, bounce to 1.04f, rest to 1f)
    }

    /** Linear interpolation between (time, value) keyframes, held at both ends. */
    private fun track(t: Float, vararg keys: Pair<Float, Float>): Float {
        if (t <= keys.first().first) return keys.first().second
        for (i in 1 until keys.size) {
            val (t1, v1) = keys[i]
            if (t <= t1) {
                val (t0, v0) = keys[i - 1]
                return v0 + (v1 - v0) * (t - t0) / (t1 - t0)
            }
        }
        return keys.last().second
    }

    private companion object {
        const val END = 52f
    }
}
