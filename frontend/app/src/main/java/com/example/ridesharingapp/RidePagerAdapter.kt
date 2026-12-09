package com.example.ridesharingapp

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.ridesharingapp.databinding.ItemRidePageBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Search results as side-by-side cards. */
class RidePagerAdapter(private val onOpen: (RideResult) -> Unit) :
    ListAdapter<RideResult, RidePagerAdapter.Holder>(RideAdapter.RideDiffCallback()) {

    class Holder(val binding: ItemRidePageBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemRidePageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        // Leave a sliver of the next card showing
        binding.root.updateLayoutParams { width = parent.resources.displayMetrics.widthPixels - UiKit.dp(parent.context, 56) }
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val ride = getItem(position)
        val match = ride.match
        val mine = ride.driverId.isNotBlank() && ride.driverId == RideRepository.currentUserId

        tvTime.text = ride.time
        tvDate.text = ride.date
        tvPrice.text = "₹${if (match != null) ride.estimatedFare else ride.pricePerSeat}"
        tvPriceNote.text = if (match != null && ride.estimatedFare < ride.pricePerSeat) " your fare" else "/seat"
        tvAvatar.text = UiKit.initials(ride.driverName.ifBlank { "You" })
        tvAvatar.background = UiKit.circle(ride.avatarColor)
        tvDriver.text = (if (mine) "You" else ride.driverName)
        tvDriver.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (ride.driverVerified) R.drawable.ic_verified else 0, 0)
        tvDriver.compoundDrawablePadding = UiKit.dp(root.context, 4)
        tvDriverMeta.text = listOf("★ ${UiKit.rating(ride.driverRating)}", ride.vehicleType).filter { it.isNotBlank() }.joinToString(" · ")
        tvSeatsLeft.text = if (ride.seatsLeft <= 0) "Full" else "${UiKit.plural(ride.seatsLeft, "seat")} left"
        tvSeatsLeft.setTextColor(root.context.getColor(if (ride.seatsLeft <= 1) R.color.warning else R.color.success))
        tvPickup.text = ride.pickupAddress
        tvDrop.text = ride.dropAddress
        fun away(km: Double?) = if (km == null) "" else UiKit.km(km) + if (km >= 0.1) " away" else ""
        tvPickupAway.text = away(match?.pickupDistanceKm)
        tvDropAway.text = away(match?.dropDistanceKm)

        UiKit.setVisible(tvMatch, match != null)
        if (match != null) {
            val eta = match.pickupEtaMin
            val reaches = if (eta != null && eta > 0 && ride.departureMillis > 0) {
                " · Reaches your pickup ~" + SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(ride.departureMillis + eta * 60_000L))
            } else {
                ""
            }
            tvMatch.text = (if (match.isExact) "Same route" else "On your way") + reaches
        }

        when {
            mine -> btnView.text = "Manage"
            ride.myBookingStatus == "Pending" -> btnView.text = "Requested"
            ride.myBookingStatus == "Accepted" -> btnView.setTextWithIcon("Booked", R.drawable.rh_ic_check)
            else -> btnView.text = "View ride"
        }
        btnView.setOnClickListener { onOpen(ride) }
        root.setOnClickListener { onOpen(ride) }
    }
}
