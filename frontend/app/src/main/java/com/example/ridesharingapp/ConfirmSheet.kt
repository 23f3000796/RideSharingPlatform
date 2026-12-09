package com.example.ridesharingapp

import android.app.Activity
import android.view.LayoutInflater
import android.widget.TextView
import com.example.ridesharingapp.databinding.SheetConfirmBinding

/** A confirmation as a bottom sheet. [destructiveSecondary] puts the risky choice in red below the safe one. */
fun Activity.confirmSheet(
    title: String,
    headline: CharSequence = "",
    body: String = "",
    amount: String = "",
    amountNote: String = "",
    primary: String,
    onPrimary: () -> Unit = {},
    secondary: String? = null,
    onSecondary: () -> Unit = {},
    destructiveSecondary: Boolean = false,
    danger: Boolean = false,
    filledSecondary: Boolean = false,
    boxed: Boolean = false,
) {
    val binding = SheetConfirmBinding.inflate(LayoutInflater.from(this))
    fun fill(view: TextView, text: CharSequence) {
        view.text = text
        UiKit.setVisible(view, text.isNotBlank())
    }
    fill(binding.tvTitle, title)
    fill(binding.tvHeadline, headline)
    fill(binding.tvBody, body)
    fill(binding.tvAmount, amount)
    fill(binding.tvAmountNote, amountNote)
    fill(binding.btnSecondary, secondary.orEmpty())
    binding.btnSecondary.setTextColor(getColor(if (destructiveSecondary) R.color.danger else R.color.text_secondary))
    binding.btnPrimary.text = primary
    if (danger) binding.btnPrimary.setBackgroundResource(R.drawable.rh_btn_red)
    if (filledSecondary) {
        binding.btnSecondary.setBackgroundResource(R.drawable.rh_btn_grey)
        binding.btnSecondary.setTextColor(getColor(R.color.text_primary))
        binding.btnPrimary.elevation = 0f
    }
    if (boxed) {
        binding.box.setBackgroundResource(R.drawable.rh_key)
        val pad = UiKit.dp(this, 14)
        binding.box.setPadding(pad, pad, pad, pad)
        for (v in listOf(binding.tvHeadline, binding.tvBody)) v.gravity = android.view.Gravity.START
        binding.tvBody.textSize = 12f
    }
    val dialog = bottomSheet(binding.root)
    binding.btnPrimary.setOnClickListener { dialog.dismiss(); onPrimary() }
    binding.btnSecondary.setOnClickListener { dialog.dismiss(); onSecondary() }
    dialog.show()
}
