package com.example.ridesharingapp

import android.annotation.SuppressLint
import android.view.MotionEvent
import com.example.ridesharingapp.databinding.ItemSosActionBinding
import com.example.ridesharingapp.databinding.SheetSosBinding
import com.example.ridesharingapp.databinding.SheetSosResultBinding
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Campus safety: SOS alert with live location.
 *
 * 1. Confirm (avoid accidental triggers)
 * 2. Grab the current location (best effort, 6 s max)
 * 3. POST /api/v1/sos so campus security sees it on the dashboard
 * 4. Offer immediate follow-ups: call 112, call / SMS the emergency contact, share location
 *
 * Steps 4 still work if the network or location is unavailable.
 */
/** Ride facts for the SOS text; vehicle is already "Car, MP09AB1234" (blank parts skipped). */
data class SosRide(val rideId: String, val driver: String, val vehicle: String, val from: String, val to: String)

fun RideResult.toSos() = SosRide(rideId, driverName, UiKit.vehicleLine(vehicleType, vehicleNumber), pickupAddress, dropAddress)
fun BookingRequest.toSos() = SosRide(rideId, driverName, vehicleLabel.replace(" · ", ", "), pickupAddress, dropAddress)

object SafetyManager {

    private const val EMERGENCY_NUMBER = "112"

    fun triggerEmergencySOS(activity: AppCompatActivity, ride: SosRide? = null) {
        val sheet = SheetSosBinding.inflate(activity.layoutInflater)
        sheet.tvBody.text = "Campus security will get your live location, name, roll number" +
            (if (ride != null) " and this ride's driver and vehicle" else "") +
            ". Use only in a real emergency."
        val dialog = activity.bottomSheet(sheet.root)
        // The sheet must not take the drag away from the slider
        dialog.behavior.isDraggable = false
        sheet.btnCancel.setOnClickListener { dialog.dismiss() }
        slideToSend(sheet) { dialog.dismiss(); send(activity, ride) }
        dialog.show()
    }

    /** Only a drag of the handle to the far end sends; a tap does nothing, except from a screen reader or keyboard. */
    @SuppressLint("ClickableViewAccessibility")
    private fun slideToSend(sheet: SheetSosBinding, onSend: () -> Unit) {
        var downX = 0f
        fun end() = (sheet.track.width - sheet.track.paddingLeft - sheet.track.paddingRight - sheet.handle.width).toFloat()
        sheet.handle.setOnClickListener { onSend() }
        sheet.handle.setOnTouchListener { handle, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX - handle.translationX
                    handle.parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> handle.translationX = (event.rawX - downX).coerceIn(0f, end())
                MotionEvent.ACTION_UP ->
                    if (end() > 0 && handle.translationX >= end() * 0.9f) onSend() else handle.animate().translationX(0f).start()
                MotionEvent.ACTION_CANCEL -> handle.animate().translationX(0f).start()
            }
            true
        }
    }

    private fun send(activity: AppCompatActivity, ride: SosRide?) {
        activity.message("Sending SOS…", ok = true)
        activity.lifecycleScope.launch {
            val location = currentLocation(activity)
            val result = RideSharingRepository.raiseSos(ride?.rideId, location?.latitude, location?.longitude)
            val sent = result.isSuccess
            val title = if (sent) "Security has been alerted" else "Alert not sent"
            val body = result.fold(
                onSuccess = {
                    if (location == null) "Your alert was sent without a location. If you're in danger, call 112 now."
                    else "Your location was sent"
                },
                onFailure = { "We couldn't reach the server. Call for help now." },
            )
            if (!activity.isFinishing && !activity.isDestroyed) showFollowUps(activity, sent, title, body, location, ride)
        }
    }

    private fun showFollowUps(activity: AppCompatActivity, sent: Boolean, title: String, body: String, location: Location?, ride: SosRide?) {
        val user = RideRepository.currentUser
        val contactPhone = user.emergencyContactPhone?.takeIf { it.isNotBlank() }
        val contactName = user.emergencyContactName?.takeIf { it.isNotBlank() } ?: "emergency contact"
        val link = location?.let { "https://maps.google.com/?q=${it.latitude},${it.longitude}" } ?: "Location not available"
        val rideBlock = ride?.let {
            "\n\n🚗 RIDE DETAILS\nDriver: ${it.driver}" +
                (if (it.vehicle.isNotBlank()) "\nVehicle: ${it.vehicle}" else "") +
                "\nRoute: ${UiKit.shortPlace(it.from)} to ${UiKit.shortPlace(it.to)}"
        }.orEmpty()
        val message = "🚨 EMERGENCY SOS 🚨\n${user.name} (${user.rollNumber}) needs help.\nCALL NOW.\n\n📍 LIVE LOCATION\n$link" + rideBlock +
            "\n\nIf there is no answer, call 112 immediately.\nSent via JustHopIn at ${UiKit.clock()}"

        val options = mutableListOf<Pair<String, () -> Unit>>()
        options += "Call $EMERGENCY_NUMBER" to { dial(activity, EMERGENCY_NUMBER) }
        if (contactPhone != null) {
            options += "Call $contactName" to { dial(activity, contactPhone) }
            options += "Text $contactName my location" to { sms(activity, contactPhone, message) }
        }
        options += "Share my location" to { UiKit.shareText(activity, message, "Share SOS") }

        val sheet = SheetSosResultBinding.inflate(activity.layoutInflater)
        sheet.ivStatus.setImageResource(if (sent) R.drawable.rh_ic_check else R.drawable.rh_ic_bang)
        sheet.ivStatus.background.mutate().setTint(if (sent) 0xFFE3F6EC.toInt() else activity.getColor(R.color.danger))
        sheet.tvTitle.text = title
        sheet.tvBody.text = body
        options.forEachIndexed { i, (label, action) ->
            val row = ItemSosActionBinding.inflate(activity.layoutInflater, sheet.rows, true)
            row.tvLabel.text = label
            if (i == 0) row.tvLabel.setTextColor(activity.getColor(R.color.danger))
            row.root.setOnClickListener { action() }
        }
        val dialog = activity.bottomSheet(sheet.root)
        sheet.btnClose.text = if (contactPhone == null) "Close (add a contact in Profile)" else "Close"
        sheet.btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun dial(activity: AppCompatActivity, number: String) {
        // ACTION_DIAL needs no permission and lets the user confirm the call.
        activity.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")))
    }

    private fun sms(activity: AppCompatActivity, number: String, body: String) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).putExtra("sms_body", body)
        try {
            activity.startActivity(intent)
        } catch (_: Exception) {
            UiKit.shareText(activity, body, "Share SOS")
        }
    }

    private suspend fun currentLocation(activity: AppCompatActivity): Location? {
        val granted = ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val client = LocationServices.getFusedLocationProviderClient(activity)
        return withTimeoutOrNull(6_000) {
            suspendCancellableCoroutine { cont ->
                val cts = CancellationTokenSource()
                try {
                    client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                        .addOnSuccessListener { loc ->
                            if (loc != null) {
                                if (cont.isActive) cont.resume(loc)
                            } else {
                                client.lastLocation
                                    .addOnSuccessListener { last -> if (cont.isActive) cont.resume(last) }
                                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                            }
                        }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                } catch (_: SecurityException) {
                    if (cont.isActive) cont.resume(null)
                }
                cont.invokeOnCancellation { cts.cancel() }
            }
        }
    }
}
