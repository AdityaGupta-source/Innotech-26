package com.scamurai.app.feature.profile.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.text.InputType
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Toast
import com.scamurai.app.R
import com.scamurai.app.core.network.BackendException
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.emergency.data.IncidentStore
import com.scamurai.app.feature.productcheck.data.SavedReportStore
import com.scamurai.app.feature.profile.data.AuthRepository
import com.scamurai.app.feature.trip.data.TripStore

/** Profile (design v2): picture header, sign in / create account tabs, and data kept on this phone. */
class ProfileView(
    private val activity: Activity,
    private val onBack: () -> Unit,
) : FrameLayout(activity) {
    private val ui = Ui(activity)
    private val auth = AuthRepository(activity)
    private val root = ui.column()

    private var registerMode = false
    private var busy = false
    private var message: Pair<String, Int>? = null
    private val nameInput = iconInput(R.drawable.ic2_user, "Your name", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
    private val emailInput = iconInput(R.drawable.ic2_mail, "Email", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
    private val passwordInput = iconInput(R.drawable.ic2_lock, "Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)

    init {
        addView(ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setBackgroundColor(ui.color(R.color.canvas))
            addView(root)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        render()
        if (auth.isSignedIn) auth.refreshProfile { result ->
            result.onSuccess { render() }
            result.onFailure { if ((it as? BackendException)?.code == 401) render() }
        }
    }

    fun onTabShown() = render()

    /** A rounded field with a leading icon; the EditText is the container's tag. */
    private fun iconInput(icon: Int, hint: String, type: Int): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = ui.rounded(R.color.surface, 16, R.color.hairline)
        setPadding(ui.dp(16), 0, ui.dp(12), 0)
        addView(ui.icon(icon, R.color.ink_muted, 18))
        val edit = EditText(activity).apply {
            this.hint = hint
            contentDescription = hint
            inputType = type
            typeface = ui.sans // password fields otherwise switch to a monospace font
            textSize = 15.5f
            setTextColor(ui.color(R.color.ink))
            setHintTextColor(ui.color(R.color.ink_muted))
            background = null
            setPadding(ui.dp(10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ui.dp(54), 1f)
        }
        addView(edit)
        tag = edit
        layoutParams = ui.params(top = 10)
    }

    private val LinearLayout.field: EditText get() = tag as EditText

    private fun <T : View> T.detach(): T {
        (parent as? ViewGroup)?.removeView(this)
        return this
    }

    private fun render() {
        root.removeAllViews()
        root.addView(FrameLayout(activity).apply {
            addView(ui.scene(R.drawable.scene_kerala, 180), LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(180)))
            addView(ui.circleButton(R.drawable.ic2_back, "Back") { onBack() },
                LayoutParams(ui.dp(44), ui.dp(44)).apply { leftMargin = ui.dp(16); topMargin = ui.dp(16) })
        })
        val sheet = ui.sheet()
        root.addView(sheet)
        if (auth.isSignedIn) renderAccount(sheet) else renderSignIn(sheet)
        renderLocalData(sheet)
    }

    private fun renderAccount(sheet: LinearLayout) {
        val account = auth.account ?: return
        sheet.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text(account.displayName.trim().firstOrNull()?.uppercase() ?: "•", 22f, R.color.on_brand).apply {
                typeface = ui.serif
                gravity = Gravity.CENTER
                background = ui.rounded(R.color.ink, 28)
                layoutParams = LinearLayout.LayoutParams(ui.dp(56), ui.dp(56))
            })
            addView(ui.column().apply {
                layoutParams = ui.weighted(start = 14)
                addView(ui.text(account.displayName, 24f, R.color.ink).apply { typeface = ui.serif })
                addView(ui.text(account.email, 14f, R.color.ink_muted).apply { setPadding(0, ui.dp(2), 0, 0) })
            })
        })
        if (account.createdAt.length >= 10) {
            sheet.addView(ui.text("Member since ${account.createdAt.take(10)}", 13f, R.color.ink_muted).apply { layoutParams = ui.params(top = 12) })
        }
        message?.let { (text, color) -> sheet.addView(ui.banner(text, color)) }
        sheet.addView(ui.button("Sign out").apply {
            setOnClickListener {
                auth.logout {
                    message = "Signed out." to R.color.success
                    render()
                }
            }
        })
    }

    private fun renderSignIn(sheet: LinearLayout) {
        sheet.addView(ui.text(if (registerMode) "Create your account" else "Welcome back", 28f, R.color.ink).apply { typeface = ui.serif })
        sheet.addView(ui.text("Optional. Everything works without an account.", 14f, R.color.ink_muted).apply { layoutParams = ui.params(top = 4) })
        sheet.addView(ui.segmented(listOf("Sign in", "Create account"), if (registerMode) 1 else 0) { index ->
            registerMode = index == 1
            message = null
            render()
        }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = ui.dp(18) })
        if (registerMode) sheet.addView(nameInput.detach().apply { (layoutParams as LinearLayout.LayoutParams).topMargin = ui.dp(16) })
        sheet.addView(emailInput.detach().apply { (layoutParams as LinearLayout.LayoutParams).topMargin = ui.dp(if (registerMode) 10 else 16) })
        sheet.addView(passwordInput.detach())
        if (registerMode) sheet.addView(ui.text("At least 8 characters.", 12.5f, R.color.ink_muted).apply { layoutParams = ui.params(top = 6) })
        message?.let { (text, color) -> sheet.addView(ui.banner(text, color)) }
        if (busy) {
            sheet.addView(ProgressBar(activity).apply {
                layoutParams = LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)).apply { topMargin = ui.dp(16); gravity = Gravity.CENTER_HORIZONTAL }
            })
        } else {
            sheet.addView(ui.primaryWide(if (registerMode) "Create account" else "Sign in") { submit() }.apply {
                layoutParams = ui.params(height = ui.dp(54), top = 16)
            })
        }
    }

    private fun submit() {
        val name = nameInput.field.text.toString().trim()
        val email = emailInput.field.text.toString().trim().lowercase()
        val password = passwordInput.field.text.toString()
        val problem = when {
            registerMode && name.isEmpty() -> "Enter your name."
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> "Enter a valid email address."
            registerMode && password.length < 8 -> "Use at least 8 characters for your password."
            password.isEmpty() -> "Enter your password."
            else -> null
        }
        if (problem != null) {
            message = problem to R.color.danger
            render()
            return
        }
        busy = true
        message = null
        render()
        val done: (Result<*>) -> Unit = { result ->
            busy = false
            result.onSuccess {
                passwordInput.field.setText("")
                Toast.makeText(activity, if (registerMode) "Account created" else "Signed in", Toast.LENGTH_SHORT).show()
            }.onFailure {
                message = (it.message ?: "Could not sign in.") to R.color.danger
            }
            render()
        }
        if (registerMode) auth.register(name, email, password, done) else auth.login(email, password, done)
    }

    private fun renderLocalData(sheet: LinearLayout) {
        val trip = TripStore(activity).load()
        val checks = SavedReportStore(activity).all()
        val reports = IncidentStore(activity).all()
        sheet.addView(ui.label("On this phone only", top = 26))
        sheet.addView(ui.column().apply {
            background = ui.rounded(R.color.surface, 18, R.color.hairline)
            setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(2))
            layoutParams = ui.params(top = 10)
            listOf(
                Triple(R.drawable.ic2_pin to (R.color.link to R.color.surface_sunken), "Saved trip", trip?.plan?.destination ?: "None"),
                Triple(R.drawable.ic2_shield to (R.color.brand to R.color.brand_tint), "Product checks", checks.size.toString()),
                Triple(R.drawable.ic2_doc to (R.color.caution to R.color.surface_sunken), "Demo reports", reports.size.toString()),
            ).forEachIndexed { index, (art, label, value) ->
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, ui.dp(12), 0, ui.dp(12))
                    if (index > 0) background = android.graphics.drawable.LayerDrawable(arrayOf(
                        android.graphics.drawable.ColorDrawable(ui.color(R.color.hairline)),
                        android.graphics.drawable.ColorDrawable(ui.color(R.color.surface)),
                    )).apply { setLayerInset(1, 0, ui.dp(1), 0, 0) }
                    addView(ui.iconTile(art.first, art.second.first, size = 36, tileRes = art.second.second).apply {
                        background = ui.rounded(art.second.second, 12); setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9))
                    })
                    addView(ui.text(label, 14.5f, R.color.ink).apply { layoutParams = ui.weighted(start = 12) })
                    addView(ui.text(value, 14f, R.color.ink, Typeface.BOLD))
                })
            }
        })
        sheet.addView(ui.textButton("Delete everything on this phone", R.color.danger).apply {
            gravity = Gravity.CENTER
            layoutParams = ui.params(top = 10)
            setOnClickListener {
                AlertDialog.Builder(activity)
                    .setTitle("Delete local data?")
                    .setMessage("This permanently removes your saved trip, saved product checks, and demo incident reports (including their photos) from this phone. It cannot be undone. Offline maps and language packs are kept.")
                    .setPositiveButton("Delete") { _, _ ->
                        TripStore(activity).clear()
                        SavedReportStore(activity).let { s -> s.all().forEach { s.delete(it.id) } }
                        IncidentStore(activity).let { s -> s.all().forEach { s.delete(it.reference) } }
                        Toast.makeText(activity, "Local data deleted", Toast.LENGTH_SHORT).show()
                        render()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        })
        sheet.addView(ImageView(activity).apply {
            setImageResource(R.drawable.scamurai_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = ui.rounded(R.color.ic_launcher_background, 20)
            clipToOutline = true
            setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
            contentDescription = "Scamurai — Travel Safe"
            layoutParams = LinearLayout.LayoutParams(ui.dp(120), ui.dp(128)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = ui.dp(24)
                bottomMargin = ui.dp(8)
            }
        })
    }
}
