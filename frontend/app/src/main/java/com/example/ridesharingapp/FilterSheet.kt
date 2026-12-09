package com.example.ridesharingapp

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.example.ridesharingapp.databinding.SheetFiltersBinding

/** Vehicle and driver filters apply as you pick them; a new seat count is reported when the sheet closes. */
object FilterSheet {
    private val vehicles = listOf(
        "All" to R.drawable.art_vehicle_1, "Scooter" to R.drawable.art_vehicle_3, "Bike" to R.drawable.art_vehicle_2,
        "Auto" to R.drawable.art_vehicle_4, "Hatchback" to R.drawable.art_vehicle_5, "Sedan" to R.drawable.art_vehicle_6,
        "SUV" to R.drawable.art_vehicle_7, "CUV" to R.drawable.art_vehicle_8,
    )
    private val genders = listOf("Any", "Male", "Female")

    fun show(activity: AppCompatActivity, model: SearchViewModel, seats: Int, onSeats: (Int) -> Unit) {
        val binding = SheetFiltersBinding.inflate(LayoutInflater.from(activity))
        var chosenSeats = seats
        val itemWidth = UiKit.dp(activity, 210)
        val layout = LinearLayoutManager(activity, RecyclerView.HORIZONTAL, false)
        val snap = LinearSnapHelper()
        val side = (activity.resources.displayMetrics.widthPixels - itemWidth) / 2

        fun pickVehicle(index: Int) {
            binding.tvVehicle.text = if (index == 0) "All vehicles" else vehicles[index].first
            model.updateFilter(vehicles[index].first)
        }
        fun centre(index: Int) = layout.scrollToPositionWithOffset(index, 0)

        binding.rvVehicles.layoutManager = layout
        binding.rvVehicles.setPadding(side, 0, side, 0)
        binding.rvVehicles.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = vehicles.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val image = ImageView(parent.context)
                image.layoutParams = RecyclerView.LayoutParams(itemWidth, ViewGroup.LayoutParams.MATCH_PARENT)
                image.setPadding(side / 12, 8, side / 12, 8)
                return object : RecyclerView.ViewHolder(image) {}
            }
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val image = holder.itemView as ImageView
                image.loadArt(vehicles[position].second, itemWidth)
                image.contentDescription = vehicles[position].first
                image.setOnClickListener { binding.rvVehicles.smoothScrollToPosition(position); pickVehicle(position) }
            }
        }
        snap.attachToRecyclerView(binding.rvVehicles)
        binding.rvVehicles.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(list: RecyclerView, newState: Int) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return
                val view = snap.findSnapView(layout) ?: return
                pickVehicle(layout.getPosition(view))
            }
        })

        fun highlight(views: List<TextView>, selected: Int) = views.forEachIndexed { i, view ->
            view.setBackgroundResource(if (i == selected) R.drawable.rh_seg_on else 0)
            view.setTextColor(activity.getColor(if (i == selected) R.color.text_on_dark else R.color.text_secondary))
        }
        val genderViews = listOf(binding.genderAny, binding.genderMale, binding.genderFemale)
        val seatViews = with(binding) { listOf(seat1, seat2, seat3, seat4, seat5, seat6) }
        genderViews.forEachIndexed { i, view ->
            view.setOnClickListener { model.updateGenderFilter(genders[i]); highlight(genderViews, i) }
        }
        seatViews.forEachIndexed { i, view ->
            view.setOnClickListener { chosenSeats = i + 1; highlight(seatViews, i) }
        }

        val start = vehicles.indexOfFirst { it.first == model.vehicleFilter }.coerceAtLeast(0)
        centre(start)
        binding.tvVehicle.text = if (start == 0) "All vehicles" else vehicles[start].first
        highlight(genderViews, genders.indexOf(model.genderFilter))
        highlight(seatViews, seats - 1)

        binding.btnReset.setOnClickListener {
            centre(0)
            pickVehicle(0)
            model.updateGenderFilter("Any")
            highlight(genderViews, 0)
            chosenSeats = 1
            highlight(seatViews, 0)
        }

        val dialog = activity.bottomSheet(binding.root)
        binding.btnShow.setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener { if (chosenSeats != seats) onSeats(chosenSeats) }
        dialog.show()
    }
}
