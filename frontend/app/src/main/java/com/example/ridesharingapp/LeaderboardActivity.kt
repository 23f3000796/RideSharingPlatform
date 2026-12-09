package com.example.ridesharingapp

import androidx.core.view.WindowCompat
import android.widget.TextView
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.ActivityLeaderboardBinding
import com.example.ridesharingapp.databinding.ItemLeaderboardBinding
import com.example.ridesharingapp.network.ModelMapper
import kotlinx.coroutines.launch
import java.util.Locale

class LeaderboardActivity : BaseActivity() {

    private lateinit var binding: ActivityLeaderboardBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLeaderboardBinding.inflate(layoutInflater)
        setContentView(binding.root)
        drawUnderStatusBar()
        scrimOnScroll(binding.page)
        // The art behind the status bar is dark
        WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars = false
        binding.topBar.marginBelowStatusBar()
        binding.ivArt.loadArt(R.drawable.art_ranks)
        binding.btnEarn.setOnClickListener { UiKit.setVisible(binding.tvEarn, binding.tvEarn.visibility != View.VISIBLE) }

        val me = RideRepository.currentUser
        binding.tvMyNumber.text = "—"
        binding.tvMyRank.text = String.format(Locale.getDefault(), "You · %,d points", me.rewardPoints)
        binding.tvMyNext.text = me.levelTitle

        lifecycleScope.launch {
            RideSharingRepository.getLeaderboard(page = 1, limit = 50).fold(
                onSuccess = { (rows, _) -> render(rows) },
                onFailure = { e -> message(e.message ?: "Could not load leaderboard") },
            )
            binding.progress.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        navBar(binding.nav, NAV_RANKS)
    }

    private fun render(rows: List<LeaderboardUiRow>) {
        val myId = RideRepository.currentUserId
        val mine = rows.indexOfFirst { it.userId == myId }
        if (mine >= 0) {
            val me = rows[mine]
            binding.tvMyNumber.text = "#${me.rank}"
            binding.tvMyRank.text = String.format(Locale.getDefault(), "You · %,d points", me.points)
            val above = rows.getOrNull(mine - 1)
            binding.tvMyNext.text = if (above == null) {
                me.levelTitle
            } else {
                "${me.levelTitle} · ${above.points - me.points + 1} to pass ${UiKit.firstName(above.name)}"
            }
        }

        val podium = rows.take(3)
        if (podium.size == 3) {
            binding.layoutPodium.visibility = View.VISIBLE
            bindPodium(binding.av1, binding.name1, binding.points1, podium[0], 0xFFFFC233.toInt(), myId)
            bindPodium(binding.av2, binding.name2, binding.points2, podium[1], 0xFFC9D1E0.toInt(), myId)
            bindPodium(binding.av3, binding.name3, binding.points3, podium[2], 0xFFD58A52.toInt(), myId)
        } else {
            binding.layoutPodium.visibility = View.GONE
        }
        binding.list.removeAllViews()
        for (u in if (podium.size == 3) rows.drop(3) else rows) {
            val b = ItemLeaderboardBinding.inflate(layoutInflater, binding.list, false)
            b.tvRank.text = u.rank.toString()
            b.tvAvatar.text = UiKit.initials(u.name)
            b.tvAvatar.background = UiKit.circle(ModelMapper.avatarColorFor(u.userId))
            b.tvName.text = if (u.userId == myId) "${u.name} (you)" else u.name
            b.tvSub.text = listOfNotNull(
                UiKit.plural(u.ridesCompleted, "trip"),
                u.rating.takeIf { it > 0f }?.let { "★${UiKit.rating(it)}" },
                u.levelTitle,
                u.department?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            b.tvPoints.text = String.format(Locale.getDefault(), "%,d pts", u.points)
            if (u.userId == myId) b.root.setBackgroundResource(R.drawable.rh_banner_blue)
            binding.list.addView(b.root)
        }
    }

    private fun bindPodium(avatar: TextView, name: TextView, points: TextView, row: LeaderboardUiRow, ring: Int, myId: String) {
        avatar.text = UiKit.initials(row.name)
        avatar.setTextColor(getColor(R.color.accent_blue))
        avatar.background = UiKit.circle(getColor(R.color.card_background)).apply { setStroke(UiKit.dp(this@LeaderboardActivity, 3), ring) }
        name.text = if (row.userId == myId) "You" else shortName(row.name)
        points.text = String.format(Locale.getDefault(), "%,d pts", row.points)
    }

    private fun shortName(name: String): String {
        val parts = name.trim().split(" ").filter { it.isNotEmpty() }
        return if (parts.size >= 2) "${parts[0]} ${parts[1].first()}." else name
    }
}
