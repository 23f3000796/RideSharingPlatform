package com.example.ridesharingapp

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.ActivitySafetyBinding
import com.example.ridesharingapp.network.dto.EmergencyContactDto
import com.example.ridesharingapp.network.dto.UpdateProfileRequestDto
import kotlinx.coroutines.launch

/** Emergency contact (name, number), then location access. Everything can be skipped. */
class SafetyActivity : BaseActivity() {

    companion object {
        /** Set after sign-up: continue to the home screen when done. */
        const val EXTRA_THEN_HOME = "extra_then_home"
        private val PHONE = Regex("^\\+?[0-9 ()-]{7,20}$")
    }

    private lateinit var binding: ActivitySafetyBinding
    private var step = 0
    private var name = ""

    private val location = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { done() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySafetyBinding.inflate(layoutInflater)
        setContentView(binding.root)
        drawUnderStatusBar()
        binding.topBar.marginBelowStatusBar()
        binding.ivAvatar.loadArt(LocalPrefs.avatarBig[LocalPrefs.avatar], UiKit.dp(this, 260))
        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        onBackPressedDispatcher.addCallback(this) { if (step == 1) show(0) else done() }
        binding.btnNext.setOnClickListener { next() }
        binding.etValue.setOnEditorActionListener { _, _, event ->
            // A hardware Enter reports both press and release
            if (event == null || event.action == KeyEvent.ACTION_DOWN) next()
            true
        }
        // "Skip" jumps over the contact; on the last step it finishes
        binding.btnSkip.setOnClickListener { if (step == 2) done() else show(2) }
        show(0)
    }

    private fun show(next: Int) {
        step = next
        listOf(binding.bar1, binding.bar2, binding.bar3).forEachIndexed { i, bar ->
            bar.setBackgroundResource(if (i <= next) R.drawable.rh_step_on else R.drawable.rh_step_off)
        }
        val asking = next < 2
        UiKit.setVisible(binding.etValue, asking)
        UiKit.setVisible(binding.tvPin, !asking)
        binding.tvQuestion.text = when (next) {
            0 -> "Who should SOS reach?"
            1 -> "What’s $name’s number?"
            else -> "Can I use your location?"
        }
        binding.tvHint.text = when (next) {
            0 -> "Their name"
            1 -> "+91 mobile number"
            else -> "To set your pickup point, and to send with an SOS."
        }
        binding.btnBack.visibility = if (next == 0) View.INVISIBLE else View.VISIBLE
        layoutButtons(asking)
        binding.btnSkip.text = if (asking) "Skip for now" else "Not now"
        binding.etValue.error = null
        if (asking) {
            binding.etValue.inputType = if (next == 0) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS else InputType.TYPE_CLASS_PHONE
            binding.etValue.setText(if (next == 0) name else "")
            binding.etValue.requestFocus()
            binding.btnNext.setTextWithIcon("", R.drawable.rh_ic_forward)
        } else {
            WindowCompat.getInsetsController(window, binding.root).hide(WindowInsetsCompat.Type.ime())
            binding.btnNext.text = "Allow location"
        }
    }

    /** Skip beside a round arrow while typing; a full-width button with "Not now" under it for location. */
    private fun layoutButtons(asking: Boolean) {
        val row = binding.btnNext.parent as LinearLayout
        row.removeAllViews()
        row.orientation = if (asking) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        row.gravity = if (asking) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
        val height = UiKit.dp(this, 54)
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        if (asking) {
            row.addView(binding.btnSkip, LinearLayout.LayoutParams(wrap, wrap))
            row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            row.addView(binding.btnNext, LinearLayout.LayoutParams(wrap, height))
        } else {
            row.addView(binding.btnNext, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height))
            row.addView(binding.btnSkip, LinearLayout.LayoutParams(wrap, wrap))
        }
    }

    private fun next() {
        val value = binding.etValue.text.toString().trim()
        when (step) {
            0 -> if (value.isEmpty()) {
                binding.etValue.error = "Who is this?"
            } else {
                name = value
                show(1)
            }
            1 -> if (!PHONE.matches(value)) binding.etValue.error = "Enter a valid phone number" else save(value)
            else -> location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    private fun save(phone: String) {
        binding.btnNext.isEnabled = false
        lifecycleScope.launch {
            val result = RideSharingRepository.updateProfile(UpdateProfileRequestDto(emergencyContacts = EmergencyContactDto(name, phone)))
            binding.btnNext.isEnabled = true
            result.fold(onSuccess = { show(2) }, onFailure = { e -> message(e.message ?: "Could not save") })
        }
    }

    private fun done() {
        if (intent.getBooleanExtra(EXTRA_THEN_HOME, false)) startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
