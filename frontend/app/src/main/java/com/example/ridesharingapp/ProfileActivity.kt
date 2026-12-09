package com.example.ridesharingapp

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.ridesharingapp.databinding.ActivityProfileBinding
import kotlinx.coroutines.launch
import java.util.Locale

class ProfileActivity : BaseActivity() {

    private lateinit var binding: ActivityProfileBinding
    private lateinit var historyAdapter: RideAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        drawUnderStatusBar()
        scrimOnScroll(binding.page)
        binding.topBar.marginBelowStatusBar()
        binding.ivArt.loadArt(R.drawable.art_profile)
        showAvatar()
        binding.btnAvatar.setOnClickListener { avatarSheet(::showAvatar) }
        binding.tvOffered.setOnClickListener {
            startActivity(Intent(this, MyRidesActivity::class.java).putExtra(MyRidesActivity.EXTRA_TAB, MyRidesActivity.TAB_OFFERED))
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnEdit.setOnClickListener { startActivity(Intent(this, EditProfileActivity::class.java)) }
        binding.cardEmergency.setOnClickListener {
            // No contact yet: the guided three-step setup; otherwise edit it
            val screen = if (RideRepository.currentUser.emergencyContactPhone.isNullOrBlank()) SafetyActivity::class.java else EditProfileActivity::class.java
            startActivity(Intent(this, screen))
        }
        binding.tvLogout.setOnClickListener {
            confirmSheet(
                title = "Sign out?",
                primary = "Sign out",
                onPrimary = {
                    RideSharingRepository.logout()
                    startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
                    finish()
                },
                secondary = "Cancel",
            )
        }

        historyAdapter = RideAdapter(showMatch = false) { ride ->
            startActivity(Intent(this, RideDetailsActivity::class.java).putExtra(SearchRideActivity.EXTRA_RIDE, ride))
        }
        binding.rvRideHistory.layoutManager = LinearLayoutManager(this)
        binding.rvRideHistory.adapter = historyAdapter

        bindUser(RideRepository.currentUser)
    }

    override fun onResume() {
        super.onResume()
        loadProfileAndHistory()
    }

    private fun showAvatar() = binding.ivAvatar.loadArt(LocalPrefs.avatarBig[LocalPrefs.avatar], UiKit.dp(this, 260))

    private fun bindUser(user: UserProfile) {
        binding.tvUserName.text = user.name
        binding.tvUserSub.text = listOfNotNull(
            user.department?.takeIf { it.isNotBlank() } ?: user.course?.takeIf { it.isNotBlank() },
            user.year?.let { "Year $it" },
        ).joinToString(" · ")
        UiKit.setVisible(binding.tvUserSub, binding.tvUserSub.text.isNotEmpty())
        binding.tvUserLevel.text = user.level
        binding.tvPoints.text = String.format(Locale.getDefault(), "%,d", user.rewardPoints)
        binding.tvRidesCount.text = user.ridesCompleted.toString()
        binding.tvOffered.setTextWithIcon("${UiKit.plural(user.ridesOffered, "ride")} offered", R.drawable.rh_ic_forward)
        binding.tvRatingValue.text = if (user.rating > 0f) String.format(Locale.getDefault(), "%.1f", user.rating) else "New"
        binding.tvRatingLabel.text = if (user.reviewsReceived > 0) UiKit.plural(user.reviewsReceived, "review") else "Rating"

        binding.tvRollNo.text = user.rollNumber.ifBlank { "—" }
        binding.tvEmail.text = user.collegeEmail.ifBlank { "—" }
        binding.tvCollegeID.text = user.collegeId
        binding.tvDepartment.text = user.department?.takeIf { it.isNotBlank() } ?: "Add in Edit profile"
        binding.tvCourse.text = listOfNotNull(user.course?.takeIf { it.isNotBlank() }, user.year?.let { "Year $it" })
            .joinToString(" · ").ifEmpty { "—" }
        binding.tvGender.text = user.gender
        binding.tvBlood.text = user.bloodGroup?.takeIf { it.isNotBlank() } ?: "—"
        binding.tvVehicle.text = user.vehicleNumber?.takeIf { it.isNotBlank() } ?: "No vehicle added"
        binding.layoutVerified.visibility = if (user.isVerified) View.VISIBLE else View.GONE

        binding.tvEmergencyAction.text = if (user.emergencyContactPhone.isNullOrBlank()) "Add" else "Change"
        if (user.emergencyContactPhone.isNullOrBlank()) {
            binding.tvEmergencyName.text = "Add an emergency contact"
            binding.tvEmergencyPhone.text = "They can be called or texted your location during an SOS"
        } else {
            binding.tvEmergencyName.text = "SOS goes to ${user.emergencyContactName ?: "your contact"}"
            binding.tvEmergencyPhone.text = user.emergencyContactPhone
        }
    }

    private fun loadProfileAndHistory() {
        lifecycleScope.launch {
            var me: UserProfile? = null
            RideSharingRepository.refreshProfile().fold(
                onSuccess = { me = it; bindUser(it) },
                onFailure = { e -> message(e.message ?: "Profile error") },
            )
            binding.tvRank.text = RideSharingRepository.getLeaderboard(page = 1, limit = 50).getOrNull()
                ?.first?.firstOrNull { it.userId == RideRepository.currentUserId }?.let { "#${it.rank}" } ?: "—"
            RideSharingRepository.getMyRides(limit = 20).fold(
                onSuccess = { list ->
                    // my-rides doesn't embed the driver, so these cards would read "New": use your own rating
                    val rides = me?.let { u -> list.map { it.copy(driverRating = u.rating) } } ?: list
                    historyAdapter.submitList(rides)
                    binding.tvHistoryEmpty.visibility = if (rides.isEmpty()) View.VISIBLE else View.GONE
                },
                onFailure = {
                    historyAdapter.submitList(emptyList())
                    binding.tvHistoryEmpty.visibility = View.VISIBLE
                },
            )
        }
    }
}
