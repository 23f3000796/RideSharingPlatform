package com.example.ridesharingapp

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.ridesharingapp.databinding.ActivityRideSummaryBinding

class RideSummaryActivity : BaseActivity() {

    private lateinit var binding: ActivityRideSummaryBinding
    private var ride: RideResult? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRideSummaryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ride = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(SearchRideActivity.EXTRA_RIDE, RideResult::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(SearchRideActivity.EXTRA_RIDE)
        }

        drawUnderStatusBar()
        binding.topBar.marginBelowStatusBar()
        binding.ivArt.loadArt(R.drawable.art_published)
        setupUI()
    }

    private fun setupUI() {
        ride?.let {
            binding.tvTicketTime.text = it.time
            binding.tvTicketDate.text = it.date + (it.routeKm?.let { km -> String.format(java.util.Locale.getDefault(), " · %.1f km", km) } ?: "")
            binding.tvTicketRoute.text = routeText(it.pickupAddress, it.dropAddress)
            binding.tvTicketSeats.text = it.seatsLeft.toString()
            binding.tvTicketPlate.text = it.vehicleNumber.ifBlank { "Not added" }
            binding.tvTicketPrice.text = if (it.pricePerSeat == 0) "Free" else "₹${it.pricePerSeat}"
        }

        binding.btnDone.setOnClickListener {
            startActivity(
                Intent(this, MyRidesActivity::class.java)
                    .putExtra(MyRidesActivity.EXTRA_TAB, MyRidesActivity.TAB_OFFERED),
            )
            finish()
        }
        binding.btnDone.setOnLongClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            startActivity(intent)
            finish()
            true
        }
    }
}
