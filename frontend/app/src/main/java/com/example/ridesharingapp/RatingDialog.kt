package com.example.ridesharingapp

import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.view.LayoutInflater
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.DialogRateBinding
import kotlinx.coroutines.launch

/** 1–5 star rating + comment, posted to /reviews. */
object RatingDialog {

    private val labels = mapOf(1 to "Poor", 2 to "Below average", 3 to "Okay", 4 to "Good", 5 to "Excellent")

    fun show(
        activity: AppCompatActivity,
        rideId: String,
        targetId: String,
        targetName: String,
        asDriver: Boolean,
        destination: String = "",
        onDone: () -> Unit,
    ) {
        val b = DialogRateBinding.inflate(LayoutInflater.from(activity))
        val name = UiKit.firstName(targetName)
        val prompt = if (asDriver) {
            "How was $name as a co-passenger?"
        } else {
            "Your ride with $name" + if (destination.isBlank()) "" else " to ${UiKit.shortPlace(destination)}"
        }
        // The person's name stands out in the line
        b.tvRatePrompt.text = android.text.SpannableString(prompt).apply {
            val at = prompt.indexOf(name)
            if (at >= 0) {
                setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, at + name.length, 0)
                setSpan(android.text.style.ForegroundColorSpan(activity.getColor(R.color.text_primary)), at, at + name.length, 0)
            }
        }
        b.ivArt.loadArt(R.drawable.art_rate)
        var rating = 5
        fun showStars() {
            for (i in 0 until b.layoutStars.childCount) {
                val star = b.layoutStars.getChildAt(i) as ImageView
                star.imageTintList = ColorStateList.valueOf(activity.getColor(if (i < rating) R.color.gold else R.color.border_divider))
                star.isSelected = i < rating
            }
            b.tvRatingLabel.text = labels[rating]
        }
        for (i in 0 until b.layoutStars.childCount) b.layoutStars.getChildAt(i).setOnClickListener { rating = i + 1; showStars() }
        showStars()
        b.btnComment.setOnClickListener {
            it.visibility = View.GONE
            b.etComment.visibility = View.VISIBLE
            b.etComment.requestFocus()
        }

        val dialog = activity.bottomSheet(b.root)
        b.btnLater.setOnClickListener { dialog.dismiss() }
        b.btnReached.setOnClickListener { UiKit.shareText(activity, UiKit.reachedText(destination.ifBlank { "my destination" }), "Share") }
        val submit = b.btnSubmit
        submit.setOnClickListener {
                submit.isEnabled = false
                activity.lifecycleScope.launch {
                    val result = RideSharingRepository.submitReview(
                        rideId = rideId,
                        targetId = targetId,
                        rating = rating,
                        comment = b.etComment.text?.toString(),
                    )
                    result.fold(
                        onSuccess = { msg ->
                            activity.message("$msg (+5 points)", ok = true)
                            dialog.dismiss()
                            onDone()
                        },
                        onFailure = { e ->
                            submit.isEnabled = true
                            activity.message(e.message ?: "Could not submit rating")
                        },
                    )
                }
        }
        dialog.show()
    }
}
