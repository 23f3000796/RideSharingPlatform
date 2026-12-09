package com.example.ridesharingapp

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.example.ridesharingapp.databinding.ActivityOnboardingBinding
import com.example.ridesharingapp.databinding.ItemOnboardBinding

class OnboardingActivity : BaseActivity() {

    private class Page(val art: Int, val card: Int, val title: String, val body: String)

    private val pages = listOf(
        Page(R.drawable.art_onboard1, R.layout.onboard_card1, "Going the same way?", "Search your route and see who’s driving it. Or offer your empty seats."),
        Page(R.drawable.art_onboard2, R.layout.onboard_card2, "Split the fare.", "The trip cost is shared by seat. You see your price before you book."),
        Page(R.drawable.art_onboard3, R.layout.onboard_card3, "Travel safer.", "Match the number plate before you get in. SOS calls or texts your contact."),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawUnderStatusBar()
        val binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnSkip.marginBelowStatusBar()

        binding.pager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = pages.size
            override fun getItemViewType(position: Int) = position
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val item = ItemOnboardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
                val page = pages[viewType]
                item.art.loadArt(page.art)
                item.title.text = page.title
                item.body.text = page.body
                LayoutInflater.from(parent.context).inflate(page.card, item.cardHolder, true)
                return object : RecyclerView.ViewHolder(item.root) {}
            }
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {}
        }

        binding.pager.offscreenPageLimit = 2

        val dots = listOf(binding.dot1, binding.dot2, binding.dot3)
        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                dots.forEachIndexed { i, dot -> select(dot, i == position) }
                binding.btnNext.setTextWithIcon(if (position == pages.lastIndex) "Get started" else "Next", R.drawable.rh_ic_forward)
            }
        })

        binding.btnSkip.setOnClickListener { done() }
        binding.btnNext.setOnClickListener {
            if (binding.pager.currentItem == pages.lastIndex) done() else binding.pager.currentItem += 1
        }
    }

    private fun select(dot: View, on: Boolean) {
        dot.setBackgroundResource(if (on) R.drawable.rh_dot_on else R.drawable.rh_dot_off)
        dot.updateLayoutParams { width = UiKit.dp(this@OnboardingActivity, if (on) 26 else 8) }
    }

    private fun done() {
        LocalPrefs.onboarded = true
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
    }
}
