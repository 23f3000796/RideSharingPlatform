package com.example.ridesharingapp

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.example.ridesharingapp.databinding.ViewNavBinding

const val NAV_HOME = 0
const val NAV_RIDES = 1
const val NAV_RANKS = 2

private fun ViewNavBinding.tabs() = listOf(navHome, navRides, navRanks, navProfile)

/** The floating bottom bar of the tab screens. Call from onCreate and again from onResume. */
fun Activity.navBar(nav: ViewNavBinding, current: Int) {
    nav.root.softShadow(getColor(R.color.card_background), 30, 16, 34, 0x33182464)
    val tabs = nav.tabs()
    tabs.forEachIndexed { i, tab ->
        // The current tab is wider and shows its name
        tab.updateLayoutParams<LinearLayout.LayoutParams> {
            width = if (i == current) UiKit.dp(this@navBar, 128) else 0
            weight = if (i == current) 0f else 1f
        }
        UiKit.setVisible(tab.getChildAt(1), i == current)
    }
    nav.root.doOnLayout { it.post { slide(nav, tabs[current], false) } }
    var switching = false
    tabs.forEachIndexed { i, tab ->
        tab.setOnClickListener {
            if (i == current || switching) return@setOnClickListener
            // Blocks a second tap while the highlight is moving
            switching = true
            slide(nav, tab, true)
            tab.postDelayed({
                switching = false
                val screen = listOf(MainActivity::class.java, MyRidesActivity::class.java, LeaderboardActivity::class.java, ProfileActivity::class.java)[i]
                val intent = Intent(this, screen)
                if (i == NAV_HOME) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                startActivity(intent)
                // Tabs replace each other, so Back always returns home
                if (current != NAV_HOME && screen != ProfileActivity::class.java) finish()
                if (screen == ProfileActivity::class.java) slide(nav, tabs[current], false)
            }, 200)
        }
    }
}

/** Slides the highlight under [tab] and colours that tab white. */
private fun Activity.slide(nav: ViewNavBinding, tab: View, animate: Boolean) {
    val pill = nav.navPill
    if (tab.width == 0) return
    val shown = if (tab.width < UiKit.dp(this, 100)) UiKit.dp(this, 48) else tab.width
    val x = (tab.parent as View).left + tab.left + (tab.width - shown) / 2f - pill.left
    val fromX = pill.translationX
    val fromWidth = pill.width
    ValueAnimator.ofFloat(0f, 1f).apply {
        duration = if (animate) 220 else 0
        interpolator = FastOutSlowInInterpolator()
        addUpdateListener {
            val t = it.animatedValue as Float
            pill.translationX = fromX + (x - fromX) * t
            pill.updateLayoutParams { this.width = (fromWidth + (shown - fromWidth) * t).toInt() }
        }
        start()
    }
    nav.tabs().forEach {
        val color = getColor(if (it === tab) R.color.text_on_dark else R.color.text_secondary)
        val group = it as ViewGroup
        (group.getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(color)
        (group.getChildAt(1) as TextView).setTextColor(color)
    }
}
