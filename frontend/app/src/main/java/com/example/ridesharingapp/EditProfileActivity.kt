package com.example.ridesharingapp

import android.widget.ArrayAdapter
import android.widget.Spinner
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.ActivityEditProfileBinding
import com.example.ridesharingapp.network.dto.EmergencyContactDto
import com.example.ridesharingapp.network.dto.UpdateProfileRequestDto
import kotlinx.coroutines.launch
import java.util.Locale

/** Edit department/course/year, gender, blood group, vehicle and emergency contact. */
class EditProfileActivity : BaseActivity() {

    private lateinit var binding: ActivityEditProfileBinding
    private val bloodGroups = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-")
    private val years = (1..6).map { it.toString() }
    private val genders = listOf("Male", "Female", "Other")
    private val phoneRegex = Regex("^\\+?[0-9 ()-]{7,20}$")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        drawUnderStatusBar()
        scrimOnScroll(binding.page)
        binding.topBar.marginBelowStatusBar()
        binding.ivArt.loadArt(R.drawable.art_profile)
        showAvatar()
        binding.btnAvatar.setOnClickListener { avatarSheet(::showAvatar) }
        listOf(binding.spYear to years, binding.spGender to genders, binding.spBlood to bloodGroups).forEach { (spinner, values) ->
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("—") + values)
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnSave.setOnClickListener { save() }
        prefill(RideRepository.currentUser)
    }

    private fun showAvatar() = binding.ivAvatar.loadArt(LocalPrefs.avatarBig[LocalPrefs.avatar], UiKit.dp(this, 260))

    /** Position 0 is "not set". */
    private fun picked(spinner: Spinner) = (spinner.selectedItem as String).takeIf { spinner.selectedItemPosition > 0 }

    private fun prefill(u: UserProfile) {
        binding.etName.setText(u.name)
        binding.etDepartment.setText(u.department.orEmpty())
        binding.etCourse.setText(u.course.orEmpty())
        binding.spYear.setSelection(years.indexOf(u.year?.toString()) + 1)
        binding.etVehicle.setText(u.vehicleNumber.orEmpty())
        binding.etContactName.setText(u.emergencyContactName.orEmpty())
        binding.etContactPhone.setText(u.emergencyContactPhone.orEmpty())
        binding.spGender.setSelection(genders.indexOfFirst { it.equals(u.gender, true) } + 1)
        binding.spBlood.setSelection(bloodGroups.indexOf(u.bloodGroup) + 1)
    }

    private fun save() {
        val name = binding.etName.text?.toString()?.trim().orEmpty()
        if (name.length < 2) {
            binding.etName.error = "Enter your name"
            return
        }
        val year = picked(binding.spYear)?.toInt()
        val contactName = binding.etContactName.text?.toString()?.trim().orEmpty()
        val contactPhone = binding.etContactPhone.text?.toString()?.trim().orEmpty()
        val relation = binding.etContactRelation.text?.toString()?.trim().orEmpty()
        if (contactPhone.isNotEmpty() && !phoneRegex.matches(contactPhone)) {
            binding.etContactPhone.error = "Enter a valid phone number"
            return
        }
        if (contactPhone.isNotEmpty() && contactName.isEmpty()) {
            binding.etContactName.error = "Who is this?"
            return
        }

        val gender = picked(binding.spGender)
        val blood = picked(binding.spBlood)

        val body = UpdateProfileRequestDto(
            name = name,
            department = binding.etDepartment.text?.toString()?.trim()?.takeIf { it.isNotEmpty() },
            course = binding.etCourse.text?.toString()?.trim()?.takeIf { it.isNotEmpty() },
            year = year,
            gender = gender,
            bloodGroup = blood,
            vehicleNumber = binding.etVehicle.text?.toString()?.trim()?.uppercase(Locale.getDefault())?.takeIf { it.isNotEmpty() },
            emergencyContacts = if (contactPhone.isNotEmpty()) {
                EmergencyContactDto(contactName, contactPhone, relation.takeIf { it.isNotEmpty() })
            } else {
                null
            },
        )

        binding.btnSave.isEnabled = false
        binding.btnSave.text = "Saving…"
        lifecycleScope.launch {
            val result = RideSharingRepository.updateProfile(body)
            binding.btnSave.isEnabled = true
            binding.btnSave.text = "Save changes"
            result.fold(
                onSuccess = {
                    message("Profile updated", ok = true)
                    finish()
                },
                onFailure = { e -> message(e.message ?: "Could not save") },
            )
        }
    }
}
