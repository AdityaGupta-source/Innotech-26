package com.scamurai.app.feature.offline.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.scamurai.app.R
import com.scamurai.app.feature.offline.data.*
import android.view.MotionEvent
import android.widget.HorizontalScrollView
import com.scamurai.app.feature.offline.data.SafetyMarker
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OfflineShieldView(context: Context) : ScrollView(context) {
    private val density = resources.displayMetrics.density
    private val repository = OfflineShieldRepository(context)
    private val translationService = OfflineTranslationService()
    private val mapManager = OfflineMapManager(context)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val rootLayout = LinearLayout(context)
    private var activeRegion: DestinationRegion = repository.getStoredRegion() ?: repository.allRegions.first()
    private val downloadedModelCodes = mutableSetOf<String>()

    private var isLocating = false
    private var isMapDownloading = false
    private var mapDownloadPercent = 0
    private var mapDownloadStatusText = ""
    private var selectedMarker: SafetyMarker? = null
    private val downloadingLanguageCodes = mutableSetOf<String>()
    private var isTranslating = false
    private var isSyncing = false
    private var isPickingLocation = false

    private var translationSourceLang = "en"
    private var translationTargetLang = "mr"
    private var translationResultText = ""

    private var embeddedMapView: MapView? = null
    private var isMapExpanded = false

    init {
        setBackgroundColor(color(R.color.midnight_navy))
        isFillViewport = true
        clipToPadding = false
        setPadding(dp(18), dp(20), dp(18), dp(32))
        // Ensure the ScrollView does not steal focus from child buttons
        descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        isClickable = false
        isFocusable = false

        rootLayout.orientation = LinearLayout.VERTICAL
        addView(rootLayout, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        loadDownloadedModels()
        render()
    }

    private fun loadDownloadedModels() {
        translationService.getDownloadedModelCodes { codes ->
            downloadedModelCodes.addAll(codes)
            render()
        }
    }

    private fun render() {
        rootLayout.removeAllViews()
        rootLayout.addView(buildHeader())
        rootLayout.addView(space(18))

        // Full offline suite is directly available
        rootLayout.addView(buildStatusBadgeCard())
        rootLayout.addView(space(14))

        // STEP 2: Location and Destination Region Card
        rootLayout.addView(buildLocationCard())
        rootLayout.addView(space(14))

        // STEP 3: Offline Map & Local Safety Downloads
        rootLayout.addView(buildMapAndSafetyCard())
        rootLayout.addView(space(14))

        // STEP 3 & 4: Regional Language Packs & Full Offline Translation
        rootLayout.addView(buildLanguagePacksCard())
        rootLayout.addView(space(14))
        rootLayout.addView(buildOfflineTranslatorCard())
        rootLayout.addView(space(14))

        // STEP 6: Hourly Synchronization Status
        rootLayout.addView(buildSyncCard())
        rootLayout.addView(space(14))

        // Emergency Assistance & Demo Incident Report
        rootLayout.addView(buildEmergencyCard())
        rootLayout.addView(space(14))
        rootLayout.addView(buildIncidentReportCard())
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // HEADER & STATUS
    // ─────────────────────────────────────────────────────────────────────────────

    private fun buildHeader(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badge = ImageView(context).apply {
            setImageResource(R.drawable.ic_shield)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = getDrawable(R.drawable.bg_shield_badge)
            contentDescription = "Scamurai Shield"
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(44), dp(44)))

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        titleCol.addView(textView("Offline Shield", 22f, R.color.text_white, Typeface.BOLD))
        titleCol.addView(textView("On-device protection & full offline translation", 12f, R.color.muted_gray))
        row.addView(titleCol)

        return row
    }

    private fun buildStatusBadgeCard(): View = card().apply {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(textView("OFFLINE SHIELD ACTIVE", 11f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        col.addView(textView("Local safety & translation ready on-device", 14f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, top = 2)
        })
        row.addView(col)

        val modePill = TextView(context).apply {
            text = "⚡ Zero Data"
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.electric_green))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#152E28"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), color(R.color.electric_green))
            }
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        row.addView(modePill)

        addView(row)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // STEP 2: FETCH USER CURRENT LOCATION
    // ─────────────────────────────────────────────────────────────────────────────

    private fun buildLocationCard(): View = card().apply {
        addView(textView("CURRENT DESTINATION PACK", 11f, R.color.accent_blue, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })

        addView(textView(activeRegion.regionTitle, 18f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })

        addView(textView(activeRegion.description, 13f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 4)
        })

        val coordsText = "Coordinates: ${String.format(Locale.US, "%.4f", activeRegion.centerLatitude)}° N, ${String.format(Locale.US, "%.4f", activeRegion.centerLongitude)}° E"
        addView(textView(coordsText, 11.5f, R.color.muted_gray).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })

        addView(textView("Select Tourist Destination Pack:", 12f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        })

        val selectPackRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = getDrawable(R.drawable.bg_secondary_action)?.mutate()
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
            isClickable = true
            isFocusable = true
            setOnClickListener { showTouristDestinationPicker() }
        }
        val packIcon = textView("🏛️", 18f, R.color.electric_green)
        val packTextCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            }
        }
        packTextCol.addView(textView(activeRegion.regionTitle, 14f, R.color.text_white, Typeface.BOLD))
        packTextCol.addView(textView("Tap to choose a destination or any custom location", 11.5f, R.color.muted_gray))

        val changePill = TextView(context).apply {
            text = "Change ▼"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.electric_green))
        }
        selectPackRow.addView(packIcon)
        selectPackRow.addView(packTextCol)
        selectPackRow.addView(changePill)
        addView(selectPackRow)

        if (isLocating) {
            val progressRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 12)
            }
            progressRow.addView(ProgressBar(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            })
            progressRow.addView(textView("Fetching your GPS/network location…", 13f, R.color.electric_green).apply {
                layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, start = 10)
            })
            addView(progressRow)
        } else {
            val buttonRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 12)
            }

            val locateBtn = actionButton("Update from Location", R.drawable.ic_product_check).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
                setOnClickListener { requestLocationAndDetectRegion() }
            }
            buttonRow.addView(locateBtn)

            addView(buttonRow)
        }
    }

    private fun requestLocationAndDetectRegion() {
        val fineLocationPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarseLocationPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)

        if (fineLocationPermission != PackageManager.PERMISSION_GRANTED && coarseLocationPermission != PackageManager.PERMISSION_GRANTED) {
            val activity = context as? Activity
            if (activity != null) {
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    REQUEST_CODE_LOCATION
                )
            } else {
                Toast.makeText(context, "Location permission is required to detect destination.", Toast.LENGTH_LONG).show()
            }
            return
        }

        // Permission granted - obtain actual location
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (locationManager == null) {
            Toast.makeText(context, "Location service is unavailable on this device.", Toast.LENGTH_LONG).show()
            return
        }

        val isGpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        val isNetworkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)

        if (!isGpsEnabled && !isNetworkEnabled) {
            Toast.makeText(context, "Location services are turned off. Please turn on GPS or Location in Android Settings.", Toast.LENGTH_LONG).show()
            return
        }

        isLocating = true
        render()

        val lastGps = if (isGpsEnabled) locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER) else null
        val lastNetwork = if (isNetworkEnabled) locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) else null
        val bestLocation = lastGps ?: lastNetwork

        if (bestLocation != null && (System.currentTimeMillis() - bestLocation.time) < 1000 * 60 * 15) {
            applyDetectedLocation(bestLocation)
            return
        }

        // Request single location update
        val provider = if (isGpsEnabled) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                locationManager.removeUpdates(this)
                applyDetectedLocation(location)
            }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {
                locationManager.removeUpdates(this)
                isLocating = false
                render()
            }
        }

        try {
            locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            // Timeout safety after 10 seconds
            mainHandler.postDelayed({
                locationManager.removeUpdates(listener)
                if (isLocating) {
                    if (bestLocation != null) {
                        applyDetectedLocation(bestLocation)
                    } else {
                        isLocating = false
                        Toast.makeText(context, "Could not acquire precise GPS fix. Using default region.", Toast.LENGTH_SHORT).show()
                        render()
                    }
                }
            }, 10_000)
        } catch (_: SecurityException) {
            isLocating = false
            render()
        }
    }

    private fun applyDetectedLocation(location: Location) {
        var localityName = ""
        try {
            val geocoder = android.location.Geocoder(context, Locale.getDefault())
            val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
            if (!addresses.isNullOrEmpty()) {
                val addr = addresses[0]
                localityName = addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: ""
            }
        } catch (_: Exception) {}

        val title = if (localityName.isNotBlank()) "My Area ($localityName)" else "My GPS Location"
        val state = if (localityName.isNotBlank()) localityName else null
        applyLocationSelection(
            location = location,
            regionId = "user_gps_current",
            title = title,
            stateName = state,
            sourceDescription = "Live local radius centered on your GPS position"
        )
    }

    private fun applyCustomLocation(latitude: Double, longitude: Double, placeName: String) {
        val location = Location("manual_selection").apply {
            this.latitude = latitude
            this.longitude = longitude
        }
        applyLocationSelection(
            location = location,
            regionId = "user_custom_location",
            title = placeName.trim().ifBlank { "Selected location" }.take(100),
            stateName = "Custom location",
            sourceDescription = "Custom location selected manually"
        )
    }

    private fun applyLocationSelection(
        location: Location,
        regionId: String,
        title: String,
        stateName: String?,
        sourceDescription: String
    ) {
        val nearest = repository.resolveRegionFromLocation(location)
        val state = stateName ?: nearest.stateName
        val userRegion = DestinationRegion(
            id = regionId,
            stateName = state,
            regionTitle = title,
            description = "$sourceDescription (${String.format(Locale.US, "%.4f°N, %.4f°E", location.latitude, location.longitude)}). Offline safety directory & street tiles.",
            centerLatitude = location.latitude,
            centerLongitude = location.longitude,
            boundingBox = GeoBoundingBox(
                minLat = location.latitude - 0.20,
                maxLat = location.latitude + 0.20,
                minLon = location.longitude - 0.20,
                maxLon = location.longitude + 0.20
            ),
            supportedLanguages = nearest.supportedLanguages,
            emergencyContacts = nearest.emergencyContacts,
            scamAdvisories = nearest.scamAdvisories,
            markers = listOf(
                SafetyMarker(
                    if (regionId == "user_custom_location") "Selected Location" else "My Current Position",
                    if (regionId == "user_custom_location") "Chosen manually by the user" else "Detected via GPS / Network location",
                    location.latitude,
                    location.longitude,
                    "police"
                )
            ) + nearest.markers,
            versionHash = "$regionId-${System.currentTimeMillis()}"
        )

        activeRegion = userRegion
        repository.saveStoredRegion(userRegion)
        selectedMarker = null
        isLocating = false

        nearest.supportedLanguages.find { it.isPrimary }?.let {
            translationTargetLang = it.code
        }

        Toast.makeText(context, "Location updated: $title. Ready to download map for your area!", Toast.LENGTH_LONG).show()
        render()
    }

    private fun showTouristDestinationPicker() {
        val destinations = repository.allRegions
        val items = destinations.map { region ->
            val icon = when (region.id) {
                "delhi_ncr" -> "🏛️"
                "uttar_pradesh_agra" -> "🕌"
                "rajasthan_jaipur" -> "🏰"
                "maharashtra_mumbai" -> "⛵"
                "goa_coastal" -> "🌊"
                "jammu_kashmir" -> "🏔️"
                "uttar_pradesh_varanasi" -> "🕉️"
                "kerala_kochi" -> "🌴"
                "punjab_amritsar" -> "🛕"
                "karnataka_bengaluru" -> "💻"
                else -> "📍"
            }
            "$icon ${region.regionTitle} (${region.stateName})"
        }.toMutableList()

        // The built-in packs are useful shortcuts, but users can also choose any
        // place by searching for an address or entering exact coordinates.
        items.add(0, "📍 Choose any location…")

        android.app.AlertDialog.Builder(context)
            .setTitle("Select Tourist Destination Pack")
            .setItems(items.toTypedArray()) { dialog, which ->
                if (which == 0) {
                    dialog.dismiss()
                    // Open after the list dialog closes so the custom form is on top.
                    post { showCustomLocationDialog() }
                } else {
                    val chosen = destinations[which - 1]
                    activeRegion = chosen
                    repository.saveStoredRegion(chosen)
                    selectedMarker = null
                    chosen.supportedLanguages.firstOrNull { it.isPrimary }?.let {
                        translationTargetLang = it.code
                    }
                    Toast.makeText(context, "Selected ${chosen.regionTitle}", Toast.LENGTH_SHORT).show()
                    render()
                    dialog.dismiss()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCustomLocationDialog() {
        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), 0)
        }

        val locationInput = editText("Place name or address (e.g. Goa Airport)", false).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(50), bottom = 8)
        }
        form.addView(locationInput)
        form.addView(textView(
            "Search for a place, or enter coordinates below for an exact point. Address search may need internet access.",
            11.5f,
            R.color.muted_gray
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, bottom = 8)
        })

        val coordinatesRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val latitudeInput = editText("Latitude", false).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or
                android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                marginEnd = dp(4)
            }
        }
        val longitudeInput = editText("Longitude", false).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or
                android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                marginStart = dp(4)
            }
        }
        coordinatesRow.addView(latitudeInput)
        coordinatesRow.addView(longitudeInput)
        form.addView(coordinatesRow)

        val dialog = android.app.AlertDialog.Builder(context)
            .setTitle("Choose Any Location")
            .setView(form)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Use location", null)
            .create()

        dialog.setOnShowListener {
            val useLocationButton = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
            useLocationButton.setOnClickListener {
                val latitudeText = latitudeInput.text.toString().trim()
                val longitudeText = longitudeInput.text.toString().trim()
                val hasLatitude = latitudeText.isNotBlank()
                val hasLongitude = longitudeText.isNotBlank()

                if (hasLatitude != hasLongitude) {
                    Toast.makeText(context, "Enter both latitude and longitude, or leave both blank.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }

                if (hasLatitude && hasLongitude) {
                    val latitude = latitudeText.toDoubleOrNull()
                    val longitude = longitudeText.toDoubleOrNull()
                    if (latitude == null || longitude == null || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
                        Toast.makeText(context, "Enter valid coordinates: latitude -90 to 90, longitude -180 to 180.", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }

                    val placeName = locationInput.text.toString().trim().ifBlank { "Selected location" }
                    applyCustomLocation(latitude, longitude, placeName)
                    dialog.dismiss()
                    return@setOnClickListener
                }

                val query = locationInput.text.toString().trim()
                if (query.isBlank()) {
                    Toast.makeText(context, "Enter a place name, address, or coordinates.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (isPickingLocation) return@setOnClickListener

                isPickingLocation = true
                useLocationButton.isEnabled = false
                useLocationButton.text = "Searching…"
                Thread {
                    val address = try {
                        android.location.Geocoder(context, Locale.getDefault())
                            .getFromLocationName(query, 1)
                            ?.firstOrNull()
                    } catch (_: Exception) {
                        null
                    }
                    mainHandler.post {
                        isPickingLocation = false
                        if (!dialog.isShowing) return@post
                        useLocationButton.isEnabled = true
                        useLocationButton.text = "Use location"
                        if (address == null) {
                            Toast.makeText(context, "Location not found. Try a more specific address or enter coordinates.", Toast.LENGTH_LONG).show()
                        } else {
                            val placeName = (address.getAddressLine(0)
                                ?: address.locality
                                ?: address.adminArea
                                ?: query).trim()
                            applyCustomLocation(address.latitude, address.longitude, placeName)
                            dialog.dismiss()
                        }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    fun handleRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == REQUEST_CODE_LOCATION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                requestLocationAndDetectRegion()
            } else {
                Toast.makeText(context, "Location permission denied. You can still use the stored destination pack.", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // STEP 3: OFFLINE MAPS & LOCAL DESTINATION INFORMATION
    // ─────────────────────────────────────────────────────────────────────────────

    private fun buildMapAndSafetyCard(): View = card().apply {
        addView(textView("OFFLINE MAP & SAFETY DIRECTORY", 11f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })

        addView(textView("Interactive Offline Map", 17f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })

        val isMapReady = repository.isMapDownloaded(activeRegion.id)
        val statusText = if (isMapReady) "✓ Map resources stored locally on device" else "Download local OpenStreetMap tiles & safety markers for ${activeRegion.stateName}"
        val statusColor = if (isMapReady) R.color.electric_green else R.color.muted_gray
        addView(textView(statusText, 12.5f, statusColor).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 2)
        })

        if (!isMapReady) {
            if (isMapDownloading) {
                // Show real download progress container
                val progressCard = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#1E293B"))
                        cornerRadius = dp(10).toFloat()
                        setStroke(dp(1), Color.parseColor("#334155"))
                    }
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 12)
                }

                val titleRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                titleRow.addView(textView("📥 Downloading Offline Map Pack", 14f, R.color.text_white, Typeface.BOLD).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                })
                titleRow.addView(textView("$mapDownloadPercent%", 14f, R.color.electric_green, Typeface.BOLD))
                progressCard.addView(titleRow)

                val progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    isIndeterminate = false
                    max = 100
                    progress = mapDownloadPercent
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(8), top = 10, bottom = 8)
                    progressDrawable?.setTint(color(R.color.electric_green))
                }
                progressCard.addView(progressBar)

                progressCard.addView(textView(
                    if (mapDownloadStatusText.isNotBlank()) mapDownloadStatusText else "Caching OpenStreetMap street tiles for ${activeRegion.regionTitle}…",
                    12f,
                    R.color.muted_gray
                ))

                addView(progressCard)
            } else {
                val downloadMapBtn = actionButton(
                    "Download Offline Map Pack (18.4 MB)",
                    R.drawable.ic_product_check,
                    isPrimary = true
                ).apply {
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(46), top = 12)
                    isEnabled = !isMapDownloading
                    setOnClickListener {
                        isMapDownloading = true
                        mapDownloadPercent = 0
                        mapDownloadStatusText = "Checking internet connection…"
                        render()

                        val downloadRegion = activeRegion
                        mapManager.downloadRegionTilesAsync(
                            downloadRegion,
                            onProgress = { pct, current, total ->
                                mapDownloadPercent = pct
                                mapDownloadStatusText = "Caching street tiles: $current of $total ($pct%)"
                                post { render() }
                            },
                            onComplete = { success, error ->
                                isMapDownloading = false
                                repository.setMapDownloaded(downloadRegion.id, success)
                                post {
                                    if (success) {
                                        Toast.makeText(context, "Map cached! Full offline navigation ready for ${downloadRegion.regionTitle}.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(
                                            context,
                                            error ?: "Could not download the map. Check your internet connection and try again.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                    render()
                                }
                            }
                        )
                    }
                }
                addView(downloadMapBtn)
            }
        } else {
            // Header actions row: Status, Update, Clear cache
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
            }
            headerRow.addView(textView("🗺️ Live Map Active", 13f, R.color.electric_green, Typeface.BOLD).apply {
                layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            })

            val reDownloadBtn = TextView(context).apply {
                text = "🔄 Update"
                textSize = 11.5f
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#334155"))
                    cornerRadius = dp(6).toFloat()
                }
                setPadding(dp(10), dp(5), dp(10), dp(5))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    repository.setMapDownloaded(activeRegion.id, false)
                    isMapDownloading = true
                    mapDownloadPercent = 0
                    mapDownloadStatusText = "Checking internet connection…"
                    render()

                    val downloadRegion = activeRegion
                    mapManager.downloadRegionTilesAsync(
                        downloadRegion,
                        onProgress = { pct, current, total ->
                            mapDownloadPercent = pct
                            mapDownloadStatusText = "Re-caching tiles: $current of $total ($pct%)"
                            post { render() }
                        },
                        onComplete = { success, error ->
                            isMapDownloading = false
                            repository.setMapDownloaded(downloadRegion.id, success)
                            post {
                                if (success) {
                                    Toast.makeText(context, "Tiles updated successfully!", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        error ?: "Could not update the map. Check your internet connection and try again.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                render()
                            }
                        }
                    )
                }
            }
            headerRow.addView(reDownloadBtn)

            val clearBtn = TextView(context).apply {
                text = "🗑️ Clear"
                textSize = 11.5f
                setTextColor(Color.parseColor("#F87171"))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#334155"))
                    cornerRadius = dp(6).toFloat()
                }
                setPadding(dp(10), dp(5), dp(10), dp(5))
                layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, start = 8)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    mapManager.clearCache()
                    repository.setMapDownloaded(activeRegion.id, false)
                    selectedMarker = null
                    Toast.makeText(context, "Map cache cleared", Toast.LENGTH_SHORT).show()
                    render()
                }
            }
            headerRow.addView(clearBtn)
            addView(headerRow)

            // Horizontal chips for quick POI selection & camera navigation
            val chipsScroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10, bottom = 10)
            }
            val chipsLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            // Center city chip
            val centerChip = createFilterChip("🎯 Center City", isSelected = (selectedMarker == null)) {
                selectedMarker = null
                embeddedMapView?.controller?.animateTo(GeoPoint(activeRegion.centerLatitude, activeRegion.centerLongitude))
                embeddedMapView?.controller?.setZoom(13.5)
                render()
            }
            chipsLayout.addView(centerChip)

            // Marker chips
            for (marker in activeRegion.markers) {
                val icon = when (marker.type) {
                    "police" -> "👮"
                    "verified_desk" -> "🛡️"
                    "hospital" -> "✚"
                    else -> "★"
                }
                val chipText = "$icon ${marker.title.take(16)}"
                val isSelected = (selectedMarker?.title == marker.title)
                val chip = createFilterChip(chipText, isSelected) {
                    selectedMarker = marker
                    embeddedMapView?.controller?.animateTo(GeoPoint(marker.latitude, marker.longitude))
                    embeddedMapView?.controller?.setZoom(15.5)
                    render()
                }
                chipsLayout.addView(chip)
            }
            chipsScroll.addView(chipsLayout)
            addView(chipsScroll)

            // Render interactive OSMDroid Map Frame
            val mapHeight = if (isMapExpanded) dp(420) else dp(300)
            val mapContainer = FrameLayout(context).apply {
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, mapHeight, top = 4)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1E293B"))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), color(R.color.border_gray))
                }
            }

            try {
                val mapView = mapManager.createMapView(activeRegion, onMarkerClicked = { clickedMarker ->
                    selectedMarker = clickedMarker
                    render()
                })
                embeddedMapView = mapView

                // Prevent parent ScrollView from hijacking pan/zoom gestures
                mapView.setOnTouchListener { v, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    false
                }
                mapContainer.addView(mapView)

                // Overlay pill showing map status
                val offlinePill = TextView(context).apply {
                    text = "🗺️ ${activeRegion.regionTitle} (Offline Ready)"
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#D90F172A"))
                        cornerRadius = dp(6).toFloat()
                    }
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    layoutParams = FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                        gravity = Gravity.TOP or Gravity.START
                        topMargin = dp(10)
                        marginStart = dp(10)
                    }
                }
                mapContainer.addView(offlinePill)

                // Expand / Contract button
                val expandBtn = TextView(context).apply {
                    text = if (isMapExpanded) "⤢ Shrink" else "⤢ Expand"
                    textSize = 11f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#D90F172A"))
                        cornerRadius = dp(6).toFloat()
                    }
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        isMapExpanded = !isMapExpanded
                        render()
                    }
                    layoutParams = FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                        gravity = Gravity.TOP or Gravity.END
                        topMargin = dp(10)
                        marginEnd = dp(10)
                    }
                }
                mapContainer.addView(expandBtn)

            } catch (e: Exception) {
                mapContainer.addView(textView("Map renderer error: ${e.message}", 12f, R.color.muted_gray))
            }

            addView(mapContainer)

            // If a POI marker is selected, show an info card right below map
            val currMarker = selectedMarker
            if (currMarker != null) {
                val poiCard = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#1E293B"))
                        cornerRadius = dp(10).toFloat()
                        setStroke(dp(1), Color.parseColor("#38BDF8"))
                    }
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
                }

                val poiHeader = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val icon = when (currMarker.type) {
                    "police" -> "👮 POLICE STATION"
                    "verified_desk" -> "🛡️ VERIFIED DESK"
                    "hospital" -> "✚ EMERGENCY HOSPITAL"
                    else -> "★ SAFETY DESK"
                }
                poiHeader.addView(textView(icon, 11f, R.color.electric_green, Typeface.BOLD).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                })

                val dismissBtn = TextView(context).apply {
                    text = "✕"
                    textSize = 14f
                    setTextColor(color(R.color.muted_gray))
                    setPadding(dp(8), 0, dp(4), 0)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        selectedMarker = null
                        render()
                    }
                }
                poiHeader.addView(dismissBtn)
                poiCard.addView(poiHeader)

                poiCard.addView(textView(currMarker.title, 14.5f, R.color.text_white, Typeface.BOLD).apply {
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 4)
                })

                poiCard.addView(textView(currMarker.description, 12.5f, R.color.muted_gray).apply {
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 2)
                })

                val poiActionRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
                }

                val phoneInDesc = Regex("""\+?\d[\d\s\-]{7,}\d""").find(currMarker.description)?.value
                if (phoneInDesc != null) {
                    val callBtn = TextView(context).apply {
                        text = "📞 Call $phoneInDesc"
                        textSize = 12f
                        setTextColor(Color.WHITE)
                        setTypeface(typeface, Typeface.BOLD)
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#2563EB"))
                            cornerRadius = dp(6).toFloat()
                        }
                        setPadding(dp(12), dp(6), dp(12), dp(6))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { dialContact(phoneInDesc) }
                    }
                    poiActionRow.addView(callBtn)
                }

                val centerBtn = TextView(context).apply {
                    text = "🎯 Center on Marker"
                    textSize = 12f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#334155"))
                        cornerRadius = dp(6).toFloat()
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, start = 8)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        embeddedMapView?.controller?.animateTo(GeoPoint(currMarker.latitude, currMarker.longitude))
                        embeddedMapView?.controller?.setZoom(16.0)
                    }
                }
                poiActionRow.addView(centerBtn)

                poiCard.addView(poiActionRow)
                addView(poiCard)
            }
        }

        // Local Safety Advisories Section
        addView(textView("Local Safety Advisories & Scam Bulletins", 15f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 16)
        })
        activeRegion.scamAdvisories.forEach { advisory ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
            }
            row.addView(textView("⚠️", 12f, R.color.warning_amber))
            row.addView(textView(advisory, 12.5f, R.color.text_white).apply {
                setLineSpacing(dp(2).toFloat(), 1f)
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, start = 8)
            })
            addView(row)
        }

        // Emergency Contacts Section
        addView(textView("Local Police & Tourist Desks (Tap to Call)", 15f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 14)
        })
        activeRegion.emergencyContacts.forEach { contact ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                background = getDrawable(R.drawable.bg_secondary_action)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
                setOnClickListener { dialContact(contact) }
            }
            row.addView(textView("📞", 13f, R.color.accent_blue))
            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(10)
                }
            }
            textCol.addView(textView(contact, 12.5f, R.color.text_white, Typeface.BOLD))
            textCol.addView(textView("Tap to call", 10.5f, R.color.electric_green))
            row.addView(textCol)
            addView(row)
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // STEP 3 & 4: REGIONAL LANGUAGES & COMPLETE OFFLINE TRANSLATION
    // ─────────────────────────────────────────────────────────────────────────────

    private fun buildLanguagePacksCard(): View = card().apply {
        addView(textView("REGIONAL LANGUAGE RESOURCES", 11f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        addView(textView(
            "Download On-Device Language Models",
            17f,
            R.color.text_white,
            Typeface.BOLD
        ).apply { layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6) })

        addView(textView(
            "Languages relevant to ${activeRegion.regionTitle}. Once downloaded, models perform full neural translation completely on your device without internet.",
            13f,
            R.color.muted_gray
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 4)
        })

        val languagesContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 12)
        }

        activeRegion.supportedLanguages.forEach { lang ->
            languagesContainer.addView(buildLanguageRow(lang))
        }

        addView(languagesContainer)
    }

    private fun buildLanguageRow(lang: RegionalLanguage): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(color(R.color.surface_elevated))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), color(R.color.border_gray))
            }
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        }

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        col.addView(textView(lang.displayName, 14.5f, R.color.text_white, Typeface.BOLD))

        val isDownloaded = downloadedModelCodes.contains(lang.code)
        val isDownloading = downloadingLanguageCodes.contains(lang.code)

        val status = when {
            isDownloading -> "Downloading model (${lang.estimatedSizeMb} MB)…"
            isDownloaded -> "✓ Downloaded on device (Ready for offline use)"
            else -> "Available to download (${lang.estimatedSizeMb} MB)"
        }
        val statusColor = when {
            isDownloading -> R.color.warning_amber
            isDownloaded -> R.color.electric_green
            else -> R.color.muted_gray
        }
        col.addView(textView(status, 12f, statusColor))
        row.addView(col)

        val actionBtn = Button(context).apply {
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            stateListAnimator = null
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(38)).apply {
                marginStart = dp(8)
            }

            if (isDownloaded) {
                text = "Installed"
                setTextColor(color(R.color.electric_green))
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(6).toFloat()
                    setStroke(dp(1), color(R.color.electric_green))
                }
                isEnabled = false
            } else if (isDownloading) {
                text = "Downloading…"
                setTextColor(color(R.color.warning_amber))
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(6).toFloat()
                }
                isEnabled = false
            } else {
                text = "Download"
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(color(R.color.accent_blue))
                    cornerRadius = dp(6).toFloat()
                }
                setOnClickListener {
                    downloadingLanguageCodes.add(lang.code)
                    render()
                    translationService.downloadModel(
                        languageCode = lang.code,
                        onSuccess = {
                            downloadingLanguageCodes.remove(lang.code)
                            downloadedModelCodes.add(lang.code)
                            Toast.makeText(context, "${lang.displayName} model downloaded!", Toast.LENGTH_SHORT).show()
                            render()
                        },
                        onFailure = { err ->
                            downloadingLanguageCodes.remove(lang.code)
                            Toast.makeText(context, "Download failed: ${err.message}", Toast.LENGTH_LONG).show()
                            render()
                        }
                    )
                }
            }
        }
        row.addView(actionBtn)

        return row
    }

    private fun buildOfflineTranslatorCard(): View = card().apply {
        addView(textView("FULL OFFLINE TRANSLATOR", 11f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        addView(textView(
            "Translate Arbitrary Text Without Internet",
            17f,
            R.color.text_white,
            Typeface.BOLD
        ).apply { layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6) })

        addView(textView(
            "Enter any full sentence or paragraph. Translation executes 100% on your device using downloaded models with zero server requests.",
            13f,
            R.color.muted_gray
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 4)
        })

        // Language Selectors Row
        // Readiness status banner
        val readinessText = TextView(context).apply {
            textSize = 12f
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }

        fun checkReadiness() {
            val sourceReady = downloadedModelCodes.contains(translationSourceLang)
            val targetReady = downloadedModelCodes.contains(translationTargetLang)

            if (sourceReady && targetReady) {
                readinessText.text = "🟢 On-device models active. Zero-data translation ready."
                readinessText.setTextColor(color(R.color.electric_green))
            } else {
                readinessText.text = "🟢 Built-in offline travel dictionary ready. Tap Translate Offline."
                readinessText.setTextColor(color(R.color.electric_green))
            }
        }

        val selectorsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 12)
        }

        val availableLangs = activeRegion.supportedLanguages
        val langNames = availableLangs.map { it.displayName }

        val makeLangAdapter = {
            object : ArrayAdapter<String>(context, android.R.layout.simple_spinner_dropdown_item, langNames) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val tv = super.getView(position, convertView, parent) as TextView
                    tv.setTextColor(Color.WHITE)
                    tv.textSize = 12.5f
                    tv.text = "${langNames[position]}  ▼"
                    return tv
                }
                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val tv = super.getDropDownView(position, convertView, parent) as TextView
                    tv.setBackgroundColor(Color.parseColor("#1E293B"))
                    tv.setTextColor(Color.WHITE)
                    tv.textSize = 13f
                    tv.setPadding(dp(12), dp(10), dp(12), dp(10))
                    return tv
                }
            }
        }

        val sourceSpinner = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
            background = getDrawable(R.drawable.bg_input)
            setAdapter(makeLangAdapter())
            val initialIndex = availableLangs.indexOfFirst { it.code == translationSourceLang }.coerceAtLeast(0)
            setSelection(initialIndex, false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val newCode = availableLangs[position].code
                    if (translationSourceLang != newCode) {
                        translationSourceLang = newCode
                        checkReadiness()
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
        selectorsRow.addView(sourceSpinner)

        val swapArrow = TextView(context).apply {
            text = " ➔ "
            textSize = 16f
            setTextColor(color(R.color.electric_green))
            gravity = Gravity.CENTER
            setPadding(dp(6), 0, dp(6), 0)
        }
        selectorsRow.addView(swapArrow)

        val targetSpinner = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
            background = getDrawable(R.drawable.bg_input)
            setAdapter(makeLangAdapter())
            val initialTarget = availableLangs.indexOfFirst { it.code == translationTargetLang }.coerceAtLeast(0)
            setSelection(initialTarget, false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val newCode = availableLangs[position].code
                    if (translationTargetLang != newCode) {
                        translationTargetLang = newCode
                        checkReadiness()
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
        selectorsRow.addView(targetSpinner)

        addView(selectorsRow)
        addView(readinessText)
        checkReadiness()

        // Text input area
        val input = EditText(context).apply {
            hint = "Enter text to translate offline, e.g. What is the meter fare to Gateway of India?"
            setHintTextColor(color(R.color.muted_gray))
            setTextColor(color(R.color.text_white))
            textSize = 13.5f
            minHeight = dp(90)
            gravity = Gravity.TOP or Gravity.START
            background = getDrawable(R.drawable.bg_input)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
        }
        addView(input)

        // Quick sample phrases
        val sampleScroll = android.widget.HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        }
        val sampleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Is this genuine?", "How much does it cost?", "Where is police station?", "Please turn on the meter").forEach { phrase ->
            val chip = TextView(context).apply {
                text = phrase
                textSize = 11.5f
                setTextColor(color(R.color.accent_blue))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0F172A"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), color(R.color.accent_blue))
                }
                setPadding(dp(10), dp(5), dp(10), dp(5))
                isClickable = true
                isFocusable = true
                setOnClickListener { input.setText(phrase) }
                layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, end = 6)
            }
            sampleRow.addView(chip)
        }
        sampleScroll.addView(sampleRow)
        addView(sampleScroll)

        // Result Container
        val resultContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), color(R.color.border_gray))
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
            visibility = if (translationResultText.isNotBlank()) View.VISIBLE else View.GONE
        }

        val resultHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        resultHeader.addView(textView("TRANSLATION (OFFLINE)", 11f, R.color.electric_green, Typeface.BOLD).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        val copyBtn = TextView(context).apply {
            text = "Copy"
            textSize = 11.5f
            setTextColor(color(R.color.accent_blue))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Translation", translationResultText))
                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
            }
        }
        resultHeader.addView(copyBtn)
        resultContainer.addView(resultHeader)

        val resultView = TextView(context).apply {
            text = translationResultText
            textSize = 14f
            setTextColor(color(R.color.text_white))
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        }
        resultContainer.addView(resultView)
        addView(resultContainer)

        val translateBtn = actionButton(
            if (isTranslating) "Translating on Device…" else "Translate Offline",
            R.drawable.ic_product_check,
            isPrimary = true
        )
        translateBtn.layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(46), top = 12)
        translateBtn.isEnabled = !isTranslating
        translateBtn.setOnClickListener {
            val inputText = input.text.toString().trim()
            if (inputText.isEmpty()) {
                Toast.makeText(context, "Please enter some text to translate.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (translationSourceLang == translationTargetLang) {
                translationResultText = inputText
                resultView.text = inputText
                resultContainer.visibility = View.VISIBLE
                return@setOnClickListener
            }

            isTranslating = true
            translateBtn.text = "Translating on device…"
            translateBtn.isEnabled = false

            translationService.translate(
                text = inputText,
                sourceLang = translationSourceLang,
                targetLang = translationTargetLang,
                onSuccess = { translated ->
                    isTranslating = false
                    translateBtn.text = "Translate Offline"
                    translateBtn.isEnabled = true
                    translationResultText = translated
                    resultView.text = translated
                    resultContainer.visibility = View.VISIBLE
                },
                onFailure = { err ->
                    isTranslating = false
                    translateBtn.text = "Translate Offline"
                    translateBtn.isEnabled = true
                    Toast.makeText(context, err.message ?: "Translation error", Toast.LENGTH_LONG).show()
                }
            )
        }
        addView(translateBtn)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // STEP 6: AUTOMATIC SYNCHRONIZATION STATUS
    // ─────────────────────────────────────────────────────────────────────────────

    private fun buildSyncCard(): View = card().apply {
        addView(textView("AUTOMATIC SYNCHRONIZATION", 11f, R.color.accent_blue, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        addView(textView("Background Sync Status", 17f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })

        addView(textView(
            "When internet is available, Scamurai checks periodically (approximately once per hour) whether newer destination data or scam alerts exist. Only changed data is updated; unchanged map tiles and language models are preserved without redownloading.",
            13f,
            R.color.muted_gray
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 4)
        })

        val lastSyncTs = repository.getLastSyncTimestamp()
        val timeStr = if (lastSyncTs > 0) {
            SimpleDateFormat("MMM d, yyyy 'at' h:mm a", Locale.getDefault()).format(Date(lastSyncTs))
        } else {
            "Never synchronized"
        }

        val statusRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(color(R.color.surface_elevated))
                cornerRadius = dp(8).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        }
        statusRow.addView(textView("Last sync: $timeStr", 13f, R.color.text_white, Typeface.BOLD))
        statusRow.addView(textView("Status: ${repository.getLastSyncStatus()}", 12f, R.color.electric_green).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 2)
        })
        addView(statusRow)

        val syncBtn = actionButton(
            if (isSyncing) "Checking for updates…" else "Check for Updates Now",
            R.drawable.ic_offline
        ).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(44), top = 10)
            isEnabled = !isSyncing
            setOnClickListener {
                isSyncing = true
                render()
                mainHandler.postDelayed({
                    val result = repository.performIncrementalSync(activeRegion)
                    isSyncing = false
                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                    render()
                }, 1200)
            }
        }
        addView(syncBtn)
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // EMERGENCY & INCIDENT REPORTING
    // ─────────────────────────────────────────────────────────────────────────────

    private fun buildEmergencyCard(): View = card().apply {
        addView(textView("Need immediate help?", 18f, R.color.text_white, Typeface.BOLD))
        addView(textView(
            "India's emergency number is 112. The dialer will open so you can review and place the call.",
            13f,
            R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
        })
        addView(actionButton("Call 112", R.drawable.ic_offline).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(48), top = 14)
            setOnClickListener { openEmergencyDialer() }
        })
    }

    private fun buildIncidentReportCard(): View {
        val card = card()
        card.addView(textView("Prepare an incident report", 18f, R.color.text_white, Typeface.BOLD))
        card.addView(textView(
            "Demo workflow only. This prepares a local review copy and never submits a real police complaint or FIR.",
            13f,
            R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
        })
        val title = editText("Short title, e.g. taxi overcharging", false).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(50), top = 13)
        }
        card.addView(title)
        val type = editText("Incident type: theft, harassment, fraud, or other", false).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(50), top = 8)
        }
        card.addView(type)
        val details = editText("Describe what happened and what help you need", true).apply {
            minHeight = dp(110)
            gravity = Gravity.TOP or Gravity.START
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(116), top = 8)
        }
        card.addView(details)
        val status = textView("", 12f, R.color.muted_gray).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            visibility = View.GONE
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
        }
        card.addView(actionButton("Create demo report", R.drawable.ic_product_check).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(48), top = 12)
            setOnClickListener {
                if (title.text.toString().trim().isBlank() || details.text.toString().trim().isBlank()) {
                    status.visibility = View.VISIBLE
                    status.setTextColor(color(R.color.warning_amber))
                    status.text = "Add a short title and description before creating the demo report."
                    return@setOnClickListener
                }
                val reference = "DEMO-${(System.currentTimeMillis() % 100000).toString().padStart(5, '0')}"
                status.visibility = View.VISIBLE
                status.setTextColor(color(R.color.electric_green))
                status.text = "Reference $reference created locally. No police system was contacted and no real FIR was filed."
            }
        })
        return card
    }

    private fun openEmergencyDialer() {
        try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "No phone dialer is available on this device.", Toast.LENGTH_LONG).show()
        }
    }

    private fun dialContact(contactString: String) {
        val phoneRegex = Regex("""(\+?\d[\d\s-]{2,}\d|\b\d{3,4}\b)""")
        val rawNumber = phoneRegex.find(contactString)?.value ?: "112"
        val cleanNumber = rawNumber.replace(" ", "").replace("-", "")
        try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanNumber")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Opening dialer for $cleanNumber", Toast.LENGTH_SHORT).show()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // UI HELPERS
    // ─────────────────────────────────────────────────────────────────────────────

    private fun card(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = getDrawable(R.drawable.bg_checker_card)?.mutate()
        setPadding(dp(18), dp(18), dp(18), dp(18))
        layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    private fun editText(hint: String, multiLine: Boolean): EditText = EditText(context).apply {
        this.hint = hint
        setHintTextColor(color(R.color.muted_gray))
        setTextColor(color(R.color.text_white))
        textSize = 13f
        background = getDrawable(R.drawable.bg_input)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        inputType = if (multiLine) {
            android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        } else {
            android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
    }

    private fun actionButton(label: String, iconRes: Int, isPrimary: Boolean = false): Button = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(color(R.color.text_white))
        // mutate() ensures each button gets its own independent drawable state,
        // preventing shared-instance state bleeding across multiple buttons
        background = getDrawable(if (isPrimary) R.drawable.bg_primary_action else R.drawable.bg_secondary_action)?.mutate()
        stateListAnimator = null
        elevation = 0f
        minHeight = dp(46)
        setPadding(dp(14), 0, dp(14), 0)
        isClickable = true
        isFocusable = true
        isEnabled = true
        if (iconRes != 0) {
            getDrawable(iconRes)?.mutate()?.let { icon ->
                icon.setTint(color(if (isPrimary) R.color.dark_icon else R.color.accent_blue))
                setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
                compoundDrawablePadding = dp(7)
            }
        }
        if (isPrimary) {
            setTextColor(color(R.color.dark_icon))
        }
    }

    private fun textView(value: String, size: Float, colorRes: Int, style: Int = Typeface.NORMAL): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color(colorRes))
            typeface = Typeface.create(Typeface.DEFAULT, style)
            includeFontPadding = false
        }

    private fun space(height: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun marginParams(
        width: Int,
        height: Int,
        top: Int = 0,
        bottom: Int = 0,
        start: Int = 0,
        end: Int = 0,
    ): ViewGroup.MarginLayoutParams = ViewGroup.MarginLayoutParams(width, height).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
        marginStart = dp(start)
        marginEnd = dp(end)
    }

    private fun dp(value: Int): Int = (value * density).toInt()
    private fun color(resource: Int): Int = ContextCompat.getColor(context, resource)
    private fun getDrawable(resource: Int): Drawable? = ContextCompat.getDrawable(context, resource)
    private fun createFilterChip(text: String, isSelected: Boolean, onClick: () -> Unit): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 12f
            setTypeface(typeface, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (isSelected) color(R.color.dark_icon) else color(R.color.text_white))
            background = GradientDrawable().apply {
                setColor(if (isSelected) color(R.color.electric_green) else Color.parseColor("#1E293B"))
                cornerRadius = dp(16).toFloat()
                if (!isSelected) {
                    setStroke(dp(1), Color.parseColor("#334155"))
                }
            }
            setPadding(dp(12), dp(6), dp(12), dp(6))
            isClickable = true
            isFocusable = true
            layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, end = 8)
            setOnClickListener { onClick() }
        }

    fun onParentResume() {
        embeddedMapView?.onResume()
    }

    fun onParentPause() {
        embeddedMapView?.onPause()
    }

    companion object {
        const val REQUEST_CODE_LOCATION = 3001
    }
}
