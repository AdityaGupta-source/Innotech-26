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
import com.scamurai.app.feature.home.HomeView
import com.scamurai.app.feature.profile.ui.ProfileView
import com.scamurai.app.feature.offline.sync.OfflineSyncWorker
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
    private var home: HomeView? = null
    private var profile: ProfileView? = null
    private var selectedDestination = DESTINATION_HOME

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        screenContainer = findViewById(R.id.screen_container)
        bottomNavigation = findViewById(R.id.bottom_navigation)
        createBottomNavigation()
        if (savedInstanceState == null) com.scamurai.app.core.network.BackendHttp.warmUp()
        OfflineSyncWorker.schedulePeriodicSync(this)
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
        if (destination !in DESTINATION_HOME..DESTINATION_PROFILE) return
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
                if (home == null) {
                    home = HomeView(
                        this,
                        openCheck = { showDestination(DESTINATION_PRODUCT) },
                        openTrip = { showDestination(DESTINATION_TRIP) },
                        openOffline = { showDestination(DESTINATION_OFFLINE) },
                        openSos = { showDestination(DESTINATION_SOS) },
                        openProfile = { showDestination(DESTINATION_PROFILE) },
                    )
                }
                home?.onTabShown()
                screenContainer.addView(home, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            DESTINATION_PROFILE -> {
                if (profile == null) profile = ProfileView(this, onBack = { showDestination(DESTINATION_HOME) })
                profile?.onTabShown()
                screenContainer.addView(profile, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            DESTINATION_PRODUCT -> {
                if (productChecker == null) {
                    productChecker = ProductCheckerView(this, BackendProductAnalysisService())
                }
                productChecker?.onTabShown()
                screenContainer.addView(productChecker, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            DESTINATION_OFFLINE -> {
                if (offlineShield == null) {
                    offlineShield = OfflineShieldView(this).apply {
                        onOpenEmergency = { showDestination(DESTINATION_SOS) }
                    }
                }
                offlineShield?.onTabShown()
                screenContainer.addView(offlineShield, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                offlineShield?.onParentResume()
            }
            DESTINATION_TRIP -> {
                if (tripPlanner == null) {
                    tripPlanner = TripPlannerView(this, onOpenOfflineShield = { showDestination(DESTINATION_OFFLINE) })
                }
                tripPlanner?.onTabShown()
                screenContainer.addView(tripPlanner, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            DESTINATION_SOS -> {
                if (emergency == null) emergency = EmergencyView(this)
                screenContainer.addView(emergency, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                emergency?.onTabShown()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        productChecker?.handleActivityResult(requestCode, resultCode, data)
        tripPlanner?.handleActivityResult(requestCode, resultCode, data)
        emergency?.handleActivityResult(requestCode, resultCode, data)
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
        // Overdue (> 4 h)? Queue a sync that runs as soon as there is internet.
        OfflineSyncWorker.syncIfStale(this)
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

    @Deprecated("Activity back handling for API 23+ without AndroidX")
    override fun onBackPressed() {
        if (selectedDestination != DESTINATION_HOME) {
            showDestination(DESTINATION_HOME)
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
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
        private const val DESTINATION_PROFILE = 5 // opened from the home screen, not the bottom bar
    }
}
