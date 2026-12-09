package com.example.ridesharingapp

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions
import kotlinx.coroutines.Job
import android.view.View
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.ridesharingapp.RideSharingRepository.SearchSort
import com.example.ridesharingapp.databinding.ActivitySearchRideBinding
import com.example.ridesharingapp.network.ModelMapper
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class SearchRideActivity : BaseActivity() {

    companion object {
        const val EXTRA_RIDE = "EXTRA_RIDE"
        const val EXTRA_TRIP = "EXTRA_TRIP"
        const val EXTRA_FROM_NAME = "EXTRA_FROM_NAME"
        const val EXTRA_FROM_LAT = "EXTRA_FROM_LAT"
        const val EXTRA_FROM_LNG = "EXTRA_FROM_LNG"
        const val EXTRA_TO_NAME = "EXTRA_TO_NAME"
        const val EXTRA_TO_LAT = "EXTRA_TO_LAT"
        const val EXTRA_TO_LNG = "EXTRA_TO_LNG"
    }

    private lateinit var binding: ActivitySearchRideBinding
    private val viewModel: SearchViewModel by viewModels()
    private lateinit var adapter: RidePagerAdapter

    private var selectedSeats = 1
    /** Null = "any upcoming date". */
    private var selectedDay: Triple<Int, Int, Int>? = null

    private var fromLat: Double? = null
    private var fromLng: Double? = null
    private var toLat: Double? = null
    private var toLng: Double? = null
    private var fromAddress = ""
    private var toAddress = ""

    private lateinit var fromMapLauncher: ActivityResultLauncher<Intent>
    private lateinit var toMapLauncher: ActivityResultLauncher<Intent>

    private var map: GoogleMap? = null
    private var showingResults = false
    private var focused: RideResult? = null
    private var preview: RideSharingRepository.RoutePreview? = null
    private var previewJob: Job? = null
    private val snap = PagerSnapHelper()

    private val backToTrip = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { showResultsMode(false) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawUnderStatusBar()
        binding = ActivitySearchRideBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.topBar.marginBelowStatusBar()
        binding.imgNoRides.loadArt(R.drawable.art_no_rides)
        onBackPressedDispatcher.addCallback(this, backToTrip)

        setupMapLaunchers()
        setupRecyclerView()
        setupUIListeners()
        observeViewModel()

        binding.tvSearchDate.text = "Any day"
        binding.tvSortLabel.text = sortLabel(viewModel.sort)
        setSeats(1)
        prefillFromHome()

        (supportFragmentManager.findFragmentById(R.id.mapSearch) as SupportMapFragment).getMapAsync {
            map = it
            it.uiSettings.isMapToolbarEnabled = false
            it.setPadding(0, UiKit.dp(this, 90), 0, UiKit.dp(this, 330))
            it.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(BuildConfig.CAMPUS_LAT, BuildConfig.CAMPUS_LNG), 13f))
            drawMap()
        }
        tripChanged()
    }

    private fun prefillFromHome() {
        val from = intent.getStringExtra(EXTRA_FROM_NAME)
        if (fromLat == null && from != null) {
            fromLat = intent.getDoubleExtra(EXTRA_FROM_LAT, 0.0)
            fromLng = intent.getDoubleExtra(EXTRA_FROM_LNG, 0.0)
            fromAddress = from
            binding.etFrom.text = from
        }
        val to = intent.getStringExtra(EXTRA_TO_NAME)
        if (toLat == null && to != null) {
            toLat = intent.getDoubleExtra(EXTRA_TO_LAT, 0.0)
            toLng = intent.getDoubleExtra(EXTRA_TO_LNG, 0.0)
            toAddress = to
            binding.etTo.text = to
        }
    }

    override fun onResume() {
        super.onResume()
        // Seats / booking status may have changed after visiting a ride.
        if (viewModel.state.value.hasSearched) viewModel.refresh()
    }

    private fun setupMapLaunchers() {
        fromMapLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data ?: return@registerForActivityResult
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            fromLat = data.getDoubleExtra(MapPickerActivity.RESULT_LATITUDE, 0.0)
            fromLng = data.getDoubleExtra(MapPickerActivity.RESULT_LONGITUDE, 0.0)
            fromAddress = data.getStringExtra(MapPickerActivity.RESULT_ADDRESS).orEmpty()
            binding.etFrom.text = fromAddress
            tripChanged()
        }

        toMapLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data ?: return@registerForActivityResult
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            toLat = data.getDoubleExtra(MapPickerActivity.RESULT_LATITUDE, 0.0)
            toLng = data.getDoubleExtra(MapPickerActivity.RESULT_LONGITUDE, 0.0)
            toAddress = data.getStringExtra(MapPickerActivity.RESULT_ADDRESS).orEmpty()
            binding.etTo.text = toAddress
            tripChanged()
        }
    }

    private fun currentTrip(): PassengerTrip? {
        val fLat = fromLat ?: return null
        val fLng = fromLng ?: return null
        val tLat = toLat ?: return null
        val tLng = toLng ?: return null
        return PassengerTrip(fromAddress, fLat, fLng, toAddress, tLat, tLng, selectedSeats)
    }

    private fun setupRecyclerView() {
        adapter = RidePagerAdapter { ride ->
            startActivity(
                Intent(this, RideDetailsActivity::class.java)
                    .putExtra(EXTRA_RIDE, ride)
                    .putExtra(EXTRA_TRIP, currentTrip()),
            )
        }
        binding.rvResults.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        binding.rvResults.adapter = adapter
        snap.attachToRecyclerView(binding.rvResults)
        binding.rvResults.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(list: RecyclerView, newState: Int) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return
                val view = snap.findSnapView(list.layoutManager) ?: return
                val ride = adapter.currentList.getOrNull(list.getChildAdapterPosition(view)) ?: return
                focused = ride
                drawMap()
            }
        })
    }

    private fun setSeats(seats: Int) {
        selectedSeats = seats.coerceIn(1, 6)
        binding.tvSeats.text = selectedSeats.toString()
        updateSummary()
    }

    private fun updateSummary() {
        binding.tvSummaryRoute.text = routeText(fromAddress, toAddress)
        binding.tvSummaryMeta.text = "${binding.tvSearchDate.text} · ${UiKit.plural(selectedSeats, "seat")} · Edit"
    }

    private fun showResultsMode(results: Boolean) {
        showingResults = results
        backToTrip.isEnabled = results
        UiKit.setVisible(binding.cardTrip, !results)
        UiKit.setVisible(binding.cardSummary, results)
        UiKit.setVisible(binding.topSpace, !results)
        UiKit.setVisible(binding.tvDistance, !results && preview != null)
        updateSummary()
        renderResults()
        drawMap()
    }

    /** Pickup or drop changed: re-run a visible search, otherwise just redraw the route. */
    private fun tripChanged() {
        updateSummary()
        preview = null
        UiKit.setVisible(binding.tvDistance, false)
        previewJob?.cancel()
        val trip = currentTrip() ?: return drawMap()
        if (showingResults) performSearch()
        previewJob = lifecycleScope.launch {
            RideSharingRepository.previewRoute(trip.pickupLat, trip.pickupLng, trip.dropLat, trip.dropLng).onSuccess { route ->
                preview = route
                val time = route.durationMin?.let { " · ${UiKit.duration(it.toInt())}" }.orEmpty()
                binding.tvDistance.text = "${UiKit.km(route.distanceKm)}$time"
                UiKit.setVisible(binding.tvDistance, !showingResults)
                drawMap()
            }
        }
        drawMap()
    }

    private fun drawMap() {
        val map = map ?: return
        map.clear()
        val start = fromLat?.let { LatLng(it, fromLng ?: 0.0) }
        val end = toLat?.let { LatLng(it, toLng ?: 0.0) }
        val ride = focused.takeIf { showingResults }
        val line = when {
            ride != null -> Polyline.decode(ride.routePolyline)
                .ifEmpty { listOf(LatLng(ride.pickupLat, ride.pickupLng), LatLng(ride.dropLat, ride.dropLng)) }
            start != null && end != null -> Polyline.decode(preview?.polyline).ifEmpty { listOf(start, end) }
            else -> listOfNotNull(start, end)
        }
        if (line.isEmpty()) return
        val bounds = LatLngBounds.builder()
        line.forEach { bounds.include(it) }
        if (line.size > 1) {
            map.addPolyline(PolylineOptions().addAll(line).color(getColor(R.color.accent_blue)).width(UiKit.dp(this, 5).toFloat()))
        }
        fun pin(at: LatLng, icon: Int) = map.addMarker(MarkerOptions().position(at).icon(marker(icon)).anchor(0.5f, 0.5f))
        pin(line.first(), R.drawable.rh_mk_start)
        if (line.size > 1) pin(line.last(), R.drawable.rh_mk_end)
        if (ride != null && start != null) {
            val board = Polyline.pointAt(line, ride.match?.pickupFraction ?: 0.0) ?: line.first()
            map.addPolyline(PolylineOptions().add(start, board).color(getColor(R.color.warning)).width(UiKit.dp(this, 3).toFloat()).pattern(listOf(Dash(14f), Gap(10f))))
            pin(start, R.drawable.rh_mk_you)
            bounds.include(start)
        }
        if (line.size == 1) {
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(line.first(), 14f))
        } else {
            binding.root.post { map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), UiKit.dp(this, 40))) }
        }
    }

    private fun openOffer() {
        val intent = Intent(this, OfferRideActivity::class.java)
        fromLat?.let { intent.putExtra(EXTRA_FROM_NAME, fromAddress).putExtra(EXTRA_FROM_LAT, it).putExtra(EXTRA_FROM_LNG, fromLng ?: 0.0) }
        toLat?.let { intent.putExtra(EXTRA_TO_NAME, toAddress).putExtra(EXTRA_TO_LAT, it).putExtra(EXTRA_TO_LNG, toLng ?: 0.0) }
        startActivity(intent)
    }

    private fun setupUIListeners() {
        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.cardSummary.setOnClickListener { showResultsMode(false) }
        binding.btnModeDrive.setOnClickListener { openOffer() }
        binding.btnSeatMinus.setOnClickListener { setSeats(selectedSeats - 1) }
        binding.btnSeatPlus.setOnClickListener { setSeats(selectedSeats + 1) }
        binding.btnSwap.setOnClickListener {
            fromLat = toLat.also { toLat = fromLat }
            fromLng = toLng.also { toLng = fromLng }
            fromAddress = toAddress.also { toAddress = fromAddress }
            binding.etFrom.text = fromAddress
            binding.etTo.text = toAddress
            tripChanged()
        }
        binding.btnFilters.setOnClickListener { openFilters() }

        binding.etFrom.setOnClickListener {
            fromMapLauncher.launch(
                Intent(this, MapPickerActivity::class.java)
                    .putExtra(MapPickerActivity.EXTRA_TITLE, "Where should they pick you up?")
                    .putExtra(MapPickerActivity.EXTRA_AUTO_FETCH, fromLat == null)
                    .apply { fromLat?.let { putExtra(MapPickerActivity.EXTRA_START_LAT, it); putExtra(MapPickerActivity.EXTRA_START_LNG, fromLng ?: 0.0) } },
            )
        }

        binding.etTo.setOnClickListener {
            toMapLauncher.launch(
                Intent(this, MapPickerActivity::class.java)
                    .putExtra(MapPickerActivity.EXTRA_TITLE, "Where are you going?")
                    .putExtra(MapPickerActivity.EXTRA_AUTO_FETCH, false)
                    .apply {
                        val lat = toLat ?: fromLat
                        val lng = toLng ?: fromLng
                        if (lat != null && lng != null) {
                            putExtra(MapPickerActivity.EXTRA_START_LAT, lat)
                            putExtra(MapPickerActivity.EXTRA_START_LNG, lng)
                        }
                    },
            )
        }

        binding.layoutSearchDate.setOnClickListener { showDatePicker() }
        binding.layoutSearchDate.setOnLongClickListener {
            selectedDay = null
            binding.tvSearchDate.text = "Any day"
            updateSummary()
            true
        }
        binding.btnSearch.setOnClickListener { performSearch() }

        binding.tvSortLabel.setOnClickListener {
            binding.tvSortLabel.text = sortLabel(viewModel.cycleSort())
        }

    }

    private fun openFilters() = FilterSheet.show(this, viewModel, selectedSeats) { seats ->
        setSeats(seats)
        if (currentTrip() != null) performSearch()
    }

    /** The three "nothing found" states, each with the way out. */
    private fun renderEmpty() {
        val state = viewModel.state.value
        val wide = SearchViewModel.WIDE_RADIUS_KM.toInt()
        val offer = "Offer this ride"
        fun show(title: String, body: String, primary: String, onPrimary: () -> Unit, secondary: String, onSecondary: () -> Unit) {
            binding.tvNoResults.text = title
            binding.tvNoResultsBody.text = body
            binding.btnEmptyPrimary.text = primary
            binding.btnEmptyPrimary.setOnClickListener { onPrimary() }
            binding.btnEmptySecondary.text = secondary
            binding.btnEmptySecondary.setOnClickListener { onSecondary() }
        }
        when {
            state.totalFromServer > 0 -> show(
                "No rides match your filters", "Try all vehicles or any driver.",
                "Clear filters", { viewModel.updateFilter("All"); viewModel.updateGenderFilter("Any") },
                "Change filters", { openFilters() },
            )
            state.radiusKm < SearchViewModel.WIDE_RADIUS_KM -> show(
                "No driver nearby yet", "Nobody passes within ${state.radiusKm.toInt()} km of your pickup and drop.",
                "Search within $wide km", { viewModel.widenSearch() },
                offer, { openOffer() },
            )
            else -> show(
                "No rides on this route yet", "Try another day, or offer the ride yourself.",
                "Change day", { showDatePicker() },
                offer, { openOffer() },
            )
        }
    }

    private fun renderResults() {
        val rides = viewModel.searchResults.value
        val loading = viewModel.isLoading.value
        val empty = showingResults && viewModel.state.value.hasSearched && !loading && rides.isEmpty()
        UiKit.setVisible(binding.layoutResults, showingResults && rides.isNotEmpty())
        UiKit.setVisible(binding.layoutLoading, showingResults && loading)
        UiKit.setVisible(binding.layoutEmpty, empty)
        if (empty) renderEmpty()
    }

    private fun sortLabel(sort: SearchSort) = when (sort) {
        SearchSort.BEST -> "Sort: Best match"
        SearchSort.PRICE -> "Sort: Lowest fare"
        SearchSort.TIME -> "Sort: Earliest"
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    combine(viewModel.searchResults, viewModel.state, viewModel.isLoading) { rides, state, loading ->
                        Triple(rides, state, loading)
                    }.collect { (rides, _, _) ->
                        adapter.submitList(rides)
                        val next = rides.firstOrNull { it.rideId == focused?.rideId } ?: rides.firstOrNull()
                        val moved = next?.rideId != focused?.rideId
                        focused = next
                        renderResults()
                        if (moved && showingResults) drawMap()
                    }
                }
                launch {
                    viewModel.isLoading.collect { loading ->
                        binding.btnSearch.isEnabled = !loading
                        binding.btnSearch.text = if (loading) "Finding rides on your route…" else getString(R.string.btn_search)
                    }
                }
                launch {
                    viewModel.lastError.collect { msg ->
                        if (!msg.isNullOrBlank()) {
                            this@SearchRideActivity.message(msg)
                            viewModel.consumeError()
                        }
                    }
                }
            }
        }
    }

    private fun performSearch() {
        val trip = currentTrip()
        if (trip == null || fromAddress.isBlank() || toAddress.isBlank()) {
            message(getString(R.string.toast_search_fill))
            return
        }

        val day = selectedDay
        val fromIso: String
        val toIso: String?
        if (day == null) {
            fromIso = ModelMapper.nowIso()
            toIso = null
        } else {
            fromIso = ModelMapper.localMidnightIsoForDate(day.first, day.second, day.third)
            toIso = ModelMapper.localEndOfDayIsoForDate(day.first, day.second, day.third)
        }

        History.add(
            History.Search(
                History.Place(trip.pickupAddress, trip.pickupLat, trip.pickupLng),
                History.Place(trip.dropAddress, trip.dropLat, trip.dropLng),
            ),
        )
        viewModel.searchRides(trip, fromIso, toIso, SearchViewModel.DEFAULT_RADIUS_KM)
        showResultsMode(true)
    }

    private fun showDatePicker() {
        val cal = Calendar.getInstance()
        selectedDay?.let { cal.set(it.first, it.second, it.third) }
        DatePickerDialog(this, { _, year, month, day ->
            selectedDay = Triple(year, month, day)
            cal.set(year, month, day)
            binding.tvSearchDate.text = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(cal.time)
            updateSummary()
            if (showingResults) performSearch()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000
            setButton(DatePickerDialog.BUTTON_NEUTRAL, "Any day") { _, _ ->
                selectedDay = null
                binding.tvSearchDate.text = "Any day"
                updateSummary()
                if (showingResults) performSearch()
            }
        }.show()
    }
}
