package com.example.ridesharingapp

import android.animation.AnimatorInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.RecyclerView

/** Gives every tappable view under [root] the press-in scale, including ones added later. */
fun addPressFeedback(root: View) {
    root.viewTreeObserver.addOnGlobalLayoutListener { press(root) }
}

private fun press(view: View) {
    if (view.hasOnClickListeners() && view !is EditText && view !is RecyclerView && view.getTag(R.id.rh_press) == null) {
        view.setTag(R.id.rh_press, true)
        view.stateListAnimator = AnimatorInflater.loadStateListAnimator(view.context, R.animator.rh_press)
    }
    if (view is ViewGroup) for (i in 0 until view.childCount) press(view.getChildAt(i))
}

fun View.springTo(property: DynamicAnimation.ViewProperty, target: Float, damping: Float = 0.75f) {
    SpringAnimation(this, property).apply {
        spring = SpringForce(target).setDampingRatio(damping).setStiffness(420f)
    }.start()
}
