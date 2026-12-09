package com.example.ridesharingapp

import android.text.TextUtils
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.example.ridesharingapp.databinding.ItemRideHeroBinding
import com.example.ridesharingapp.databinding.ItemRideRowBinding
import com.example.ridesharingapp.network.ModelMapper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.ActivityMyRidesBinding
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Three tabs:
 *  - Booked:   rides I requested as a passenger (cancel, SOS, rate driver)
 *  - Requests: requests other students sent for my rides (accept / decline, rate passenger)
 *  - Offered:  rides I publish (start → complete, or cancel)
 */
class MyRidesActivity : BaseActivity() {

    companion object {
        const val EXTRA_TAB = "extra_tab"
        const val TAB_BOOKED = 0
        const val TAB_REQUESTS = 1
        const val TAB_OFFERED = 2
    }

    private lateinit var binding: ActivityMyRidesBinding
    private var loadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMyRidesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        drawUnderStatusBar()
        binding.topBar.marginBelowStatusBar()
        binding.ivEmpty.loadArt(R.drawable.art_empty_rides)

        binding.btnRefresh.setOnClickListener { load() }
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) = load()
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) = load()
        })

        val startTab = intent.getIntExtra(EXTRA_TAB, TAB_BOOKED).coerceIn(TAB_BOOKED, TAB_OFFERED)
        binding.tabLayout.getTabAt(startTab)?.select()
    }

    override fun onResume() {
        super.onResume()
        navBar(binding.nav, NAV_RIDES)
        load()
    }

    private val currentTab get() = binding.tabLayout.selectedTabPosition

    private fun load() {
        val tab = currentTab
        loadJob?.cancel()
        binding.progress.visibility = View.VISIBLE
        loadJob = lifecycleScope.launch {
            if (tab == TAB_OFFERED) {
                RideSharingRepository.getMyRides().fold(
                    onSuccess = { rides ->
                        // Active rides first, then history
                        val sorted = rides.sortedWith(
                            compareBy<RideResult> { rank(it.status) }
                                .thenBy { if (rank(it.status) == 0) it.departureMillis else -it.departureMillis },
                        )
                        showOffered(sorted)
                        showEmpty(sorted.isEmpty(), tab)
                    },
                    onFailure = { e -> binding.list.removeAllViews(); showEmpty(true, tab); message(e.message ?: "Could not load") },
                )
            } else {
                val result = if (tab == TAB_BOOKED) RideSharingRepository.getMyBookings() else RideSharingRepository.getDriverBookings()
                result.fold(
                    onSuccess = { list ->
                        if (tab == TAB_BOOKED) showBooked(list) else showRequests(list)
                        showEmpty(list.isEmpty(), tab)
                    },
                    onFailure = { e -> binding.list.removeAllViews(); showEmpty(true, tab); message(e.message ?: "Could not load") },
                )
            }
            binding.progress.visibility = View.INVISIBLE
        }
    }

    private fun rank(status: String) = when (status) {
        "Ongoing", "Scheduled" -> 0
        else -> 1
    }

    private fun showEmpty(empty: Boolean, tab: Int) {
        binding.layoutEmpty.visibility = if (empty) View.VISIBLE else View.GONE
        if (!empty) return
        when (tab) {
            TAB_BOOKED -> {
                binding.tvEmptyTitle.text = "No bookings yet"
                binding.tvEmptyBody.text = "Search for a ride going your way and request a seat."
                binding.btnEmptyAction.text = "Find a ride"
                binding.btnEmptyAction.setOnClickListener { startActivity(Intent(this, SearchRideActivity::class.java)) }
            }
            TAB_REQUESTS -> {
                binding.tvEmptyTitle.text = "No requests yet"
                binding.tvEmptyBody.text = "When someone asks to join your ride, it shows up here."
                binding.btnEmptyAction.text = "Offer a ride"
                binding.btnEmptyAction.setOnClickListener { startActivity(Intent(this, OfferRideActivity::class.java)) }
            }
            else -> {
                binding.tvEmptyTitle.text = "You haven't offered a ride"
                binding.tvEmptyBody.text = "Share your empty seats and earn points."
                binding.btnEmptyAction.text = "Offer a ride"
                binding.btnEmptyAction.setOnClickListener { startActivity(Intent(this, OfferRideActivity::class.java)) }
            }
        }
    }

    // ------------------------------------------------------------ lists

    // A ride cancelled by the driver shows as "Cancelled" for the passenger, not "Declined".
    private fun shownStatus(r: BookingRequest) = when {
        r.rideStatus == "Cancelled" && r.status != "Completed" -> "Cancelled"
        r.rideStatus == "Completed" && r.status == "Accepted" -> "Completed"
        r.status == "Accepted" && r.rideStatus == "Ongoing" -> "Ongoing"
        else -> r.status
    }

    private fun showBooked(all: List<BookingRequest>) {
        binding.list.removeAllViews()
        val order = listOf("Ongoing", "Accepted", "Pending")
        val (active, past) = all.partition { shownStatus(it) in order }
        val sorted = active.sortedWith(compareBy({ order.indexOf(shownStatus(it)) }, { it.departureMillis }))
        sorted.firstOrNull()?.let(::bookingHero)
        section("Also coming up", sorted.drop(1)) { r ->
            row(r.departureMillis, r.rideDate, route(r), "${r.rideTime} · ${r.driverName} · ${fare(r)}", pillFor(r)) {
                confirmSheet(
                    title = "${r.rideDate}, ${r.rideTime}",
                    headline = route(r),
                    primary = "View ride",
                    onPrimary = { openRide(r) },
                    secondary = if (shownStatus(r) == "Accepted") "Cancel booking" else if (r.status == "Pending") "Withdraw request" else null,
                    onSecondary = { cancel(r) },
                    destructiveSecondary = true,
                )
            }
        }
        section("Past rides", past) { r -> pastRow(r, r.driverName) }
    }

    private fun showRequests(all: List<BookingRequest>) {
        binding.list.removeAllViews()
        val pending = all.filter { shownStatus(it) == "Pending" }
        val accepted = all.filter { shownStatus(it) in listOf("Accepted", "Ongoing") }
        pending.firstOrNull()?.let(::requestHero)
        section("Waiting", pending.drop(1)) { r ->
            row(r.departureMillis, UiKit.initials(r.passengerName), "${r.passengerName} · ${seats(r)}", TextUtils.concat(route(r), " · ${fare(r)}"), "Review" to R.color.accent_blue) {
                confirmSheet(
                    title = "${r.passengerName} wants ${seats(r)}",
                    headline = route(r),
                    body = "${r.rideDate}, ${r.rideTime} · You get ${fare(r)}",
                    primary = "Accept",
                    onPrimary = { accept(r) },
                    secondary = "Decline",
                    onSecondary = { reject(r) },
                    destructiveSecondary = true,
                )
            }
        }
        section("Accepted", accepted) { r ->
            row(r.departureMillis, UiKit.initials(r.passengerName), "${r.passengerName} · ${seats(r)}", TextUtils.concat(route(r), " · ${fare(r)}"), pillFor(r)) { openRide(r) }
        }
        section("Past requests", all - pending.toSet() - accepted.toSet()) { r -> pastRow(r, r.passengerName) }
    }

    private fun showOffered(rides: List<RideResult>) {
        binding.list.removeAllViews()
        val (active, past) = rides.partition { rank(it.status) == 0 }
        // A ride on the road comes before the next scheduled one
        val ordered = active.sortedBy { if (it.status == "Ongoing") 0 else 1 }
        ordered.firstOrNull()?.let(::offeredHero)
        section("Also coming up", ordered.drop(1)) { ride ->
            val pill = when {
                ride.pendingRequests > 0 && ride.status == "Scheduled" -> UiKit.plural(ride.pendingRequests, "request") to R.color.warning
                ride.status == "Ongoing" -> "Ongoing" to R.color.warning
                else -> "Scheduled" to R.color.accent_blue
            }
            row(ride.departureMillis, ride.date, routeText(ride.pickupAddress, ride.dropAddress), "${ride.time} · ${filled(ride)}", pill) {
                val ongoing = ride.status == "Ongoing"
                confirmSheet(
                    title = "${ride.date}, ${ride.time}",
                    headline = routeText(ride.pickupAddress, ride.dropAddress),
                    primary = if (ongoing) "Complete ride" else "View ride",
                    onPrimary = { if (ongoing) completeRide(ride) else openOffered(ride) },
                    secondary = if (ongoing) null else "Cancel ride",
                    onSecondary = { cancelRide(ride) },
                    destructiveSecondary = true,
                )
            }
        }
        section("Past rides", past) { ride ->
            row(ride.departureMillis, ride.date, routeText(ride.pickupAddress, ride.dropAddress), "${ride.time} · ${filled(ride)}", ride.status to R.color.text_secondary) { openOffered(ride) }
        }
    }

    private fun openOffered(ride: RideResult) =
        startActivity(Intent(this, RideDetailsActivity::class.java).putExtra(SearchRideActivity.EXTRA_RIDE, ride))

    private fun route(r: BookingRequest) = routeText(r.pickupAddress, r.dropAddress)
    private fun seats(r: BookingRequest) = UiKit.plural(r.seatsRequested, "seat")
    private fun code(r: BookingRequest) = "#${r.bookingId.takeLast(6).uppercase()}"
    private fun filled(ride: RideResult) =
        "${(ride.totalSeats - ride.seatsLeft).coerceAtLeast(0)} of ${ride.totalSeats} seats filled · ₹${ride.pricePerSeat} a seat"

    private fun fare(r: BookingRequest): String {
        val total = if (r.farePerSeat > 0) "₹${r.farePerSeat * r.seatsRequested}" else "Free"
        return if (r.farePerSeat in 1 until r.pricePerSeat) "$total (partial trip)" else total
    }

    private fun leaves(millis: Long): String {
        val minutes = ((millis - System.currentTimeMillis()) / 60_000L).toInt()
        return when {
            millis == 0L -> ""
            minutes <= 0 -> "Time to leave"
            minutes >= 48 * 60 -> "Leaves in ${minutes / (24 * 60)} days"
            else -> "Leaves in ${UiKit.duration(minutes)}"
        }
    }

    private fun pillFor(r: BookingRequest) = when (val status = shownStatus(r)) {
        "Pending" -> "Waiting" to R.color.warning
        "Accepted" -> (if (r.viewAsDriver) "Accepted" else "Confirmed") to R.color.success
        "Ongoing" -> "Ongoing" to R.color.warning
        else -> UiKit.statusLabel(status) to R.color.text_secondary
    }

    private fun pastRow(r: BookingRequest, name: String): View {
        val canRate = shownStatus(r) == "Completed" && !r.reviewed
        val pill = if (canRate) "Rate" to R.color.accent_blue else pillFor(r)
        val view = row(r.departureMillis, r.rideDate, route(r), "${r.rideTime} · $name · ${fare(r)}", pill) { openRide(r) }
        if (canRate) {
            view.tvPill.text = "★ Rate"
            view.tvPill.setTextColor(0xFFFFFFFF.toInt())
            (view.tvPill.background as android.graphics.drawable.GradientDrawable).setColor(0xFF1D4ED8.toInt())
            view.tvPill.setOnClickListener { rate(r) }
        }
        return view.root
    }

    private fun <T> section(title: String, items: List<T>, make: (T) -> Any) {
        if (items.isEmpty()) return
        val header = TextView(this).apply {
            text = title
            typeface = ResourcesCompat.getFont(context, R.font.jakarta_800)
            textSize = 14f
            setTextColor(getColor(R.color.text_primary))
            setPadding(0, UiKit.dp(context, 18), 0, 0)
        }
        binding.list.addView(header)
        items.forEach { item ->
            val made = make(item)
            binding.list.addView(if (made is ItemRideRowBinding) made.root else made as View)
        }
    }

    private fun row(millis: Long, fallback: String, title: CharSequence, sub: CharSequence, pill: Pair<String, Int>, onClick: () -> Unit): ItemRideRowBinding {
        val b = ItemRideRowBinding.inflate(layoutInflater, binding.list, false)
        b.tvBlock.text = if (millis > 0L) {
            val text = SimpleDateFormat("d\nMMM", Locale.getDefault()).format(Date(millis)).uppercase()
            val at = text.indexOf('\n')
            android.text.SpannableString(text).apply {
                setSpan(android.text.style.ForegroundColorSpan(0xFF1D4ED8.toInt()), 0, at, 0)
                setSpan(android.text.style.RelativeSizeSpan(1.25f), 0, at, 0)
                setSpan(android.text.style.RelativeSizeSpan(0.75f), at + 1, text.length, 0)
                setSpan(android.text.style.ForegroundColorSpan(0xFF5B6B8F.toInt()), at + 1, text.length, 0)
            }
        } else fallback
        b.tvTitle.text = title
        b.tvSub.text = sub
        val (label, color) = pill
        UiKit.applyPill(b.tvPill, label, color, R.color.background_light)
        b.root.setOnClickListener { onClick() }
        addPressFeedback(b.root)
        return b
    }

    private fun hero(): ItemRideHeroBinding {
        val b = ItemRideHeroBinding.inflate(layoutInflater, binding.list, false)
        binding.list.addView(b.root)
        addPressFeedback(b.root)
        return b
    }

    private fun avatar(view: TextView, name: String, id: String) {
        view.text = UiKit.initials(name)
        view.background = UiKit.circle(ModelMapper.avatarColorFor(id))
    }

    private fun bookingHero(r: BookingRequest) {
        val b = hero()
        val status = shownStatus(r)
        b.ivArt.loadArt(R.drawable.art_card_booked)
        val (label, color) = pillFor(r)
        UiKit.applyPill(b.tvPill, label, color, R.color.card_background)
        b.tvLead.text = if (status == "Ongoing") "On the way" else leaves(r.departureMillis)
        b.tvTime.text = r.rideTime
        b.tvDate.text = r.rideDate
        b.tvRoute.text = route(r)
        avatar(b.tvAvatar, r.driverName, r.driverId)
        b.tvAvatar.background = UiKit.circle(0xFF2B3563.toInt())
        b.tvName.text = r.driverName
        b.tvMeta.text = listOf(r.vehicleLabel, seats(r), fare(r), code(r)).filter { it.isNotBlank() }.joinToString(" · ")
        b.root.setOnClickListener { openRide(r) }
        b.btnPrimary.text = "View ride"
        b.btnPrimary.setOnClickListener { openRide(r) }
        when (status) {
            "Ongoing" -> {
                b.btnSecondary.text = "SOS"
                b.btnSecondary.setBackgroundResource(R.drawable.rh_btn_red)
                b.btnSecondary.setOnClickListener { SafetyManager.triggerEmergencySOS(this, r.toSos()) }
            }
            else -> {
                b.btnSecondary.text = if (status == "Pending") "Withdraw" else "Cancel booking"
                b.btnSecondary.setOnClickListener { cancel(r) }
            }
        }
    }

    private fun requestHero(r: BookingRequest) {
        val b = hero()
        b.artBox.visibility = View.GONE
        b.root.setPadding(0, UiKit.dp(this, 20), 0, UiKit.dp(this, 12))
        b.tvAvatar.visibility = View.GONE
        b.tvDate.visibility = View.GONE
        b.tvAvatarBig.visibility = View.VISIBLE
        b.tvAvatarBig.setBackgroundResource(R.drawable.rh_avatar_halo)
        b.tvAvatarBig.text = UiKit.initials(r.passengerName)
        b.tvLead.visibility = View.GONE
        b.tvTime.text = "${r.passengerName} wants ${seats(r)}"
        b.tvTime.textSize = 20f
        b.tvTime.gravity = Gravity.CENTER
        b.tvRoute.gravity = Gravity.CENTER
        b.tvRoute.setTextColor(0xFFA9B4D6.toInt())
        b.tvRoute.textSize = 12f
        b.tvRoute.text = TextUtils.concat(route(r), " · ${r.rideDate}, ${r.rideTime}")
        b.tvName.text = "You get ${fare(r)}"
        b.tvName.setTextColor(0xFF5EE6A8.toInt())
        b.tvCode.visibility = View.VISIBLE
        b.tvCode.text = code(r)
        val extra = listOfNotNull(
            r.passengerRating.takeIf { it > 0f }?.let { "Rated ${UiKit.rating(it)}" },
            r.rideSeatsLeft?.let { "${UiKit.plural(it, "seat")} still free" },
        ).joinToString(" · ")
        if (extra.isEmpty()) b.tvMeta.visibility = View.GONE else b.tvMeta.text = extra
        b.root.setOnClickListener { openRide(r) }
        b.btnSecondary.text = "Decline"
        b.btnSecondary.setOnClickListener { reject(r) }
        b.btnPrimary.text = "Accept"
        b.btnPrimary.setOnClickListener { accept(r) }
    }

    private fun offeredHero(ride: RideResult) {
        val b = hero()
        val me = RideRepository.currentUser
        val ongoing = ride.status == "Ongoing"
        b.ivArt.loadArt(R.drawable.art_card_offered)
        val requests = ride.pendingRequests > 0 && !ongoing
        UiKit.applyPill(
            b.tvPill,
            if (requests) UiKit.plural(ride.pendingRequests, "request") else ride.status,
            if (requests || ongoing) R.color.warning else R.color.accent_blue,
            R.color.card_background,
        )
        if (requests) b.tvPill.setOnClickListener { binding.tabLayout.getTabAt(TAB_REQUESTS)?.select() }
        b.tvLead.text = if (ongoing) "On the way" else leaves(ride.departureMillis)
        b.tvTime.text = ride.time
        b.tvDate.text = ride.date
        b.tvRoute.text = routeText(ride.pickupAddress, ride.dropAddress)
        avatar(b.tvAvatar, me.name, me.userId)
        b.tvAvatar.background = UiKit.circle(0xFF2B3563.toInt())
        b.tvName.text = listOf(ride.vehicleType, ride.vehicleNumber).filter { it.isNotBlank() }.joinToString(" · ")
        b.tvMeta.text = filled(ride)
        b.root.setOnClickListener { openOffered(ride) }
        if (ongoing) {
            b.btnSecondary.visibility = View.GONE
            (b.btnPrimary.layoutParams as ViewGroup.MarginLayoutParams).marginStart = 0
            b.btnPrimary.text = "Complete ride"
            b.btnPrimary.setOnClickListener { completeRide(ride) }
        } else {
            b.btnSecondary.text = "Cancel ride"
            b.btnSecondary.setOnClickListener { cancelRide(ride) }
            // The server only allows starting within 1 hour of departure.
            val minsToStart = ((ride.departureMillis - 60 * 60_000L - System.currentTimeMillis()) / 60_000L).toInt()
            val canStart = ride.departureMillis == 0L || minsToStart <= 0
            b.btnPrimary.isEnabled = canStart
            b.btnPrimary.text = if (canStart) "Start ride" else "Start in ${UiKit.duration(minsToStart)}"
            if (!canStart) {
                b.btnPrimary.setBackgroundResource(R.drawable.rh_btn_dim)
                b.btnPrimary.setTextColor(getColor(R.color.text_secondary))
            }
            b.btnPrimary.setOnClickListener { startRide(ride) }
        }
    }

    // ------------------------------------------------------------ actions

    private fun runAction(call: suspend () -> Result<String>, fallback: String) {
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            call().fold(
                onSuccess = { msg -> message(msg.ifBlank { fallback }, ok = true) },
                onFailure = { e -> message(e.message ?: "Something went wrong") },
            )
            load()
        }
    }

    private fun confirm(title: String, body: String, positive: String, danger: Boolean = false, action: () -> Unit) =
        confirmSheet(title = title, body = body, primary = positive, onPrimary = action, secondary = "Back", danger = danger)

    private fun accept(req: BookingRequest) =
        runAction({ RideSharingRepository.acceptBooking(req.bookingId) }, "Booking accepted")

    private fun reject(req: BookingRequest) =
        confirm("Decline request?", "${req.passengerName} will be told it was declined.", "Decline", danger = true) {
            runAction({ RideSharingRepository.rejectBooking(req.bookingId) }, "Request declined")
        }

    private fun cancel(req: BookingRequest) {
        val accepted = req.status == "Accepted"
        confirmSheet(
            title = if (accepted) "Give up your seat?" else "Withdraw request?",
            headline = TextUtils.concat(
                android.text.SpannableString("${req.rideDate}, ${req.rideTime}\n").apply {
                    setSpan(android.text.style.RelativeSizeSpan(0.72f), 0, length, 0)
                    setSpan(android.text.style.ForegroundColorSpan(0xFF6B7390.toInt()), 0, length, 0)
                },
                route(req),
            ),
            body = "With ${req.driverName} · ${fare(req)}",
            boxed = true,
            primary = if (accepted) "Keep my seat" else "Keep request",
            secondary = if (accepted) "Cancel booking" else "Withdraw request",
            onSecondary = { runAction({ RideSharingRepository.cancelBooking(req.bookingId) }, "Booking cancelled") },
            destructiveSecondary = true,
        )
    }

    private fun rate(req: BookingRequest) {
        if (req.reviewTargetId.isBlank()) {
            message("Can't rate this ride right now")
            return
        }
        RatingDialog.show(this, req.rideId, req.reviewTargetId, req.reviewTargetName, req.viewAsDriver, req.dropAddress) { load() }
    }

    private fun openRide(req: BookingRequest) {
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            RideSharingRepository.getRideDetails(req.rideId).fold(
                onSuccess = { ride -> openOffered(ride) },
                onFailure = { e -> message(e.message ?: "Could not load") },
            )
            binding.progress.visibility = View.INVISIBLE
        }
    }

    private fun startRide(ride: RideResult) {
        val booked = (ride.totalSeats - ride.seatsLeft).coerceAtLeast(0)
        confirm(
            "Start this ride?",
            "${UiKit.plural(booked, "seat")} booked. Requests you haven't accepted will be declined.",
            "Start ride",
        ) { runAction({ RideSharingRepository.startRide(ride.rideId) }, "Ride started") }
    }

    private fun completeRide(ride: RideResult) =
        confirm("Complete ride?", "Mark the trip as finished. You and your riders earn reward points.", "Complete ride") {
            runAction({ RideSharingRepository.completeRide(ride.rideId) }, "Ride completed")
        }

    private fun cancelRide(ride: RideResult) =
        confirm("Cancel this ride?", "All requests and bookings on it will be declined. This can't be undone.", "Cancel ride", danger = true) {
            runAction({ RideSharingRepository.cancelRide(ride.rideId) }, "Ride cancelled")
        }
}
