package com.example.ridesharingapp

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.ActivityRideDetailsBinding
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Ride details: driver, route, how the ride fits the passenger's own trip, seat picker
 * and the request / cancel action. Also reachable for drivers (read-only "hosting" view).
 */
class RideDetailsActivity : BaseActivity(), OnMapReadyCallback {

    private lateinit var binding: ActivityRideDetailsBinding
    private var ride: RideResult? = null
    private var trip: PassengerTrip? = null
    private var googleMap: GoogleMap? = null
    private var seats = 1
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawUnderStatusBar()
        binding = ActivityRideDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.topBar.marginBelowStatusBar()
        binding.onRide.onTop.marginBelowStatusBar()
        binding.onRide.onBack.setOnClickListener { finish() }
        binding.onRide.onSos.setOnClickListener { SafetyManager.triggerEmergencySOS(this, ride?.toSos()) }
        binding.onRide.onShare.setOnClickListener { ride?.let { UiKit.shareText(this, UiKit.shareRideText(it), "Share trip details") } }
        binding.btnBack.setOnClickListener { finish() }
        // Keep the route in view above the sheet
        binding.sheet.addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) {
                googleMap?.setPadding(0, binding.topBar.bottom, 0, v.height)
                drawMap(fitCamera = true)
            }
        }

        ride = parcelable(SearchRideActivity.EXTRA_RIDE)
        trip = parcelable(SearchRideActivity.EXTRA_TRIP)

        val initial = ride
        if (initial == null) {
            message("Ride details not found")
            finish()
            return
        }
        seats = (trip?.seats ?: 1).coerceAtLeast(1)

        setupActions()
        bindRide(initial)

        (supportFragmentManager.findFragmentById(R.id.mapDetail) as? SupportMapFragment)?.getMapAsync(this)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private inline fun <reified T : android.os.Parcelable> parcelable(key: String): T? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, T::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(key)
        }

    /** Pull fresh seats / status / my booking from the server, keeping the search match info. */
    private fun refresh() {
        val current = ride ?: return
        lifecycleScope.launch {
            RideSharingRepository.getRideDetails(current.rideId).onSuccess { fresh ->
                val merged = fresh.copy(
                    match = current.match,
                    estimatedFare = if (current.match != null) current.estimatedFare else fresh.pricePerSeat,
                    avatarColor = current.avatarColor,
                    driverGender = current.driverGender.takeIf { fresh.driverGender == "Any" } ?: fresh.driverGender,
                )
                ride = merged
                bindRide(merged)
                drawMap(fitCamera = false)
            }
        }
    }

    private fun isMine(r: RideResult) = r.isDriver || (r.driverId.isNotBlank() && r.driverId == RideRepository.currentUserId)

    private fun setupActions() {
        binding.btnSeatMinus.setOnClickListener { changeSeats(-1) }
        binding.btnSeatPlus.setOnClickListener { changeSeats(+1) }
        binding.btnShare.setOnClickListener { ride?.let { UiKit.shareText(this, UiKit.shareRideText(it), "Share trip details") } }
        binding.btnSOS.setOnClickListener { SafetyManager.triggerEmergencySOS(this, ride?.toSos()) }
        binding.btnRequestRide.setOnClickListener { onPrimaryAction() }
        binding.btnCancelBooking.setOnClickListener { ride?.let { confirmCancel(it) } }
    }

    private fun changeSeats(delta: Int) {
        val max = (ride?.seatsLeft ?: 1).coerceIn(1, 8)
        seats = (seats + delta).coerceIn(1, max)
        binding.tvSeatCount.text = UiKit.plural(seats, "seat")
        ride?.let { bindPrice(it) }
    }

    private fun bindPrice(r: RideResult) {
        val perSeat = if (r.match != null) r.estimatedFare else r.pricePerSeat
        binding.tvPrice.text = "₹${perSeat * seats}"
        binding.tvPriceNote.text = when {
            seats > 1 -> "₹$perSeat × $seats seats"
            r.match != null && r.estimatedFare < r.pricePerSeat -> "your fare (full route ₹${r.pricePerSeat})"
            else -> "per seat"
        }
    }

    private fun bindRide(r: RideResult) {
        val mine = isMine(r)

        binding.tvAvatar.text = UiKit.initials(r.driverName)
        binding.tvAvatar.background = UiKit.circle(0xFFEAF0FF.toInt())
        binding.tvDriverName.text = if (mine) "${r.driverName} (you)" else r.driverName
        UiKit.setVisible(binding.imgVerified, r.driverVerified)
        binding.tvRating.text = "★ ${UiKit.rating(r.driverRating)} · Level ${r.driverLevel}"
        binding.tvTime.text = r.time
        binding.tvDate.text = r.date
        binding.tvPickup.text = r.pickupAddress
        binding.tvDrop.text = r.dropAddress
        val away = r.match?.pickupDistanceKm
        binding.tvPickupNote.text = if (away != null && away >= 0.1) "Pickup · ${UiKit.km(away)} from you" else "Pickup"
        val info = listOfNotNull(
            r.routeKm?.let { String.format(Locale.getDefault(), "%.1f km", it) },
            r.routeDurationMin?.let { "~${it.toInt().coerceAtLeast(1)} min" },
        ).joinToString(" · ")
        binding.tvTripInfo.text = info
        UiKit.setVisible(binding.tvTripInfo, info.isNotEmpty())
        binding.tvVehicleType.text = r.vehicleType
        binding.tvVehicle.text = r.vehicleNumber.ifBlank { if (r.vehicleType.isBlank()) "Vehicle details not added" else "Number plate not added" }
        val full = r.seatsLeft <= 0
        binding.tvSeatsLeft.text = if (full) "Full" else "${r.seatsLeft} of ${r.totalSeats} seats left"
        binding.tvSeatsLeft.setBackgroundResource(if (full) R.drawable.rh_pill_red else R.drawable.rh_green_pill)
        binding.tvSeatsLeft.setTextColor(getColor(if (full) R.color.danger else R.color.success))
        binding.tvPassengers.text = "On board: ${r.passengerNames.joinToString(", ")}"
        UiKit.setVisible(binding.tvPassengers, r.passengerNames.isNotEmpty())

        bindMatch(r)
        if (seats > r.seatsLeft) seats = r.seatsLeft.coerceAtLeast(1)
        binding.tvSeatCount.text = UiKit.plural(seats, "seat")
        bindPrice(r)
        bindStatusAndAction(r, mine)
        bindOnRide(r, mine)
    }

    private fun bindOnRide(r: RideResult, mine: Boolean) {
        val on = !mine && r.status == "Ongoing" && r.myBookingStatus == "Accepted"
        UiKit.setVisible(binding.onRide.root, on)
        UiKit.setVisible(binding.sheet, !on)
        UiKit.setVisible(binding.topBar, !on)
        if (!on) return
        val to = trip?.dropAddress?.takeIf { it.isNotBlank() } ?: r.dropAddress
        val perSeat = if (r.match != null) r.estimatedFare else r.pricePerSeat
        val arrival = r.routeDurationMin?.let { r.departureMillis + (it * 60_000).toLong() }
            ?.takeIf { r.departureMillis > 0 && it > System.currentTimeMillis() }
        with(binding.onRide) {
            onDestination.text = UiKit.shortPlace(to)
            onReach.text = arrival?.let { "Reach by about " + java.text.SimpleDateFormat("h:mm a", Locale.getDefault()).format(java.util.Date(it)) }.orEmpty()
            UiKit.setVisible(onReach, arrival != null)
            onAvatar.text = UiKit.initials(r.driverName)
            onAvatar.background = UiKit.circle(0xFFEAF0FF.toInt())
            onDriver.text = r.driverName
            onVehicle.text = "★ ${UiKit.rating(r.driverRating)} · ${r.vehicleType}"
            onPrice.text = "₹${perSeat * r.myBookingSeats.coerceAtLeast(1)}"
            onPlate.text = r.vehicleNumber.ifBlank { "Not added" }
        }
    }

    private fun bindMatch(r: RideResult) {
        val m = r.match
        if (m == null) {
            UiKit.setVisible(binding.cardMatch, false)
            return
        }
        UiKit.setVisible(binding.cardMatch, true)
        binding.tvMatchTitle.text = if (m.isExact) "Same start and destination as you" else "This driver passes along your route"
        binding.tvMatchDetail.text = buildString {
            append(if (m.pickupDistanceKm < 0.1) "• Picks you up right on the route" else "• Meet the driver ${UiKit.km(m.pickupDistanceKm)} from your pickup")
            append('\n')
            append(if (m.dropDistanceKm < 0.1) "• Drops you right at your destination" else "• Dropped ${UiKit.km(m.dropDistanceKm)} from your destination")
            if (!m.isExact && m.routeKm > 0) {
                append('\n')
                append(String.format(Locale.getDefault(), "• You ride %.1f km of their %.1f km trip", m.passengerTripKm, m.routeKm))
            }
            m.pickupEtaMin?.let { eta ->
                if (r.departureMillis > 0) {
                    val at = java.text.SimpleDateFormat("hh:mm a", Locale.getDefault()).format(java.util.Date(r.departureMillis + eta * 60_000L))
                    append('\n')
                    append("• Driver reaches your pickup around $at")
                }
            }
            if (!m.roadRoute) {
                append('\n')
                append("• Road route unavailable, so distances are straight-line estimates")
            }
            if (m.detourKm >= 0.3 && !m.roadRoute) {
                append('\n')
                append("• Adds about ${UiKit.km(m.detourKm)} to the driver's trip")
            }
        }
    }

    private fun bindStatusAndAction(r: RideResult, mine: Boolean) {
        val btn = binding.btnRequestRide
        val driver = UiKit.firstName(r.driverName.ifBlank { "the driver" })
        var canPickSeats = false
        var showPrice = true
        var confirmed = false
        var waiting = false
        btn.isEnabled = !busy
        binding.tvNote.text = ""
        UiKit.setVisible(binding.tvDriverStatus, false)

        when {
            mine -> {
                val hosting = if (r.status == "Scheduled") "You’re hosting this ride" else "You’re hosting this ride · ${UiKit.statusLabel(r.status)}"
                showStatus(hosting, R.color.accent_blue, R.drawable.rh_banner_blue)
                showPrice = false
                btn.text = if (r.pendingRequests > 0) "Review ${UiKit.plural(r.pendingRequests, "request")}" else "Manage in My Rides"
                styleButton(R.drawable.bg_search_button, R.color.text_on_dark)
            }
            r.status != "Scheduled" -> {
                showStatus("Ride ${UiKit.statusLabel(r.status).lowercase(Locale.getDefault())}", R.color.accent_blue, R.drawable.rh_banner_blue)
                val open = r.myBookingStatus == "Accepted" || r.myBookingStatus == "Completed"
                btn.text = if (open) "View in My Rides" else "Not accepting requests"
                btn.isEnabled = open
                if (open) styleButton(R.drawable.bg_search_button, R.color.text_on_dark)
                else styleButton(R.drawable.rh_disabled, R.color.text_secondary)
            }
            r.myBookingStatus == "Pending" -> {
                waiting = true
                binding.tvWaiting.text = "Waiting for $driver to accept"
                btn.text = "Cancel request"
                styleButton(0, R.color.danger)
            }
            r.myBookingStatus == "Accepted" -> {
                confirmed = true
                showPrice = false
                bindTicket(r)
                btn.text = "Done"
                styleButton(R.drawable.bg_search_button, R.color.text_on_dark)
            }
            r.seatsLeft <= 0 -> {
                showStatus(if (r.myBookingStatus == "Rejected") "Your request was declined" else "All seats are taken", R.color.danger, R.drawable.rh_banner_red)
                showPrice = false
                btn.text = "Ride is full"
                btn.isEnabled = false
                styleButton(R.drawable.rh_disabled, R.color.text_secondary)
            }
            else -> {
                val declined = r.myBookingStatus == "Rejected"
                if (declined) showStatus("Your last request was declined", R.color.danger, R.drawable.rh_banner_red)
                canPickSeats = true
                btn.text = when {
                    declined -> "Request again"
                    seats > 1 -> "Request $seats seats"
                    else -> "Request seat"
                }
                styleButton(R.drawable.bg_search_button, R.color.text_on_dark)
                binding.tvNote.text = "$driver accepts first. You pay $driver directly."
            }
        }
        if (waiting) binding.tvPriceNote.text = "${UiKit.plural(r.myBookingSeats.coerceAtLeast(1), "seat")} requested"
        if (waiting) {
            val perSeat = if (r.match != null) r.estimatedFare else r.pricePerSeat
            binding.tvPrice.text = "₹${perSeat * r.myBookingSeats.coerceAtLeast(1)}"
        }
        UiKit.setVisible(binding.layoutRide, !confirmed)
        UiKit.setVisible(binding.divider, !confirmed)
        UiKit.setVisible(binding.layoutConfirmed, confirmed)
        UiKit.setVisible(binding.btnCancelBooking, confirmed)
        UiKit.setVisible(binding.btnReached, r.status == "Completed")
        binding.btnReached.setOnClickListener { UiKit.shareText(this, UiKit.reachedText(r.dropAddress), "Share") }
        UiKit.setVisible(binding.layoutWaiting, waiting)
        UiKit.setVisible(binding.layoutPrice, showPrice)
        UiKit.setVisible(binding.layoutSeatPicker, canPickSeats && r.seatsLeft > 1)
        UiKit.setVisible(binding.tvNote, binding.tvNote.text.isNotEmpty())
    }

    private fun bindTicket(r: RideResult) {
        val booked = r.myBookingSeats.coerceAtLeast(1)
        val perSeat = if (r.match != null) r.estimatedFare else r.pricePerSeat
        binding.tvConfirmedBy.text = "${UiKit.firstName(r.driverName)} accepted your request · ${UiKit.plural(booked, "seat")}"
        binding.tvTicketTime.text = r.time
        binding.tvTicketDate.text = r.date
        val from = trip?.pickupAddress?.takeIf { it.isNotBlank() } ?: r.pickupAddress
        val to = trip?.dropAddress?.takeIf { it.isNotBlank() } ?: r.dropAddress
        binding.tvTicketRoute.text = routeText(from, to)
        binding.tvTicketDriver.text = UiKit.firstName(r.driverName)
        binding.tvTicketPlate.text = r.vehicleNumber.ifBlank { "Not added" }
        binding.tvTicketFare.text = "₹${perSeat * booked}"
    }

    private fun styleButton(background: Int, textColor: Int) {
        val btn = binding.btnRequestRide
        btn.setBackgroundResource(background)
        btn.setTextColor(getColor(textColor))
        btn.elevation = if (background == R.drawable.bg_search_button) UiKit.dp(this, 6).toFloat() else 0f
    }

    private fun showStatus(text: String, fg: Int, background: Int) {
        binding.tvDriverStatus.text = text
        binding.tvDriverStatus.setTextColor(getColor(fg))
        binding.tvDriverStatus.setBackgroundResource(background)
        UiKit.setVisible(binding.tvDriverStatus, true)
    }

    private fun onPrimaryAction() {
        val r = ride ?: return
        when {
            isMine(r) || r.status != "Scheduled" -> {
                startActivity(
                    Intent(this, MyRidesActivity::class.java)
                        .putExtra(MyRidesActivity.EXTRA_TAB, if (isMine(r)) MyRidesActivity.TAB_OFFERED else MyRidesActivity.TAB_BOOKED),
                )
            }
            r.myBookingStatus == "Accepted" -> finish()
            r.myBookingStatus == "Pending" -> confirmCancel(r)
            else -> confirmRequest(r)
        }
    }

    private fun confirmRequest(r: RideResult) {
        val perSeat = if (r.match != null) r.estimatedFare else r.pricePerSeat
        val pickup = trip?.pickupAddress?.takeIf { it.isNotBlank() } ?: r.pickupAddress
        val drop = trip?.dropAddress?.takeIf { it.isNotBlank() } ?: r.dropAddress
        confirmSheet(
            title = "Request ${UiKit.plural(seats, "seat")}?",
            headline = routeText(pickup, drop),
            body = "${r.date}, ${r.time}",
            amount = "₹${perSeat * seats}",
            amountNote = "Pay ${r.driverName.ifBlank { "the driver" }} directly",
            primary = "Send request",
            onPrimary = { sendRequest(r, pickup, drop) },
            secondary = "Not now",
        )
    }

    private fun sendRequest(r: RideResult, pickup: String, drop: String) {
        setBusy(true)
        lifecycleScope.launch {
            val result = RideSharingRepository.requestBooking(r.rideId, pickup, drop, seats, trip)
            setBusy(false)
            result.fold(
                onSuccess = {
                    confirmSheet(
                        title = "Request sent",
                        body = "${r.driverName.ifBlank { "The driver" }} will review your request. You'll see the status in My Rides.",
                        primary = "OK",
                    )
                    refresh()
                },
                onFailure = { e -> toast(e.message ?: "Booking failed") },
            )
        }
    }

    private fun confirmCancel(r: RideResult) {
        val bookingId = r.myBookingId ?: run {
            toast("Open My Rides to manage this booking")
            return
        }
        val accepted = r.myBookingStatus == "Accepted"
        confirmSheet(
            title = if (accepted) "Cancel your booking?" else "Withdraw request?",
            body = "Your seat will be released for other students.",
            primary = "Keep it",
            secondary = if (accepted) "Cancel booking" else "Withdraw",
            destructiveSecondary = true,
            onSecondary = {
                setBusy(true)
                lifecycleScope.launch {
                    val res = RideSharingRepository.cancelBooking(bookingId)
                    setBusy(false)
                    res.fold(
                        onSuccess = { message("Booking cancelled", ok = true); refresh() },
                        onFailure = { e -> toast(e.message ?: "Could not cancel") },
                    )
                }
            },
        )
    }

    private fun setBusy(value: Boolean) {
        busy = value
        binding.btnRequestRide.isEnabled = !value
        UiKit.setVisible(binding.progressDetails, value)
    }

    private fun toast(msg: String) = message(msg)

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        map.uiSettings.isMapToolbarEnabled = false
        map.setPadding(0, binding.topBar.bottom, 0, binding.sheet.height)
        drawMap(fitCamera = true)
    }

    private var drawnPolyline: String? = "__none__"

    /** Draw the driver's road route (or a straight line), the passenger's points and their stretch. */
    private fun drawMap(fitCamera: Boolean) {
        val map = googleMap ?: return
        val r = ride ?: return
        if (!fitCamera && drawnPolyline == r.routePolyline) return // nothing new to draw
        drawnPolyline = r.routePolyline
        map.clear()

        val start = LatLng(r.pickupLat, r.pickupLng)
        val end = LatLng(r.dropLat, r.dropLng)
        val road = Polyline.decode(r.routePolyline).takeIf { it.size >= 2 }
        val route = road ?: listOf(start, end)
        val bounds = LatLngBounds.Builder()
        route.forEach { bounds.include(it) }

        map.addMarker(MarkerOptions().position(start).title("Driver starts").snippet(r.pickupAddress)
            .icon(marker(R.drawable.rh_mk_start)).anchor(0.5f, 0.5f))
        map.addMarker(MarkerOptions().position(end).title("Driver ends").snippet(r.dropAddress)
            .icon(marker(R.drawable.rh_mk_end)).anchor(0.5f, 0.5f))
        map.addPolyline(
            PolylineOptions().addAll(route).width(12f).color(getColor(R.color.accent_blue)).geodesic(road == null)
                .apply { if (road == null) pattern(listOf(Dash(30f), Gap(16f))) },
        )

        trip?.let { t ->
            val myPickup = LatLng(t.pickupLat, t.pickupLng)
            val myDrop = LatLng(t.dropLat, t.dropLng)
            bounds.include(myPickup).include(myDrop)
            map.addMarker(MarkerOptions().position(myPickup).title("Your pickup").snippet(t.pickupAddress)
                .icon(marker(R.drawable.rh_mk_you)).anchor(0.5f, 0.5f))
            map.addMarker(MarkerOptions().position(myDrop).title("Your destination").snippet(t.dropAddress)
                .icon(marker(R.drawable.rh_mk_end)).anchor(0.5f, 0.5f))
            r.match?.let { m ->
                val stretch = Polyline.slice(route, m.pickupFraction, m.dropFraction)
                val pOnRoute = stretch.firstOrNull() ?: pointAlong(start, end, m.pickupFraction)
                val dOnRoute = stretch.lastOrNull() ?: pointAlong(start, end, m.dropFraction)
                val dash = listOf(Dash(20f), Gap(14f))
                map.addPolyline(PolylineOptions().add(myPickup, pOnRoute).width(6f).color(Color.DKGRAY).pattern(dash))
                map.addPolyline(PolylineOptions().add(dOnRoute, myDrop).width(6f).color(Color.DKGRAY).pattern(dash))
                if (stretch.size >= 2) {
                    map.addPolyline(PolylineOptions().addAll(stretch).width(16f).color(getColor(R.color.success)).zIndex(1f))
                }
            }
        }

        if (fitCamera) {
            binding.root.post {
                try {
                    map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), UiKit.dp(this, 56)))
                } catch (_: Exception) {
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(start, 13f))
                }
            }
        }
    }

    private fun pointAlong(a: LatLng, b: LatLng, f: Double): LatLng {
        val t = f.coerceIn(0.0, 1.0)
        return LatLng(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)
    }
}
