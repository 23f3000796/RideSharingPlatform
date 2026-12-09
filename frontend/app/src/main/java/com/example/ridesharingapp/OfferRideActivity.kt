package com.example.ridesharingapp

import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.ridesharingapp.databinding.SheetPriceBinding
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.location.Location
import android.os.Bundle
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.ridesharingapp.databinding.ActivityOfferRideBinding
import com.example.ridesharingapp.network.ModelMapper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

class OfferRideActivity : BaseActivity() {

    companion object {
        private val VEHICLES = listOf("Scooter", "Bike", "Auto", "Hatchback", "Sedan", "SUV", "CUV")

        /** Passenger seats a vehicle can realistically carry (driver excluded). */
        fun seatCapacity(vehicle: String) = when (vehicle) {
            "Scooter", "Bike" -> 1
            "Auto" -> 3
            "Hatchback", "Sedan" -> 4
            "SUV", "CUV" -> 6
            else -> 6
        }

        /** Approx. running cost per km (fuel + wear) used for fair cost sharing. */
        fun costPerKm(vehicle: String) = when (vehicle) {
            "Scooter", "Bike" -> 3.0
            "Auto" -> 6.0
            "Hatchback" -> 7.0
            "Sedan" -> 8.0
            "SUV", "CUV" -> 10.0
            else -> 7.0
        }

        private const val BASE_FARE = 10.0
        private const val MIN_FARE = 10
        private const val MIN_LEAD_MINUTES = 10
        private const val MAX_PRICE = 2000
    }

    private lateinit var binding: ActivityOfferRideBinding
    private val viewModel: OfferRideViewModel by viewModels()

    private var selectedSeats = 1
    private var selectedVehicle = ""
    private var selectedDate = ""
    private var selectedTime = ""

    private var pickupLat: Double? = null
    private var pickupLng: Double? = null
    private var dropLat: Double? = null
    private var dropLng: Double? = null
    private var pickupAddress = ""
    private var dropAddress = ""
    private var tripKm = 0.0
    private var tripMinutes: Double? = null
    private var roadDistance = false
    private var previewJob: kotlinx.coroutines.Job? = null

    private var suggestedPrice = 0
    private var customPrice: Int? = null
    private val price get() = customPrice ?: suggestedPrice

    private var step = 0
    private var tripCost = 0.0
    private lateinit var vehicleCards: List<TextView>

    private lateinit var pickupMapLauncher: ActivityResultLauncher<Intent>
    private lateinit var dropMapLauncher: ActivityResultLauncher<Intent>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOfferRideBinding.inflate(layoutInflater)
        setContentView(binding.root)

        drawUnderStatusBar()
        binding.topBar.marginBelowStatusBar()
        setupMapLaunchers()
        setupUI()
        observeViewModel()
        binding.etVehicleNumber.setText(RideRepository.currentUser.vehicleNumber.orEmpty())
        onBackPressedDispatcher.addCallback(this) { if (step > 0) showStep(step - 1) else finish() }

        intent.getStringExtra(SearchRideActivity.EXTRA_FROM_NAME)?.let { name ->
            pickupLat = intent.getDoubleExtra(SearchRideActivity.EXTRA_FROM_LAT, 0.0)
            pickupLng = intent.getDoubleExtra(SearchRideActivity.EXTRA_FROM_LNG, 0.0)
            pickupAddress = name
            binding.tvPickup.text = name
            binding.tvPickup.setTextColor(getColor(R.color.text_primary))
        }
        // Destination picked on the home or search screen
        intent.getStringExtra(SearchRideActivity.EXTRA_TO_NAME)?.let { name ->
            dropLat = intent.getDoubleExtra(SearchRideActivity.EXTRA_TO_LAT, 0.0)
            dropLng = intent.getDoubleExtra(SearchRideActivity.EXTRA_TO_LNG, 0.0)
            dropAddress = name
            binding.tvDrop.text = name
            binding.tvDrop.setTextColor(getColor(R.color.text_primary))
        }
    }

    private fun setupUI() {
        vehicleCards = VEHICLES.mapIndexed { i, name -> vehicleCard(name).also { binding.layoutVehicles.addView(it); it.setOnClickListener { chooseVehicle(i) } } }
        addPressFeedback(binding.layoutVehicles)
        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        setupLocationPickers()
        binding.layoutDate.setOnClickListener { showDatePicker() }
        binding.layoutTime.setOnClickListener { showTimePicker() }
        binding.btnChangePlate.setOnClickListener {
            binding.etVehicleNumber.requestFocus()
            binding.etVehicleNumber.setSelection(binding.etVehicleNumber.length())
            WindowCompat.getInsetsController(window, binding.etVehicleNumber).show(WindowInsetsCompat.Type.ime())
        }
        binding.cardPrice.setOnClickListener { editPrice() }
        binding.btnPriceDown.setOnClickListener { customPrice = (price - 1).coerceAtLeast(0); renderPrice() }
        binding.btnPriceUp.setOnClickListener { customPrice = (price + 1).coerceAtMost(MAX_PRICE); renderPrice() }
        binding.btnNext.setOnClickListener {
            val problem = when (step) {
                0 -> tripProblem()
                1 -> if (selectedVehicle.isEmpty()) getString(R.string.validate_vehicle) else null
                else -> null
            }
            when {
                problem != null -> message(problem)
                step < 3 -> showStep(step + 1)
                else -> publish()
            }
        }
        showStep(0)
    }

    private fun vehicleCard(name: String) = TextView(this).apply {
        text = name
        gravity = Gravity.CENTER
        includeFontPadding = false
        typeface = ResourcesCompat.getFont(context, R.font.jakarta_800)
        textSize = 11f
        setTextColor(getColor(R.color.text_primary))
        setBackgroundResource(R.drawable.rh_thumb)
        val pad = UiKit.dp(context, 8)
        setPadding(pad, pad, pad, pad)
        layoutParams = LinearLayout.LayoutParams(UiKit.dp(context, 76), UiKit.dp(context, 76)).apply { marginEnd = pad }
        val w = UiKit.dp(context, 60)
        val h = UiKit.dp(context, 42)
        val icon = BitmapFactory.decodeResource(resources, vehicleArt(name), BitmapFactory.Options().apply { inSampleSize = 4 })
        val scale = minOf(w.toFloat() / icon.width, h.toFloat() / icon.height)
        val drawable = BitmapDrawable(resources, icon)
        drawable.setBounds(0, 0, (icon.width * scale).toInt(), (icon.height * scale).toInt())
        setCompoundDrawables(null, drawable, null, null)
    }

    private fun vehicleArt(name: String) = when (name) {
        "Scooter" -> R.drawable.art_v_scooter
        "Bike" -> R.drawable.art_v_bike
        "Auto" -> R.drawable.art_v_auto
        "Hatchback" -> R.drawable.art_v_hatchback
        "Sedan" -> R.drawable.art_v_sedan
        "CUV" -> R.drawable.art_v_cuv
        else -> R.drawable.art_v_suv
    }

    private fun chooseVehicle(index: Int) {
        selectedVehicle = VEHICLES[index]
        selectedSeats = selectedSeats.coerceAtMost(seatCapacity(selectedVehicle))
        renderVehicle()
        recalcFare()
    }

    private fun renderVehicle() {
        vehicleCards.forEachIndexed { i, card ->
            card.isSelected = VEHICLES[i] == selectedVehicle
            card.setBackgroundResource(if (card.isSelected) R.drawable.rh_thumb_on else R.drawable.rh_thumb)
        }
        val res = vehicleArt(selectedVehicle)
        // Nothing chosen yet: a faint car holds the space
        binding.ivVehicle.alpha = if (selectedVehicle.isEmpty()) 0.2f else 1f
        binding.ivVehicle.loadArt(res)
        binding.ivSeatVehicle.loadArt(res)
    }

    private fun showStep(next: Int) {
        step = next
        val pages = listOf(binding.pageTrip, binding.pageVehicle, binding.pageSeats, binding.pagePrice)
        pages.forEachIndexed { i, page -> UiKit.setVisible(page, i == next) }
        pages[next].apply {
            alpha = 0f
            translationY = UiKit.dp(context, 12).toFloat()
            animate().alpha(1f).translationY(0f).setDuration(250).start()
        }
        // The three designed steps; choosing the trip comes before them
        binding.layoutProgress.visibility = if (next == 0) View.INVISIBLE else View.VISIBLE
        binding.tvStep.text = if (next == 0) "" else "$next of 3"
        listOf(binding.bar1, binding.bar2, binding.bar3).forEachIndexed { i, bar ->
            bar.setBackgroundResource(if (i < next) R.drawable.rh_step_on else R.drawable.rh_step_off)
        }
        if (next == 1) renderVehicle()
        if (next == 2) renderSeats()
        if (next == 3) renderTicket()
        renderButton()
    }

    private fun renderButton() {
        val busy = viewModel.isPublishing.value
        binding.btnNext.isEnabled = !busy
        when {
            busy -> binding.btnNext.text = "Publishing…"
            step == 0 -> binding.btnNext.text = "Next: vehicle"
            step == 1 -> binding.btnNext.text = "Next: seats"
            step == 2 -> binding.btnNext.text = "Next: price"
            else -> binding.btnNext.text = "Publish ride"
        }
    }

    private fun renderTicket() {
        binding.tvTicketTime.text = binding.tvTime.text
        binding.tvTicketDate.text = binding.tvDate.text
        binding.tvTicketRoute.text = routeText(pickupAddress, dropAddress)
        binding.tvTicketVehicle.text = selectedVehicle
        binding.tvTicketPlate.text = vehicleNumber().ifBlank { "Not added" }
        binding.tvTicketSeats.text = selectedSeats.toString()
        renderPrice()
    }

    private fun vehicleNumber() = binding.etVehicleNumber.text.toString().trim().uppercase(Locale.getDefault())

    private fun setupMapLaunchers() {
        pickupMapLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data ?: return@registerForActivityResult
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            pickupLat = data.getDoubleExtra(MapPickerActivity.RESULT_LATITUDE, 0.0)
            pickupLng = data.getDoubleExtra(MapPickerActivity.RESULT_LONGITUDE, 0.0)
            pickupAddress = data.getStringExtra(MapPickerActivity.RESULT_ADDRESS).orEmpty()
            binding.tvPickup.text = pickupAddress
            binding.tvPickup.setTextColor(getColor(R.color.text_primary))
            recalcFare()
            fetchRoadDistance()
        }
        dropMapLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data ?: return@registerForActivityResult
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            dropLat = data.getDoubleExtra(MapPickerActivity.RESULT_LATITUDE, 0.0)
            dropLng = data.getDoubleExtra(MapPickerActivity.RESULT_LONGITUDE, 0.0)
            dropAddress = data.getStringExtra(MapPickerActivity.RESULT_ADDRESS).orEmpty()
            binding.tvDrop.text = dropAddress
            binding.tvDrop.setTextColor(getColor(R.color.text_primary))
            recalcFare()
            fetchRoadDistance()
        }
    }

    private fun setupLocationPickers() {
        binding.layoutPickup.setOnClickListener {
            pickupMapLauncher.launch(
                Intent(this, MapPickerActivity::class.java)
                    .putExtra(MapPickerActivity.EXTRA_TITLE, "Where does your trip start?")
                    .putExtra(MapPickerActivity.EXTRA_AUTO_FETCH, pickupLat == null)
                    .apply { pickupLat?.let { putExtra(MapPickerActivity.EXTRA_START_LAT, it); putExtra(MapPickerActivity.EXTRA_START_LNG, pickupLng ?: 0.0) } },
            )
        }
        binding.layoutDrop.setOnClickListener {
            dropMapLauncher.launch(
                Intent(this, MapPickerActivity::class.java)
                    .putExtra(MapPickerActivity.EXTRA_TITLE, "Where are you heading?")
                    .putExtra(MapPickerActivity.EXTRA_AUTO_FETCH, false)
                    .apply {
                        val lat = dropLat ?: pickupLat
                        val lng = dropLng ?: pickupLng
                        if (lat != null && lng != null) {
                            putExtra(MapPickerActivity.EXTRA_START_LAT, lat)
                            putExtra(MapPickerActivity.EXTRA_START_LNG, lng)
                        }
                    },
            )
        }
    }

    // ---------------------------------------------------------------- seats

    /** You, then one seat per passenger the vehicle holds: the first [selectedSeats] are offered. */
    private fun renderSeats() {
        binding.tvSeatCount.text = selectedSeats.toString()
        binding.tvSeatLabel.text = if (selectedSeats == 1) "seat to offer" else "seats to offer"
        binding.layoutSeats.removeAllViews()
        for (seat in 0..seatCapacity(selectedVehicle)) {
            val label = when {
                seat == 0 -> "You"
                seat <= selectedSeats -> "Free"
                else -> "Taken"
            }
            val color = getColor(
                when (label) {
                    "You" -> R.color.primary_dark_blue
                    "Free" -> R.color.accent_blue
                    else -> R.color.text_secondary
                },
            )
            val view = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                includeFontPadding = false
                typeface = ResourcesCompat.getFont(context, R.font.jakarta_700)
                textSize = 9f
                setTextColor(color)
                val icon = ContextCompat.getDrawable(context, R.drawable.rh_ic_seat)!!.mutate()
                // Seats for friends are paler than their label
                icon.setTint(if (label == "Taken") 0xFFC9CEDD.toInt() else color)
                setCompoundDrawablesWithIntrinsicBounds(null, icon, null, null)
                compoundDrawablePadding = UiKit.dp(context, 4)
                contentDescription = "Seat $seat, $label"
                if (seat > 0) setOnClickListener {
                    // The last free seat gives itself up; any other seat becomes the last free one
                    selectedSeats = if (seat == selectedSeats) (seat - 1).coerceAtLeast(1) else seat
                    renderSeats()
                    recalcFare()
                }
            }
            binding.layoutSeats.addView(view, LinearLayout.LayoutParams(0, UiKit.dp(this, 52), 1f))
        }
    }

    // ----------------------------------------------------------------- fare

    /**
     * Fair cost-sharing: the trip's running cost is split between the driver and
     * every passenger seat, so a fuller vehicle is cheaper for everyone.
     */
    private fun recalcFare() {
        val pLat = pickupLat; val pLng = pickupLng; val dLat = dropLat; val dLng = dropLng
        if (pLat == null || pLng == null || dLat == null || dLng == null || selectedVehicle.isEmpty()) {
            renderPrice()
            return
        }
        if (!roadDistance) {
            // Until the road route arrives: straight line × 1.3 ≈ city road distance
            val dist = FloatArray(1)
            Location.distanceBetween(pLat, pLng, dLat, dLng, dist)
            tripKm = dist[0] / 1000.0 * 1.3
        }
        tripCost = BASE_FARE + tripKm * costPerKm(selectedVehicle)
        suggestedPrice = max(MIN_FARE, (tripCost / (selectedSeats + 1)).roundToInt())
        renderPrice()
    }

    /** Ask the backend (OSRM) for the real road distance whenever the endpoints change. */
    private fun fetchRoadDistance() {
        val pLat = pickupLat; val pLng = pickupLng; val dLat = dropLat; val dLng = dropLng
        if (pLat == null || pLng == null || dLat == null || dLng == null) return
        roadDistance = false
        tripMinutes = null
        previewJob?.cancel()
        previewJob = lifecycleScope.launch {
            RideSharingRepository.previewRoute(pLat, pLng, dLat, dLng).onSuccess { p ->
                if (p.isRoad && p.distanceKm > 0) {
                    tripKm = p.distanceKm
                    tripMinutes = p.durationMin
                    roadDistance = true
                    recalcFare()
                }
            }
        }
    }

    private fun renderPrice() {
        if (suggestedPrice == 0 && customPrice == null) {
            binding.tvCalculatedPrice.text = "₹—"
            binding.tvSuggested.visibility = View.GONE
            binding.tvPriceBreakdown.text = "Pick route and vehicle to estimate a fair cost-sharing price"
            return
        }
        binding.tvCalculatedPrice.text = if (price == 0) "Free" else "₹$price"
        binding.tvSuggested.visibility = View.VISIBLE
        binding.tvSuggested.text = if (customPrice != null) {
            "Custom price · suggested ₹$suggestedPrice"
        } else {
            "Suggested · trip cost about ₹${tripCost.roundToInt()}"
        }
        binding.tvPriceBreakdown.text = if (roadDistance) {
            String.format(Locale.getDefault(), "%.1f km by road", tripKm) + (tripMinutes?.let { " · ~${it.roundToInt().coerceAtLeast(1)} min" } ?: "")
        } else {
            String.format(Locale.getDefault(), "≈ %.1f km", tripKm)
        }
    }

    private fun editPrice() {
        val sheet = SheetPriceBinding.inflate(layoutInflater)
        var typed = customPrice?.toString().orEmpty()
        fun show() {
            sheet.tvTyped.text = if (typed.isEmpty()) "₹—" else "₹$typed"
        }
        show()
        UiKit.setVisible(sheet.btnSuggested, suggestedPrice > 0)
        sheet.btnSuggested.text = "Use suggested ₹$suggestedPrice"
        for (i in 0 until sheet.keys.childCount) {
            val key = sheet.keys.getChildAt(i)
            val digit = key.tag as? String ?: continue
            key.setOnClickListener {
                typed = if (digit == "del") typed.dropLast(1) else (typed + digit).take(5).toInt().toString()
                show()
            }
        }
        val dialog = bottomSheet(sheet.root)
        sheet.btnSuggested.setOnClickListener { customPrice = null; renderPrice(); dialog.dismiss() }
        sheet.btnSet.setOnClickListener {
            val v = typed.toIntOrNull()
            when {
                v == null -> message("Enter a number")
                v > MAX_PRICE -> message("That's too high for a campus ride")
                else -> { customPrice = v; renderPrice(); dialog.dismiss() }
            }
        }
        dialog.show()
    }

    // ----------------------------------------------------------- date/time

    private fun showDatePicker() {
        val cal = Calendar.getInstance()
        DatePickerDialog(this, { _, year, month, day ->
            cal.set(year, month, day)
            selectedDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
            binding.tvDate.text = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(cal.time)
            binding.tvDate.setTextColor(getColor(R.color.text_primary))
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000
            datePicker.maxDate = System.currentTimeMillis() + 30L * 24 * 3600 * 1000
        }.show()
    }

    private fun showTimePicker() {
        val cal = Calendar.getInstance().apply { add(Calendar.MINUTE, 30) }
        TimePickerDialog(this, { _, h, m ->
            cal.set(Calendar.HOUR_OF_DAY, h)
            cal.set(Calendar.MINUTE, m)
            selectedTime = String.format(Locale.US, "%02d:%02d", h, m)
            binding.tvTime.text = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(cal.time)
            binding.tvTime.setTextColor(getColor(R.color.text_primary))
        }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
    }

    // -------------------------------------------------------------- submit

    /** Why the route or departure time can't be used, or null when they can. */
    private fun tripProblem(): String? {
        val pLat = pickupLat; val pLng = pickupLng; val dLat = dropLat; val dLng = dropLng
        if (pLat == null || pLng == null || pickupAddress.isBlank()) return getString(R.string.validate_pickup)
        if (dLat == null || dLng == null || dropAddress.isBlank()) return getString(R.string.validate_drop)
        if (selectedDate.isEmpty()) return getString(R.string.validate_date)
        if (selectedTime.isEmpty()) return getString(R.string.validate_time)
        val departure = ModelMapper.combineLocalDateTimeToMillis(selectedDate, selectedTime)
        if (departure == null || departure < System.currentTimeMillis() + MIN_LEAD_MINUTES * 60_000L) {
            return "Departure must be at least $MIN_LEAD_MINUTES minutes from now"
        }
        val results = FloatArray(1)
        Location.distanceBetween(pLat, pLng, dLat, dLng, results)
        return if (results[0] < 300f) "Pickup and drop are too close together" else null
    }

    private fun publish() {
        val problem = tripProblem() ?: if (selectedVehicle.isEmpty()) getString(R.string.validate_vehicle) else null
        if (problem != null) {
            message(problem)
            return
        }
        val seats = UiKit.plural(selectedSeats, "seat")
        confirmSheet(
            title = "Publish this ride?",
            headline = routeText(pickupAddress, dropAddress),
            body = "${binding.tvDate.text}, ${binding.tvTime.text}\n$seats · $selectedVehicle · ${if (price == 0) "Free" else "₹$price a seat"}",
            primary = "Publish",
            onPrimary = {
                viewModel.publishRide(
                    pickupAddress, pickupLat!!, pickupLng!!,
                    dropAddress, dropLat!!, dropLng!!,
                    selectedDate, selectedTime,
                    selectedSeats, price,
                    selectedVehicle, vehicleNumber().ifBlank { null },
                )
            },
            secondary = "Edit",
            filledSecondary = true,
        )
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.offerSuccess.collect { ride ->
                        startActivity(Intent(this@OfferRideActivity, RideSummaryActivity::class.java).putExtra(SearchRideActivity.EXTRA_RIDE, ride))
                        finish()
                    }
                }
                launch {
                    viewModel.error.collect { msg ->
                        if (!msg.isNullOrBlank()) {
                            message(msg)
                            viewModel.clearError()
                        }
                    }
                }
                launch {
                    viewModel.isPublishing.collect { renderButton() }
                }
            }
        }
    }
}
