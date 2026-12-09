package com.example.ridesharingapp

import android.content.Intent
import android.os.Bundle
import android.text.method.PasswordTransformationMethod
import android.widget.EditText
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.ridesharingapp.databinding.ActivityLoginBinding
import kotlinx.coroutines.launch

class LoginActivity : BaseActivity() {

    private lateinit var binding: ActivityLoginBinding
    private var isLoginMode = false
    private var step = 0

    private val backStep = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { showStep(step - 1) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawUnderStatusBar()
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.signUpTop.marginBelowStatusBar()
        binding.imgSignIn.loadArt(R.drawable.art_signin)
        onBackPressedDispatcher.addCallback(this, backStep)
        isLoginMode = savedInstanceState?.getBoolean("login") ?: false
        step = savedInstanceState?.getInt("step") ?: 0

        if (SessionManager.isLoggedIn()) {
            tryEnterAppFromStoredToken()
        } else {
            setupAuthForm()
            if (intent.getBooleanExtra(EXTRA_EXPIRED, false) && savedInstanceState == null) showExpired()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("login", isLoginMode)
        outState.putInt("step", step)
    }

    private fun setupAuthForm() {
        binding.btnToRegister.setOnClickListener { isLoginMode = false; updateModeUi() }
        binding.btnToLogin.setOnClickListener { isLoginMode = true; updateModeUi() }
        binding.btnBack.setOnClickListener { showStep(step - 1) }

        binding.btnRegister.setOnClickListener { nextStep() }
        binding.btnLogin.setOnClickListener { submitLogin() }
        listOf(binding.etName, binding.etRollNo, binding.etEmail, binding.etPassword, binding.etConfirmPassword).forEach { field ->
            field.setOnEditorActionListener { _, _, _ -> binding.btnRegister.performClick() }
            field.doAfterTextChanged { binding.tvRegisterError.visibility = View.GONE; updateChecks() }
        }
        binding.etLoginPassword.setOnEditorActionListener { _, _, _ -> binding.btnLogin.performClick() }
        listOf(binding.etIdentifier, binding.etLoginPassword).forEach { field ->
            field.doAfterTextChanged { showLoginError(null) }
        }
        passwordToggle(binding.btnShowLogin, binding.etLoginPassword)
        passwordToggle(binding.btnShowPassword, binding.etPassword)
        avatarViews().forEachIndexed { i, view ->
            view.setOnClickListener { LocalPrefs.avatar = i; showStep(0) }
        }

        updateModeUi()
    }

    private fun passwordToggle(toggle: TextView, field: EditText) {
        toggle.setOnClickListener {
            val hidden = field.transformationMethod != null
            field.transformationMethod = if (hidden) null else PasswordTransformationMethod.getInstance()
            toggle.text = if (hidden) "Hide" else "Show"
            field.setSelection(field.text.length)
        }
    }

    private fun avatarViews() = with(binding) { listOf(avatar1, avatar2, avatar3, avatar4, avatar5, avatar6) }

    private fun updateModeUi() {
        binding.layoutLogin.visibility = if (isLoginMode) View.VISIBLE else View.GONE
        binding.layoutRegister.visibility = if (isLoginMode) View.GONE else View.VISIBLE
        if (isLoginMode) backStep.isEnabled = false else showStep(step)
    }

    private fun showStep(index: Int): Unit = with(binding) {
        step = index.coerceIn(0, LAST_STEP)
        backStep.isEnabled = step > 0
        listOf(stepAvatar, stepName, stepRoll, stepEmail, stepPassword, stepConfirm)
            .forEachIndexed { i, view -> view.visibility = if (i == step) View.VISIBLE else View.GONE }
        listOf(bar1, bar2, bar3, bar4, bar5, bar6).forEachIndexed { i, bar ->
            bar.setBackgroundResource(if (i <= step) R.drawable.rh_dot_on else R.drawable.rh_bar_off)
        }
        btnBack.visibility = if (step > 0) View.VISIBLE else View.INVISIBLE
        btnToLogin.visibility = if (step == 0) View.VISIBLE else View.INVISIBLE
        tvLegal.visibility = if (step == 0) View.VISIBLE else View.GONE
        tvRegisterError.visibility = View.GONE
        avatarViews().forEachIndexed { i, view ->
            view.setBackgroundResource(if (i == LocalPrefs.avatar) R.drawable.rh_ring_selected else 0)
        }
        val art = if (step >= 4) LocalPrefs.avatarHide else LocalPrefs.avatarBig
        imgAvatar.loadArt(art[LocalPrefs.avatar], UiKit.dp(this@LoginActivity, 260))
        imgAvatar.updateLayoutParams { height = UiKit.dp(this@LoginActivity, if (step == 0) 240 else 170) }
        tvQuestion.text = QUESTIONS[step]
        when (step) {
            0 -> btnRegister.setTextWithIcon("That’s me", R.drawable.rh_ic_forward)
            4 -> btnRegister.setTextWithIcon("Next", R.drawable.rh_ic_forward)
            LAST_STEP -> { btnRegister.text = "Create account"; btnRegister.contentDescription = null }
            else -> btnRegister.setTextWithIcon("", R.drawable.rh_ic_forward)
        }
        val field = listOf(null, etName, etRollNo, etEmail, etPassword, etConfirmPassword)[step]
        val keyboard = WindowCompat.getInsetsController(window, root)
        if (field == null) {
            keyboard.hide(WindowInsetsCompat.Type.ime())
        } else {
            field.requestFocus()
            field.post { keyboard.show(WindowInsetsCompat.Type.ime()) }
        }
        updateChecks()
    }

    private fun updateChecks() = with(binding) {
        val password = etPassword.text.toString()
        fun mark(view: TextView, ok: Boolean) {
            val color = getColor(if (ok) R.color.success else R.color.text_secondary)
            view.setTextColor(color)
            view.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(color)
        }
        mark(checkLetters, password.any { it.isUpperCase() } && password.any { it.isLowerCase() })
        mark(checkSymbol, password.any { it.isDigit() || !it.isLetterOrDigit() })
        mark(checkLength, password.length >= 8)
        mark(checkMatch, password.isNotEmpty() && password == etConfirmPassword.text.toString())
    }

    private fun showRegisterError(message: String) {
        binding.tvRegisterError.text = message
        binding.tvRegisterError.visibility = View.VISIBLE
    }

    private fun showLoginError(message: String?) {
        binding.tvLoginError.text = message
        binding.tvLoginError.visibility = if (message == null) View.GONE else View.VISIBLE
        binding.boxLoginPassword.setBackgroundResource(if (message == null) R.drawable.rh_field else R.drawable.rh_field_error)
    }

    /** The same rules as the old single form, checked one field at a time. */
    private fun stepError(index: Int): String? {
        val name = binding.etName.text.toString().trim()
        val rollNo = binding.etRollNo.text.toString().trim()
        val email = binding.etEmail.text.toString().trim()
        val password = binding.etPassword.text.toString()
        return when {
            index == 1 && name.isEmpty() -> "Please fill all fields."
            index == 2 && rollNo.isEmpty() -> "Please fill all fields."
            index == 3 && email.isEmpty() -> "Please fill all fields."
            index == 3 && !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() -> "Enter your college email"
            index == 4 && password.isEmpty() -> "Please fill all fields."
            // Mirrors the backend rule: 8+ chars, upper + lower case, and a digit or symbol.
            index == 4 && !(password.length >= 8 && password.any { it.isUpperCase() } &&
                password.any { it.isLowerCase() } && password.any { it.isDigit() || !it.isLetterOrDigit() }) ->
                "Min 8 characters with upper & lower case and a number"
            index == 5 && password != binding.etConfirmPassword.text.toString() -> "Passwords do not match"
            else -> null
        }
    }

    private fun nextStep() {
        val error = stepError(step)
        when {
            error != null -> showRegisterError(error)
            step < LAST_STEP -> showStep(step + 1)
            else -> submitRegister()
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progressAuth.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnLogin.isEnabled = !loading
        binding.btnRegister.isEnabled = !loading
    }

    private fun submitRegister() {
        val name = binding.etName.text.toString().trim()
        val rollNo = binding.etRollNo.text.toString().trim()
        val email = binding.etEmail.text.toString().trim()
        val password = binding.etPassword.text.toString()
        val confirm = binding.etConfirmPassword.text.toString()

        // Go back to the first step that is no longer valid
        for (bad in 1..LAST_STEP) {
            val message = stepError(bad) ?: continue
            showStep(bad)
            showRegisterError(message)
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            val result = RideSharingRepository.register(
                name = name,
                rollNumber = rollNo,
                collegeEmail = email,
                password = password,
                confirmPassword = confirm,
            )
            setLoading(false)
            result.fold(
                onSuccess = {
                    message("Welcome, $name!", ok = true)
                    startActivity(Intent(this@LoginActivity, SafetyActivity::class.java).putExtra(SafetyActivity.EXTRA_THEN_HOME, true))
                    finish()
                },
                onFailure = { e ->
                    showRegisterError(e.message ?: "Registration failed")
                },
            )
        }
    }

    private fun submitLogin() {
        val identifier = binding.etIdentifier.text.toString().trim()
        val password = binding.etLoginPassword.text.toString()
        if (identifier.isEmpty() || password.isEmpty()) {
            showLoginError("Enter email or roll number and password.")
            return
        }
        setLoading(true)
        lifecycleScope.launch {
            val result = RideSharingRepository.login(identifier, password)
            setLoading(false)
            result.fold(
                onSuccess = {
                    message("Signed in", ok = true)
                    goMain()
                },
                onFailure = { e ->
                    val wrong = (e as? com.example.ridesharingapp.network.ApiException)?.statusCode == 401
                    showLoginError(if (wrong) "Wrong details. Check them and try again." else e.message ?: "Login failed")
                },
            )
        }
    }

    private fun tryEnterAppFromStoredToken() {
        binding.layoutOffline.visibility = View.GONE
        setLoading(true)
        lifecycleScope.launch {
            val result = RideSharingRepository.refreshProfile()
            setLoading(false)
            result.fold(
                onSuccess = { goMain() },
                onFailure = { e ->
                    val code = (e as? com.example.ridesharingapp.network.ApiException)?.statusCode
                    if (code == 401 || code == 404) {
                        // Token really is invalid: sign in again.
                        SessionManager.clear()
                        setupAuthForm()
                        showExpired()
                    } else {
                        // Server unreachable / offline: keep the session and let the user retry.
                        showOffline()
                    }
                },
            )
        }
    }

    private fun showOffline() {
        binding.ivOffline.loadArt(R.drawable.art_offline)
        binding.tvOffline.text = "Check your internet and try again. You're still signed in."
        binding.layoutOffline.visibility = View.VISIBLE
        binding.btnRetry.setOnClickListener { tryEnterAppFromStoredToken() }
        binding.btnOfflineSignOut.setOnClickListener {
            SessionManager.clear()
            binding.layoutOffline.visibility = View.GONE
            setupAuthForm()
        }
    }

    private fun showExpired() {
        isLoginMode = true
        updateModeUi()
        binding.bannerExpired.visibility = View.VISIBLE
        binding.tvSignInSub.visibility = View.GONE
    }

    private fun goMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        const val EXTRA_EXPIRED = "extra_expired"
        private const val LAST_STEP = 5
        private val QUESTIONS = listOf(
            "Hey! Which one’s you?", "What should I call you?", "What’s your roll number?",
            "And your college email?", "Now a password. I won’t peek.", "Once more, just to be sure.",
        )
    }
}
