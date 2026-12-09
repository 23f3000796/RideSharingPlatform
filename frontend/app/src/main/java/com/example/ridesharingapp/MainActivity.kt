package com.example.ridesharingapp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.updateLayoutParams
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.ActivityMainBinding
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Home: search or offer, next ride, seat requests, points and safety. */
class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private var user: UserProfile? = null
    private var bookings: List<BookingRequest>? = null
    private var rides: List<RideResult>? = null
    private var requests: List<BookingRequest>? = null

    // Asked only when SOS is tapped; the SOS flow continues either way.
    private val sosPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        SafetyManager.triggerEmergencySOS(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawUnderStatusBar()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.homeHeader.marginBelowStatusBar()
        // The evening sky is dark, so the status bar icons are light
        WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars = false
        addShadows()
        // Both pictures are loaded up front so switching never flashes
        binding.imgHomeRide.loadArt(R.drawable.art_home_eve_ride)
        binding.imgHomeDrive.loadArt(R.drawable.art_home_eve_drive)
        binding.imgHomeRide.alpha = if (LocalPrefs.driving) 0f else 1f
        binding.imgHomeDrive.alpha = if (LocalPrefs.driving) 1f else 0f
        // Without this a fading container clips the shadows of its cards
        binding.homeContent.forceHasOverlappingRendering(false)
        if (firstLoad) {
            firstLoad = false
            riseIn()
        }
        setupClickListeners()
        if (savedInstanceState == null) {
            binding.homeNav.root.translationY = UiKit.dp(this, 90).toFloat()
            binding.homeNav.root.springTo(DynamicAnimation.TRANSLATION_Y, 0f)
        }
        bindUser(RideRepository.currentUser)
    }

    override fun onResume() {
        super.onResume()
        navBar(binding.homeNav, NAV_HOME)
        render()
        lifecycleScope.launch {
            RideSharingRepository.refreshProfile().onSuccess { bindUser(it) }
        }
        load()
    }

    /** A failed call keeps whatever is already shown. */
    private fun load() {
        lifecycleScope.launch {
            val booked = async { RideSharingRepository.getMyBookings() }
            val offered = async { RideSharingRepository.getMyRides() }
            val asked = async { RideSharingRepository.getDriverBookings() }
            booked.await().getOrNull()?.let { bookings = it }
            offered.await().getOrNull()?.let { rides = it }
            asked.await().getOrNull()?.let { requests = it }
            render()
        }
    }

    private fun bindUser(profile: UserProfile) {
        user = profile
        binding.tvPoints.text = String.format(Locale.getDefault(), "%,d points", profile.rewardPoints)
        binding.tvLevel.text = "Level ${profile.levelNumber}"
        val hasContact = !profile.emergencyContactPhone.isNullOrBlank() || !profile.emergencyContact.isNullOrBlank()
        binding.tvContacts.text = if (hasContact) "1 contact" else "Not set up"
        binding.tileSafetyIcon.setImageResource(if (hasContact) R.drawable.rh_ic_shield_ok else R.drawable.rh_ic_shield_warn)
        binding.tileSafetyIcon.setBackgroundResource(if (hasContact) R.drawable.rh_icon_green else R.drawable.rh_icon_amber)
        render()
    }

    private fun render() {
        val driving = LocalPrefs.driving
        renderHeader(driving)

        binding.tvWhere.text = if (driving) "Where are you headed?" else "Where to?"
        renderPlaces()

        // A ride never started stays "Scheduled" forever, so drop ones long past departure.
        val cutoff = System.currentTimeMillis() - 2 * 60 * 60 * 1000
        fun live(status: String, at: Long) = status == "Ongoing" || (status == "Scheduled" && at >= cutoff)

        val request = requests.orEmpty().filter { it.status == "Pending" && live(it.rideStatus, it.departureMillis) }
        val booking = bookings.orEmpty().filter { it.status == "Accepted" && live(it.rideStatus, it.departureMillis) }
            .minByOrNull { it.departureMillis }
        val offered = rides.orEmpty().filter { live(it.status, it.departureMillis) }.minByOrNull { it.departureMillis }

        UiKit.setVisible(binding.cardRequest, driving && request.isNotEmpty())
        UiKit.setVisible(binding.cardDriving, driving && request.isEmpty() && offered != null)
        UiKit.setVisible(binding.cardNextRide, !driving && booking != null)

        val first = request.firstOrNull()
        if (first != null) {
            binding.tvRequestCount.text = "${request.size} waiting"
            binding.tvRequestTitle.text = "${UiKit.firstName(first.passengerName)} wants ${UiKit.plural(first.seatsRequested, "seat")}"
            binding.tvRequestDetail.text = android.text.TextUtils.concat(route(first.pickupAddress, first.dropAddress), " · ${first.rideDate} ${first.rideTime}")
            binding.btnAccept.setOnClickListener {
                act({ RideSharingRepository.acceptBooking(first.bookingId) }, "Booking accepted")
            }
            binding.btnDecline.setOnClickListener {
                confirmSheet(
                    title = "Decline request?",
                    body = "${first.passengerName} will be told it was declined.",
                    primary = "Decline",
                    onPrimary = { act({ RideSharingRepository.rejectBooking(first.bookingId) }, "Request declined") },
                    secondary = "Back",
                    danger = true,
                )
            }
        }
        if (offered != null) {
            binding.tvDriveWhen.text = if (offered.status == "Ongoing") "Ongoing" else "${offered.date}, ${offered.time}"
            binding.tvDriveRoute.text = route(offered.pickupAddress, offered.dropAddress)
            binding.tvDriveDetail.text = listOf("₹${offered.pricePerSeat} a seat", offered.vehicleNumber)
                .filter { it.isNotBlank() }.joinToString(" · ")
            binding.tvDriveFilled.text = "${(offered.totalSeats - offered.seatsLeft).coerceAtLeast(0)} of ${offered.totalSeats} filled"
        }
        if (booking != null) {
            binding.tvNextClock.text = booking.rideTime.substringBefore(' ')
            binding.tvNextDay.text = booking.rideDate.lowercase(Locale.getDefault())
            binding.tvNextState.text = if (booking.rideStatus == "Ongoing") "Ongoing" else "Confirmed"
            binding.tvNextRoute.text = route(booking.pickupAddress, booking.dropAddress)
            binding.tvNextDetail.text = listOf(UiKit.firstName(booking.driverName), booking.vehicleLabel, "₹${booking.farePerSeat}")
                .filter { it.isNotBlank() }.joinToString(" · ")
        }

        val profile = user
        val needsContact = profile != null && profile.emergencyContactPhone.isNullOrBlank() && profile.emergencyContact.isNullOrBlank()
        val nothingElse = if (driving) request.isEmpty() && offered == null else booking == null
        val recent = History.recent()
        val showContact = needsContact && nothingElse
        UiKit.setVisible(binding.cardContact, showContact)
        UiKit.setVisible(binding.cardRecent, !driving && nothingElse && !showContact && recent.isNotEmpty())
        listOf(binding.tvRecent1, binding.tvRecent2).forEachIndexed { i, view ->
            val search = recent.getOrNull(i)
            UiKit.setVisible(view, search != null)
            if (search != null) {
                view.text = route(search.from.name, search.to.name)
                view.setOnClickListener { openSearch(search.from, search.to) }
            }
        }
        UiKit.setVisible(binding.recentLine, recent.size > 1)
    }

    private fun renderHeader(driving: Boolean) {
        val profile = user
        val isNew = profile != null && profile.ridesCompleted == 0 && profile.ridesOffered == 0
        val hello = if (isNew) "Welcome" else UiKit.greeting()
        binding.tvGreeting.text = "$hello, ${UiKit.firstName(profile?.name.orEmpty())}"

        moveThumb(driving)
        listOf(binding.btnModeRide to !driving, binding.btnModeDrive to driving).forEach { (view, on) ->
            view.setTextColor(getColor(if (on) R.color.text_primary else R.color.text_on_dark))
        }
    }

    private fun moveThumb(driving: Boolean) {
        val thumb = binding.modeThumb
        val track = thumb.parent as View
        val half = (track.width - track.paddingLeft - track.paddingRight) / 2
        if (half <= 0) {
            thumb.post { if (track.width > 0) moveThumb(driving) }
            return
        }
        val target = if (driving) half.toFloat() else 0f
        if (thumb.width != half) {
            thumb.updateLayoutParams { width = half }
            thumb.translationX = target
        } else if (thumb.translationX != target) {
            thumb.animate().translationX(target).setDuration(250).setInterpolator(FastOutSlowInInterpolator()).start()
        }
    }

    private var switching = false

    private fun switchMode(driving: Boolean) {
        if (switching || driving == LocalPrefs.driving) return
        switching = true
        LocalPrefs.driving = driving
        renderHeader(driving)

        val incoming = if (driving) binding.imgHomeDrive else binding.imgHomeRide
        val outgoing = if (driving) binding.imgHomeRide else binding.imgHomeDrive
        incoming.scaleX = 1.04f
        incoming.scaleY = 1.04f
        incoming.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(350).withEndAction { switching = false }.start()
        outgoing.animate().alpha(0f).setDuration(350).start()

        val moving = listOf(binding.tvHeading, binding.homeContent)
        moving.forEach { it.animate().alpha(0f).setDuration(120).start() }
        binding.homeContent.postDelayed({
            render()
            moving.forEach {
                it.translationY = UiKit.dp(this, 8).toFloat()
                it.animate().alpha(1f).translationY(0f).setDuration(220).start()
            }
        }, 120)
    }

    /** Cards fade up one after another. */
    private fun riseIn() {
        val content = binding.homeContent
        for (i in 0 until content.childCount) {
            val card = content.getChildAt(i)
            card.alpha = 0f
            card.translationY = UiKit.dp(this, 14).toFloat()
            card.animate().alpha(1f).translationY(0f).setStartDelay(60L * i).setDuration(260).start()
        }
    }

    /** Up to two places searched often, then campus. */
    private fun renderPlaces() {
        val campus = History.Place("SUAS Campus", BuildConfig.CAMPUS_LAT, BuildConfig.CAMPUS_LNG)
        val places = History.quickPlaces().filter { it.name != campus.name }.take(2) + campus
        listOf(binding.chipPlace1, binding.chipPlace2, binding.chipPlace3).forEachIndexed { i, chip ->
            val place = places.getOrNull(i)
            chip.visibility = if (place == null) View.INVISIBLE else View.VISIBLE
            if (place != null) {
                chip.text = UiKit.shortPlace(place.name)
                chip.setOnClickListener { if (LocalPrefs.driving) openOffer(place) else openSearch(null, place) }
            }
        }
    }

    private fun route(from: String, to: String) = routeText(from, to)

    private fun openSearch(from: History.Place?, to: History.Place?) {
        val intent = Intent(this, SearchRideActivity::class.java)
        from?.let {
            intent.putExtra(SearchRideActivity.EXTRA_FROM_NAME, it.name)
                .putExtra(SearchRideActivity.EXTRA_FROM_LAT, it.lat)
                .putExtra(SearchRideActivity.EXTRA_FROM_LNG, it.lng)
        }
        to?.let {
            intent.putExtra(SearchRideActivity.EXTRA_TO_NAME, it.name)
                .putExtra(SearchRideActivity.EXTRA_TO_LAT, it.lat)
                .putExtra(SearchRideActivity.EXTRA_TO_LNG, it.lng)
        }
        startActivity(intent)
    }

    private fun openOffer(to: History.Place?) {
        val intent = Intent(this, OfferRideActivity::class.java)
        to?.let {
            intent.putExtra(SearchRideActivity.EXTRA_TO_NAME, it.name)
                .putExtra(SearchRideActivity.EXTRA_TO_LAT, it.lat)
                .putExtra(SearchRideActivity.EXTRA_TO_LNG, it.lng)
        }
        startActivity(intent)
    }

    private fun act(call: suspend () -> Result<String>, done: String) {
        binding.btnAccept.isEnabled = false
        binding.btnDecline.isEnabled = false
        lifecycleScope.launch {
            call().fold(
                onSuccess = { message(done, ok = true) },
                onFailure = { this@MainActivity.message(it.message ?: "Something went wrong") },
            )
            binding.btnAccept.isEnabled = true
            binding.btnDecline.isEnabled = true
            load()
        }
    }

    private fun hasLocation() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

    private fun addShadows() = with(binding) {
        val white = getColor(R.color.card_background)
        val soft = 0x14121726 // rgba(18,23,38,.08)
        btnWhere.softShadow(white, 20, 14, 30, 0x3312173C)
        listOf(cardDriving, cardRequest, cardRecent, cardContact, tilePoints, tileSafety).forEach {
            it.softShadow(white, 20, 8, 20, soft)
        }
        listOf(chipPlace1, chipPlace2, chipPlace3).forEach { it.softShadow(white, 14, 8, 20, soft) }
        cardNextRide.softShadow(getColor(R.color.primary_dark_blue), 20, 8, 20, soft)
    }

    private fun setupClickListeners() {
        fun open(screen: Class<*>) = startActivity(Intent(this, screen))
        binding.btnModeRide.setOnClickListener { switchMode(false) }
        binding.btnModeDrive.setOnClickListener { switchMode(true) }
        binding.btnWhere.setOnClickListener { if (LocalPrefs.driving) openOffer(null) else openSearch(null, null) }
        binding.cardNextRide.setOnClickListener { open(MyRidesActivity::class.java) }
        binding.cardDriving.setOnClickListener {
            startActivity(Intent(this, MyRidesActivity::class.java).putExtra(MyRidesActivity.EXTRA_TAB, MyRidesActivity.TAB_OFFERED))
        }
        binding.cardRequest.setOnClickListener { binding.cardDriving.performClick() }
        binding.btnClearRecent.setOnClickListener { History.clearRecent(); render() }
        binding.btnAddContact.setOnClickListener { open(EditProfileActivity::class.java) }
        binding.tilePoints.setOnClickListener { open(LeaderboardActivity::class.java) }
        binding.tileSafety.setOnClickListener { open(EditProfileActivity::class.java) }
        binding.btnSos.setOnClickListener {
            if (hasLocation()) {
                SafetyManager.triggerEmergencySOS(this)
            } else {
                sosPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
    }

    private companion object {
        /** The entrance animation plays once per app start. */
        var firstLoad = true
    }
}
