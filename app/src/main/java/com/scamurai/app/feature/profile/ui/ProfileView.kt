package com.scamurai.app.feature.profile.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.text.InputType
import android.util.Patterns
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Toast
import com.scamurai.app.R
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.emergency.data.IncidentStore
import com.scamurai.app.feature.productcheck.data.SavedReportStore
import com.scamurai.app.feature.profile.data.AuthRepository
import com.scamurai.app.feature.trip.data.TripStore

/** Sign in / create account, account details, and control over data kept on this phone. */
class ProfileView(
    private val activity: Activity,
    private val onBack: () -> Unit,
) : FrameLayout(activity) {
    private val ui = Ui(activity)
    private val auth = AuthRepository(activity)
    private val root = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ui.dp(18), ui.dp(22), ui.dp(18), ui.dp(32))
    }

    private var registerMode = false
    private var busy = false
    private var message: Pair<String, Int>? = null
    private val nameInput = ui.input("Your name")
    private val emailInput = ui.input("Email").apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
    }
    private val passwordInput = ui.input("Password").apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    init {
        addView(ScrollView(activity).apply {
            isFillViewport = true
            setBackgroundColor(ui.color(R.color.midnight_navy))
            addView(root)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        render()
        if (auth.isSignedIn) auth.refreshProfile { result ->
            result.onFailure { if ((it as? com.scamurai.app.core.network.BackendException)?.code == 401) render() }
            result.onSuccess { render() }
        }
    }

    fun onTabShown() = render()

    private fun render() {
        root.removeAllViews()
        root.addView(ui.text("‹  Back", 14f, R.color.accent_blue, Typeface.BOLD).apply {
            setPadding(0, ui.dp(4), ui.dp(12), ui.dp(8))
            setOnClickListener { onBack() }
        })
        root.addView(ui.label("Profile", top = 6))
        if (auth.isSignedIn) renderAccount() else renderSignIn()
        root.addView(localDataCard())
    }

    private fun renderAccount() {
        val account = auth.account ?: return
        root.addView(ui.text("Hi, ${account.displayName}", 24f, R.color.text_white, Typeface.BOLD).apply { layoutParams = ui.params(top = 6) })
        root.addView(ui.card().apply {
            addView(ui.label("Email", top = 0))
            addView(ui.body(account.email, R.color.text_white, top = 4))
            if (account.createdAt.length >= 10) {
                addView(ui.label("Member since"))
                addView(ui.body(account.createdAt.take(10), R.color.text_white, top = 4))
            }
            addView(ui.body("Your trips, checks and reports are still kept only on this phone. Syncing them to your account is not available yet.", top = 14))
            addView(ui.button("Sign out").apply {
                setOnClickListener {
                    auth.logout {
                        message = "Signed out." to R.color.electric_green
                        render()
                    }
                }
            })
        })
    }

    private fun renderSignIn() {
        root.addView(ui.text(if (registerMode) "Create your account" else "Sign in", 24f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = ui.params(top = 6)
        })
        root.addView(ui.body("An account is optional. Every feature works without one."))
        root.addView(ui.card().apply {
            if (registerMode) {
                addView(ui.label("Name", top = 0))
                addView(nameInput.detach())
            }
            addView(ui.label("Email", top = if (registerMode) 14 else 0))
            addView(emailInput.detach())
            addView(ui.label("Password"))
            addView(passwordInput.detach())
            if (registerMode) addView(ui.body("At least 8 characters.", top = 4).apply { textSize = 12f })
            message?.let { (text, color) -> addView(ui.banner(text, color)) }
            if (busy) {
                addView(ProgressBar(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)).apply { topMargin = ui.dp(14); gravity = Gravity.CENTER_HORIZONTAL }
                })
            } else {
                addView(ui.button(if (registerMode) "Create account" else "Sign in", primary = true).apply {
                    layoutParams = ui.params(height = ui.dp(52), top = 16)
                    setOnClickListener { submit() }
                })
                addView(ui.button(if (registerMode) "I already have an account" else "Create a new account").apply {
                    setOnClickListener {
                        registerMode = !registerMode
                        message = null
                        render()
                    }
                })
            }
        })
    }

    private fun submit() {
        val name = nameInput.text.toString().trim()
        val email = emailInput.text.toString().trim().lowercase()
        val password = passwordInput.text.toString()
        val problem = when {
            registerMode && name.isEmpty() -> "Enter your name."
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> "Enter a valid email address."
            registerMode && password.length < 8 -> "Use at least 8 characters for your password."
            password.isEmpty() -> "Enter your password."
            else -> null
        }
        if (problem != null) {
            message = problem to R.color.danger_coral
            render()
            return
        }
        busy = true
        message = null
        render()
        val done: (Result<*>) -> Unit = { result ->
            busy = false
            result.onSuccess {
                passwordInput.setText("")
                message = null
                Toast.makeText(activity, if (registerMode) "Account created" else "Signed in", Toast.LENGTH_SHORT).show()
            }.onFailure {
                message = (it.message ?: "Could not sign in.") to R.color.danger_coral
            }
            render()
        }
        if (registerMode) auth.register(name, email, password, done) else auth.login(email, password, done)
    }

    private fun localDataCard() = ui.card().apply {
        val trip = TripStore(activity).load()
        val checks = SavedReportStore(activity).all()
        val reports = IncidentStore(activity).all()
        addView(ui.title("Data on this phone"))
        addView(ui.body("Scamurai keeps these only on this device."))
        addView(ui.body("•  Saved trip: ${trip?.plan?.destination ?: "none"}", R.color.text_white, top = 10))
        addView(ui.body("•  Saved product checks: ${checks.size}", R.color.text_white, top = 4))
        addView(ui.body("•  Demo incident reports: ${reports.size}", R.color.text_white, top = 4))
        addView(ui.button("Delete trips, checks and reports").apply {
            setOnClickListener {
                AlertDialog.Builder(activity)
                    .setTitle("Delete local data?")
                    .setMessage("This permanently removes your saved trip, saved product checks, and demo incident reports (including their photos) from this phone. It cannot be undone. Offline maps and language packs are kept.")
                    .setPositiveButton("Delete") { _, _ ->
                        TripStore(activity).clear()
                        val saved = SavedReportStore(activity)
                        saved.all().forEach { saved.delete(it.id) }
                        val incidents = IncidentStore(activity)
                        incidents.all().forEach { incidents.delete(it.reference) }
                        Toast.makeText(activity, "Local data deleted", Toast.LENGTH_SHORT).show()
                        render()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        })
    }

    private fun <T : android.view.View> T.detach(): T {
        (parent as? ViewGroup)?.removeView(this)
        return this
    }
}
