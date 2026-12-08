package com.example.ridesharingapp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup.MarginLayoutParams
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.ActivityMainBinding
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.Locale

/** Home: map, entry points, next ride and level progress. */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var map: GoogleMap? = null

    // Asked only when SOS is tapped; the SOS flow continues either way.
    private val sosPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        SafetyManager.triggerEmergencySOS(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(getColor(R.color.background_light), getColor(R.color.primary_dark_blue)),
        )
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTopInset()
        setupClickListeners()
        bindUser(RideRepository.currentUser)
        (supportFragmentManager.findFragmentById(R.id.mapHome) as SupportMapFragment).getMapAsync {
            map = it
            it.uiSettings.isMapToolbarEnabled = false
            it.uiSettings.isMyLocationButtonEnabled = false
            it.setPadding(0, 0, 0, UiKit.dp(this, 28)) // keep the Google logo above the sheet
            it.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(BuildConfig.CAMPUS_LAT, BuildConfig.CAMPUS_LNG), 15f))
            centreOnMe()
        }
    }

    override fun onResume() {
        super.onResume()
        centreOnMe() // permission may have been granted on another screen
        lifecycleScope.launch {
            RideSharingRepository.refreshProfile().onSuccess { bindUser(it) }
        }
        lifecycleScope.launch { loadNextRide() }
    }

    private fun hasLocation() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

    private fun centreOnMe() {
        val map = map ?: return
        if (!hasLocation()) return
        try {
            map.isMyLocationEnabled = true
            LocationServices.getFusedLocationProviderClient(this).lastLocation.addOnSuccessListener { loc ->
                loc?.let { map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 15f)) }
            }
        } catch (_: SecurityException) {
        }
    }

    private fun applyTopInset() {
        val gap = UiKit.dp(this, 12)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            listOf(binding.btnProfile, binding.btnSos).forEach { v ->
                v.updateLayoutParams<MarginLayoutParams> { topMargin = top + gap }
            }
            insets
        }
    }

    private class NextRide(val at: Long, val whenText: String, val drop: String, val driver: String)

    /** Soonest ride I'm booked on or driving. A failed call keeps whatever is already shown. */
    private suspend fun loadNextRide() {
        val booked = lifecycleScope.async { RideSharingRepository.getMyBookings() }
        val offered = lifecycleScope.async { RideSharingRepository.getMyRides() }
        val bookings = booked.await().getOrNull()
        val rides = offered.await().getOrNull()
        if (bookings == null && rides == null) return

        // A ride never started stays "Scheduled" forever, so drop ones long past departure.
        val cutoff = System.currentTimeMillis() - 2 * 60 * 60 * 1000
        fun live(status: String, at: Long) = status == "Ongoing" || (status == "Scheduled" && at >= cutoff)

        val next = (
            bookings.orEmpty().filter { it.status == "Accepted" && live(it.rideStatus, it.departureMillis) }
                .map { NextRide(it.departureMillis, "${it.rideDate}, ${it.rideTime}", it.dropAddress, "with ${it.driverName}") } +
                rides.orEmpty().filter { live(it.status, it.departureMillis) }
                    .map { NextRide(it.departureMillis, "${it.date}, ${it.time}", it.dropAddress, "You're driving") }
            ).minByOrNull { it.at }

        UiKit.setVisible(binding.cardNextRide, next != null)
        if (next != null) {
            binding.tvNextTime.text = "NEXT RIDE · ${next.whenText}"
            binding.tvNextDrop.text = UiKit.shortPlace(next.drop)
            binding.tvNextDriver.text = next.driver
        }
    }

    private fun bindUser(user: UserProfile) {
        binding.tvHeading.text = "${UiKit.greeting()}, ${UiKit.firstName(user.name)}"
        binding.tvAvatarInitials.text = UiKit.initials(user.name.ifBlank { "?" })
        binding.btnProfile.strokeColor = getColor(R.color.brand_white)
        binding.tvPoints.text = String.format(
            Locale.getDefault(), "%,d points · Level %d %s", user.rewardPoints, user.levelNumber, user.levelTitle,
        )

        val next = user.nextLevelAt
        val progress = if (next != null && next > 0) {
            val levelStart = next - (next / user.levelNumber.coerceAtLeast(1))
            ((user.rewardPoints - levelStart) * 100 / (next - levelStart).coerceAtLeast(1)).coerceIn(0, 100)
        } else {
            100
        }
        binding.progressLevel.setProgressCompat(progress, true)
    }

    private fun setupClickListeners() {
        fun open(screen: Class<*>) = startActivity(Intent(this, screen))
        binding.btnSearch.setOnClickListener { open(SearchRideActivity::class.java) }
        binding.tileCampus.setOnClickListener {
            startActivity(Intent(this, SearchRideActivity::class.java).putExtra(SearchRideActivity.EXTRA_TO_CAMPUS, true))
        }
        binding.tileOffer.setOnClickListener { open(OfferRideActivity::class.java) }
        binding.tileRides.setOnClickListener { open(MyRidesActivity::class.java) }
        binding.cardNextRide.setOnClickListener { open(MyRidesActivity::class.java) }
        binding.btnProfile.setOnClickListener { open(ProfileActivity::class.java) }
        binding.rowPoints.setOnClickListener { open(LeaderboardActivity::class.java) }
        binding.btnSos.setOnClickListener {
            if (hasLocation()) {
                SafetyManager.triggerEmergencySOS(this)
            } else {
                sosPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
    }
}
