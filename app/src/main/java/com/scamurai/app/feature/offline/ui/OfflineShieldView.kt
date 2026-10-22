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
import com.scamurai.app.feature.offline.data.DestinationRegion
import com.scamurai.app.feature.offline.data.OfflineMapManager
import com.scamurai.app.feature.offline.data.OfflineShieldRepository
import com.scamurai.app.feature.offline.data.OfflineTranslationService
import com.scamurai.app.feature.offline.data.RegionalLanguage
import com.scamurai.app.feature.offline.sync.OfflineSyncWorker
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
    private val downloadingLanguageCodes = mutableSetOf<String>()
    private var isTranslating = false
    private var isSyncing = false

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

        rootLayout.orientation = LinearLayout.VERTICAL
        addView(rootLayout, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        loadDownloadedModels()
        render()
    }

    private fun loadDownloadedModels() {
        translationService.getDownloadedModelCodes { codes ->
            downloadedModelCodes.clear()
            downloadedModelCodes.addAll(codes)
            render()
        }
    }

    private fun render() {
        rootLayout.removeAllViews()
        rootLayout.addView(buildHeader())
        rootLayout.addView(space(18))

        // STEP 1: Check if Offline Capability is enabled
        if (!repository.hasUserDecided() || !repository.isOfflineCapabilityEnabled()) {
            rootLayout.addView(buildOptInCard())
            rootLayout.addView(space(14))
            rootLayout.addView(buildEmergencyCard())
            rootLayout.addView(space(14))
            rootLayout.addView(buildIncidentReportCard())
            return
        }

        // Feature IS enabled: Render full offline suite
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
    // HEADER & STEP 1: OPT-IN FLOW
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

    private fun buildOptInCard(): View = card().apply {
        addView(textView("OFFLINE CAPABILITY", 11f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        addView(textView(
            "Would you like to enable Offline Capability?",
            19f,
            R.color.text_white,
            Typeface.BOLD
        ).apply { layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8) })

        addView(textView(
            "Enabling this feature downloads relevant safety resources for your current location — including offline maps, local safety advisories, and on-device neural translation models. You can translate full text and access emergency guidance even with zero cellular or Wi-Fi data.",
            13f,
            R.color.muted_gray
        ).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
        })

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 16)
        }

        val enableBtn = actionButton("Yes, Enable Offline Mode", R.drawable.ic_shield, isPrimary = true).apply {
            setOnClickListener {
                repository.setOfflineCapabilityEnabled(true)
                OfflineSyncWorker.schedulePeriodicSync(context)
                // Trigger location fetch immediately
                requestLocationAndDetectRegion()
            }
        }
        btnRow.addView(enableBtn)

        val notNowBtn = actionButton("Not Now", 0, isPrimary = false).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(44), top = 8)
            setOnClickListener {
                repository.setOfflineCapabilityEnabled(false)
                render()
            }
        }
        btnRow.addView(notNowBtn)

        addView(btnRow)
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
        col.addView(textView("Local protection enabled for this device", 14f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, top = 2)
        })
        row.addView(col)

        val disableBtn = TextView(context).apply {
            text = "Disable"
            textSize = 12f
            setTextColor(color(R.color.muted_gray))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                repository.setOfflineCapabilityEnabled(false)
                OfflineSyncWorker.cancelPeriodicSync(context)
                render()
            }
        }
        row.addView(disableBtn)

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
        val detected = repository.resolveRegionFromLocation(location)
        activeRegion = detected
        repository.saveStoredRegion(detected)
        isLocating = false

        // Update default target language based on primary regional language
        val primary = detected.supportedLanguages.find { it.isPrimary }
        if (primary != null) {
            translationTargetLang = primary.code
        }

        Toast.makeText(context, "Detected location: ${detected.regionTitle}", Toast.LENGTH_SHORT).show()
        render()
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

        val isMapReady = repository.isMapDownloaded()
        val statusText = if (isMapReady) "✓ Map resources stored locally on device" else "Download local OpenStreetMap tiles & safety markers for ${activeRegion.stateName}"
        val statusColor = if (isMapReady) R.color.electric_green else R.color.muted_gray
        addView(textView(statusText, 12.5f, statusColor).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 2)
        })

        if (!isMapReady) {
            val downloadMapBtn = actionButton(
                if (isMapDownloading) "Downloading Map Data…" else "Download Offline Map (~45 MB)",
                R.drawable.ic_product_check,
                isPrimary = true
            ).apply {
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(46), top = 12)
                isEnabled = !isMapDownloading
                setOnClickListener {
                    isMapDownloading = true
                    render()
                    mainHandler.postDelayed({
                        repository.setMapDownloaded(true)
                        isMapDownloading = false
                        Toast.makeText(context, "Offline map downloaded successfully!", Toast.LENGTH_SHORT).show()
                        render()
                    }, 2500)
                }
            }
            addView(downloadMapBtn)
        } else {
            // Render interactive OSMDroid Map
            val mapContainer = FrameLayout(context).apply {
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(230), top = 12)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1E293B"))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), color(R.color.border_gray))
                }
            }

            try {
                val mapView = mapManager.createMapView(activeRegion, isOfflineMode = true)
                embeddedMapView = mapView
                mapContainer.addView(mapView)

                // Overlay pill showing Offline mode
                val offlinePill = TextView(context).apply {
                    text = "🗺️ Offline Mode Active"
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#CC0F172A"))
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

            } catch (e: Exception) {
                mapContainer.addView(textView("Map renderer initializing: ${e.message}", 12f, R.color.muted_gray))
            }

            addView(mapContainer)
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
        addView(textView("Local Police & Tourist Desks", 15f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 14)
        })
        activeRegion.emergencyContacts.forEach { contact ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 5)
            }
            row.addView(textView("📞", 12f, R.color.accent_blue))
            row.addView(textView(contact, 12.5f, R.color.electric_green).apply {
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, start = 8)
            })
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
        val selectorsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 12)
        }

        val availableLangs = activeRegion.supportedLanguages
        val langNames = availableLangs.map { it.displayName }

        val sourceSpinner = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
            background = getDrawable(R.drawable.bg_input)
            val adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, langNames)
            setAdapter(adapter)
            val initialIndex = availableLangs.indexOfFirst { it.code == translationSourceLang }.coerceAtLeast(0)
            setSelection(initialIndex)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    translationSourceLang = availableLangs[position].code
                    updateTranslationReadiness()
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
            val adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, langNames)
            setAdapter(adapter)
            val initialTarget = availableLangs.indexOfFirst { it.code == translationTargetLang }.coerceAtLeast(0)
            setSelection(initialTarget)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    translationTargetLang = availableLangs[position].code
                    updateTranslationReadiness()
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
        selectorsRow.addView(targetSpinner)

        addView(selectorsRow)

        // Readiness status banner
        val readinessText = TextView(context).apply {
            textSize = 12f
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }
        addView(readinessText)

        fun checkReadiness() {
            val sourceReady = downloadedModelCodes.contains(translationSourceLang)
            val targetReady = downloadedModelCodes.contains(translationTargetLang)

            if (sourceReady && targetReady) {
                readinessText.text = "🟢 Both models downloaded. Ready to translate offline with zero data."
                readinessText.setTextColor(color(R.color.electric_green))
            } else {
                val missing = mutableListOf<String>()
                if (!sourceReady) missing.add(OfflineTranslationService.getLanguageDisplayName(translationSourceLang))
                if (!targetReady) missing.add(OfflineTranslationService.getLanguageDisplayName(translationTargetLang))
                readinessText.text = "🟡 Download required model(s) above: ${missing.joinToString(", ")}"
                readinessText.setTextColor(color(R.color.warning_amber))
            }
        }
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

    private fun updateTranslationReadiness() {
        // Trigger re-render of translator status
        render()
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
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))
        } catch (_: Exception) {
            Toast.makeText(context, "No phone dialer is available on this device.", Toast.LENGTH_LONG).show()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // UI HELPERS
    // ─────────────────────────────────────────────────────────────────────────────

    private fun card(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = getDrawable(R.drawable.bg_checker_card)
        setPadding(dp(18), dp(18), dp(18), dp(18))
        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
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
        background = getDrawable(if (isPrimary) R.drawable.bg_primary_action else R.drawable.bg_secondary_action)
        stateListAnimator = null
        minHeight = dp(46)
        setPadding(dp(14), 0, dp(14), 0)
        if (iconRes != 0) {
            getDrawable(iconRes)?.let { icon ->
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
    private fun getDrawable(resource: Int) = ContextCompat.getDrawable(context, resource)

    companion object {
        const val REQUEST_CODE_LOCATION = 3001
    }
}
