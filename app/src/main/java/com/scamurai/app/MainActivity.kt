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
        applySystemBarInsets()
        if (savedInstanceState == null) com.scamurai.app.core.network.BackendHttp.warmUp()
        OfflineSyncWorker.schedulePeriodicSync(this)
        showDestination(savedInstanceState?.getInt(KEY_DESTINATION, DESTINATION_HOME) ?: DESTINATION_HOME)
    }

    /**
     * Android 15 draws apps edge-to-edge. Keep content below the status bar and lift the
     * bottom navigation above the gesture / button bar, while its colour fills the area behind.
     */
    private fun applySystemBarInsets() {
        val root = findViewById<View>(android.R.id.content).let { (it as ViewGroup).getChildAt(0) }
        val navHeight = dp(68)
        root.setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            val top = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            val bottom = insets.systemWindowInsetBottom
            view.setPadding(0, top, 0, 0)
            bottomNavigation.setPadding(bottomNavigation.paddingLeft, 0, bottomNavigation.paddingRight, bottom)
            bottomNavigation.layoutParams = bottomNavigation.layoutParams.apply { height = navHeight + bottom }
            insets
        }
        root.requestApplyInsets()
    }

    private fun createBottomNavigation() {
        val destinations = listOf(
            NavigationDestination(R.string.home_nav, R.drawable.ic2_home),
            NavigationDestination(R.string.product_check_nav_short, R.drawable.ic2_shield_check),
            NavigationDestination(R.string.trip_nav, R.drawable.ic2_pin),
            NavigationDestination(R.string.offline_nav, R.drawable.ic2_wifi),
            NavigationDestination(R.string.sos_nav, R.drawable.ic2_alert)
        )
        destinations.forEachIndexed { index, destination ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = getDrawable(R.drawable.bg_nav_item)
                contentDescription = getString(destination.labelRes)
                setPadding(0, dp(6), 0, dp(6))
                setOnClickListener { showDestination(index) }
            }
            item.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)

            // Material 3 style: a soft pill behind the selected icon, label underneath.
            val icon = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(30))
                setImageResource(destination.iconRes)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(0, dp(4), 0, dp(4))
            }
            val label = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setText(destination.labelRes)
                textSize = 11.5f
                includeFontPadding = false
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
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
            val isSos = index == DESTINATION_SOS
            val iconColor = getColor(
                when {
                    selected && isSos -> R.color.danger
                    selected -> R.color.brand_deep
                    isSos -> R.color.danger
                    else -> R.color.ink_muted
                }
            )
            views.icon.colorFilter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN)
            views.icon.background = if (selected) {
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(15).toFloat()
                    setColor(getColor(if (isSos) R.color.danger_tint else R.color.brand_tint))
                }
            } else null
            views.label.setTextColor(getColor(if (selected) R.color.ink else R.color.ink_muted))
            views.label.typeface = android.graphics.Typeface.create(if (selected) "sans-serif-medium" else "sans-serif", android.graphics.Typeface.NORMAL)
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
                        planDestination = { place ->
                            showDestination(DESTINATION_TRIP)
                            tripPlanner?.startWith(place)
                        },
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
                        onOpenTrip = { showDestination(DESTINATION_TRIP) }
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
