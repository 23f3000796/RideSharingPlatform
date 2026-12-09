package com.example.ridesharingapp

import android.content.Context
import android.view.LayoutInflater
import android.widget.Toast
import com.example.ridesharingapp.databinding.ViewMessageBinding

/** The app's floating message: red mark for problems, green tick for [ok]. A toast, so it outlives finish(). */
@Suppress("DEPRECATION") // custom toast views are still shown while the app is in front
fun Context.message(text: CharSequence?, ok: Boolean = false) {
    val binding = ViewMessageBinding.inflate(LayoutInflater.from(this))
    binding.tvMessage.text = text ?: "Something went wrong"
    binding.ivMessage.setImageResource(if (ok) R.drawable.rh_ic_tick_small else R.drawable.rh_ic_bang)
    binding.ivMessage.background.mutate().setTint(getColor(if (ok) R.color.success else R.color.danger))
    Toast(applicationContext).apply {
        view = binding.root
        duration = Toast.LENGTH_LONG
        setGravity(android.view.Gravity.BOTTOM or android.view.Gravity.FILL_HORIZONTAL, 0, UiKit.dp(this@message, 100))
    }.show()
}
