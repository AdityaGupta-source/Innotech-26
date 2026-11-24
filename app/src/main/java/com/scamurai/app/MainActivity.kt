package com.scamurai.app

import android.app.Activity
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.scamurai.app.feature.emergency.ui.EmergencyView
import com.scamurai.app.feature.offline.ui.OfflineShieldView
import com.scamurai.app.feature.productcheck.data.BackendProductAnalysisService
import com.scamurai.app.feature.productcheck.ui.ProductCheckerView
import com.scamurai.app.feature.trip.ui.TripPlannerView

class MainActivity : Activity() {
    private lateinit var screenContainer: FrameLayout
    private lateinit var bottomNavigation: LinearLayout
    private val navigationItems = mutableListOf<LinearLayout>()
    private var productChecker: ProductCheckerView? = null
    private var offlineShield: OfflineShieldView? = null
    private var tripPlanner: TripPlannerView? = null
    private var emergency: EmergencyView? = null
    private var selectedDestination = DESTINATION_HOME

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        screenContainer = findViewById(R.id.screen_container)
        bottomNavigation = findViewById(R.id.bottom_navigation)
        createBottomNavigation()
        showDestination(savedInstanceState?.getInt(KEY_DESTINATION, DESTINATION_HOME) ?: DESTINATION_HOME)
    }

    private fun createBottomNavigation() {
        val destinations = listOf(
            NavigationDestination(R.string.home_nav, R.drawable.ic_home),
            NavigationDestination(R.string.product_check_nav_short, R.drawable.ic_product_check),
            NavigationDestination(R.string.trip_nav, R.drawable.ic_trip),
            NavigationDestination(R.string.offline_nav, R.drawable.ic_offline),
            NavigationDestination(R.string.sos_nav, R.drawable.ic_sos)
        )
        destinations.forEachIndexed { index, destination ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = getDrawable(R.drawable.bg_nav_item)
                contentDescription = getString(destination.labelRes)
                setPadding(dp(4), dp(3), dp(4), dp(2))
                setOnClickListener { showDestination(index) }
            }
            item.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            }

            val icon = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
                setImageResource(destination.iconRes)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
            val label = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setText(destination.labelRes)
                textSize = 10f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                includeFontPadding = false
                gravity = Gravity.CENTER
                setPadding(0, dp(2), 0, 0)
            }
            item.addView(icon)
            item.addView(label)
            item.tag = NavigationViews(icon, label)
            navigationItems += item
            bottomNavigation.addView(item)
        }
    }

    private fun showDestination(destination: Int) {
        if (destination !in DESTINATION_HOME..DESTINATION_SOS) return
        val previousDestination = selectedDestination
        if (previousDestination == DESTINATION_OFFLINE && destination != DESTINATION_OFFLINE) {
            offlineShield?.onParentPause()
        }
        selectedDestination = destination
        navigationItems.forEachIndexed { index, item ->
            val selected = index == destination
            item.isSelected = selected
            val views = item.tag as NavigationViews
            val activeColor = if (index == DESTINATION_SOS) R.color.danger_coral else R.color.electric_green
            val color = getColor(if (selected) activeColor else R.color.muted_gray)
            views.icon.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            views.label.setTextColor(color)
        }

        screenContainer.removeAllViews()
        when (destination) {
            DESTINATION_HOME -> {
                val home = LayoutInflater.from(this).inflate(R.layout.home_content, screenContainer, false)
                home.findViewById<TextView>(R.id.home_scan_button)?.apply {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { showDestination(DESTINATION_PRODUCT) }
                }
                home.findViewById<View>(R.id.card_bill_check)?.apply {
                    setOnClickListener { showDestination(DESTINATION_PRODUCT) }
                }
                home.findViewById<View>(R.id.card_mrp_check)?.apply {
                    setOnClickListener { showDestination(DESTINATION_PRODUCT) }
                }
                home.findViewById<View>(R.id.card_auto_fare)?.apply {
                    setOnClickListener { showDestination(DESTINATION_OFFLINE) }
                }
                screenContainer.addView(home)
            }
            DESTINATION_PRODUCT -> {
                if (productChecker == null) {
                    productChecker = ProductCheckerView(this, BackendProductAnalysisService())
                }
                screenContainer.addView(productChecker, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            DESTINATION_OFFLINE -> {
                if (offlineShield == null) {
                    offlineShield = OfflineShieldView(this).apply {
                        onOpenEmergency = { showDestination(DESTINATION_SOS) }
                    }
                }
                offlineShield?.refreshSavedTrip()
                screenContainer.addView(offlineShield, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                offlineShield?.onParentResume()
            }
            DESTINATION_TRIP -> {
                if (tripPlanner == null) {
                    tripPlanner = TripPlannerView(this, onOpenOfflineShield = { showDestination(DESTINATION_OFFLINE) })
                }
                screenContainer.addView(tripPlanner, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            DESTINATION_SOS -> {
                // Recreate so offline police data and saved reports are always current.
                emergency = EmergencyView(this)
                screenContainer.addView(emergency, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        }
    }

    private fun createPlaceholder(titleRes: Int): View = ScrollView(this).apply {
        setBackgroundColor(getColor(R.color.midnight_navy))
        isFillViewport = true
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(32), dp(32), dp(32))
            addView(TextView(context).apply {
                text = getString(titleRes)
                textSize = 28f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.text_white))
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = getString(R.string.section_not_implemented)
                textSize = 15f
                setTextColor(getColor(R.color.muted_gray))
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, 0)
            })
        }, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        productChecker?.handleActivityResult(requestCode, resultCode, data)
        tripPlanner?.handleActivityResult(requestCode, resultCode, data)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        offlineShield?.handleRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    override fun onResume() {
        super.onResume()
        offlineShield?.onParentResume()
    }

    override fun onPause() {
        super.onPause()
        offlineShield?.onParentPause()
    }

    override fun onDestroy() {
        offlineShield?.shutdownVoiceServices()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_DESTINATION, selectedDestination)
        super.onSaveInstanceState(outState)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class NavigationDestination(val labelRes: Int, val iconRes: Int)
    private data class NavigationViews(val icon: ImageView, val label: TextView)

    companion object {
        private const val KEY_DESTINATION = "selected_destination"
        private const val DESTINATION_HOME = 0
        private const val DESTINATION_PRODUCT = 1
        private const val DESTINATION_TRIP = 2
        private const val DESTINATION_OFFLINE = 3
        private const val DESTINATION_SOS = 4
    }
}
