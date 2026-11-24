package com.scamurai.app.feature.home

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.scamurai.app.R
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.profile.data.AuthRepository
import com.scamurai.app.feature.trip.data.TripStore

/** Landing screen: what Scamurai does, the four features, and the user's current trip. */
class HomeView(
    private val activity: Activity,
    private val openCheck: () -> Unit,
    private val openTrip: () -> Unit,
    private val openOffline: () -> Unit,
    private val openSos: () -> Unit,
    private val openProfile: () -> Unit,
) : FrameLayout(activity) {
    private val ui = Ui(activity)
    private val root = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ui.dp(18), ui.dp(20), ui.dp(18), ui.dp(32))
    }

    init {
        addView(ScrollView(activity).apply {
            isFillViewport = true
            setBackgroundColor(ui.color(R.color.midnight_navy))
            addView(root)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        render()
    }

    fun onTabShown() = render()

    private fun render() {
        root.removeAllViews()
        root.addView(topBar())
        root.addView(ui.text("Travel India with confidence", 26f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = ui.params(top = 22)
        })
        root.addView(ui.body("Check what you buy, plan within budget, stay prepared offline, and get help fast."))

        TripStore(activity).load()?.let { trip ->
            root.addView(ui.card().apply {
                addView(ui.label("Your trip", top = 0))
                addView(ui.title("${trip.plan.destination} · ${trip.plan.days} day(s)").apply { layoutParams = ui.params(top = 6) })
                val first = trip.plan.itinerary.firstOrNull()
                if (first != null) addView(ui.body("Day 1: ${first.title}"))
                addView(ui.button("View offline", primary = true).apply { setOnClickListener { openOffline() } })
            })
        }

        root.addView(ui.label("What Scamurai does", top = 22))
        root.addView(featureCard(
            R.drawable.ic_product_check, R.color.electric_green,
            "Product Check", "Ask the right questions before you pay for silk, gems, pashmina or electronics.",
            "Start a check", openCheck,
        ))
        root.addView(featureCard(
            R.drawable.ic_trip, R.color.accent_blue,
            "Trip Planner", "A day-by-day plan with a clear budget split and honest price estimates.",
            "Plan a trip", openTrip,
        ))
        root.addView(featureCard(
            R.drawable.ic_offline, R.color.info_lavender,
            "Offline Shield", "Maps, translation, scam alerts and your trip — all without internet.",
            "Open", openOffline,
        ))
        root.addView(featureCard(
            R.drawable.ic_sos, R.color.danger_coral,
            "Emergency & Police", "Call 112, helplines, nearby police and a report you can show officers.",
            "Get help", openSos,
        ))

        root.addView(ui.card().apply {
            val row = ui.row().apply { (layoutParams as LinearLayout.LayoutParams).topMargin = 0 }
            row.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ui.weighted()
                addView(ui.text("In danger?", 16f, R.color.text_white, Typeface.BOLD))
                addView(ui.body("112 works anywhere in India.", top = 4))
            })
            row.addView(ui.button("Call 112", danger = true).apply {
                layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, ui.dp(48))
                setOnClickListener {
                    try {
                        activity.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))
                    } catch (_: Exception) {
                        Toast.makeText(activity, "No phone dialer on this device.", Toast.LENGTH_LONG).show()
                    }
                }
            })
            addView(row)
        })

        root.addView(ui.body("Coming later: auto-rickshaw fare checks and restaurant bill checks.", top = 18).apply {
            gravity = Gravity.CENTER
            textSize = 12f
        })
    }

    private fun topBar(): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_shield)
            layoutParams = LinearLayout.LayoutParams(ui.dp(30), ui.dp(30))
        })
        addView(ui.text("Scamurai", 20f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = ui.weighted(start = 10)
        })
        val account = AuthRepository(activity).let { if (it.isSignedIn) it.account else null }
        addView(ui.text(account?.displayName?.firstOrNull()?.uppercase() ?: "Sign in", 13f,
            if (account != null) R.color.dark_icon else R.color.text_white, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            minWidth = ui.dp(36)
            minHeight = ui.dp(36)
            setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
            background = GradientDrawable().apply {
                cornerRadius = ui.dp(18).toFloat()
                if (account != null) setColor(ui.color(R.color.electric_green)) else {
                    setColor(ui.color(R.color.card_navy))
                    setStroke(ui.dp(1), ui.color(R.color.border_gray))
                }
            }
            contentDescription = "Profile"
            isClickable = true
            setOnClickListener { openProfile() }
        })
    }

    private fun featureCard(icon: Int, tint: Int, title: String, description: String, action: String, onClick: () -> Unit): View =
        ui.card().apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            val row = ui.row().apply { (layoutParams as LinearLayout.LayoutParams).topMargin = 0; gravity = Gravity.TOP }
            row.addView(ImageView(activity).apply {
                setImageResource(icon)
                setColorFilter(ui.color(tint))
                setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9))
                background = GradientDrawable().apply {
                    cornerRadius = ui.dp(12).toFloat()
                    setColor(ui.color(R.color.surface_elevated))
                }
                layoutParams = LinearLayout.LayoutParams(ui.dp(42), ui.dp(42))
            })
            row.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ui.weighted(start = 14)
                addView(ui.text(title, 16f, R.color.text_white, Typeface.BOLD))
                addView(ui.body(description, top = 5))
                addView(ui.text("$action  ›", 13f, tint, Typeface.BOLD).apply { layoutParams = ui.params(top = 10) })
            })
            addView(row)
        }
}
