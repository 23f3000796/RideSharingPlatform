package com.example.ridesharingapp

import android.app.Activity
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import com.example.ridesharingapp.databinding.SheetAvatarBinding

/** Pick one of the six avatars; it is kept on this phone. */
fun Activity.avatarSheet(onPicked: () -> Unit) {
    val binding = SheetAvatarBinding.inflate(layoutInflater)
    val dialog = bottomSheet(binding.root)
    val ring = UiKit.dp(this, 44).toFloat() // half of the 88dp selector
    val circle = object : ViewOutlineProvider() {
        override fun getOutline(v: View, o: Outline) = o.setOval(0, 0, v.width, v.height)
    }
    fun moveRing(v: View, animate: Boolean) {
        val x = binding.grid.left + v.left + v.width / 2f - ring
        val y = binding.grid.top + v.top + v.height / 2f - ring
        if (animate) binding.selector.animate().translationX(x).translationY(y).setDuration(180).start()
        else { binding.selector.translationX = x; binding.selector.translationY = y; binding.selector.visibility = View.VISIBLE }
    }
    for (i in 0 until binding.grid.childCount) {
        val view = binding.grid.getChildAt(i) as ImageView
        view.setImageResource(LocalPrefs.avatarThumb[i])
        view.outlineProvider = circle
        view.clipToOutline = true
        view.setOnClickListener {
            LocalPrefs.avatar = i
            moveRing(view, true)
            view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).withEndAction {
                view.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
            }.start()
            view.postDelayed({ dialog.dismiss(); onPicked() }, 200)
        }
    }
    binding.grid.post { moveRing(binding.grid.getChildAt(LocalPrefs.avatar), false) }
    // 40% navy scrim over the whole screen instead of the stock black dim
    dialog.window?.setDimAmount(0f)
    dialog.window?.setBackgroundDrawable(ColorDrawable(0x660B1B3A))
    dialog.show()
}
