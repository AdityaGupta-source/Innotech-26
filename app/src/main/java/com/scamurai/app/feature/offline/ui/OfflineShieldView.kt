package com.scamurai.app.feature.offline.ui

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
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
import com.scamurai.app.feature.trip.data.SavedTrip
import com.scamurai.app.feature.trip.data.TripStore
import com.scamurai.app.feature.trip.data.formatRupees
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
    private val savedTripContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val savedChecksContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    var onOpenEmergency: (() -> Unit)? = null
    private var activeRegion: DestinationRegion = repository.getStoredRegion() ?: repository.allRegions.first()
    private val downloadedModelCodes = mutableSetOf<String>()

    private var isLocating = false
    private var isMapDownloading = false
    private var mapDownloadPercent = 0
    private var mapDownloadStatusText = ""
    private var lastMapProgressRenderAt = 0L
    private var selectedMarker: SafetyMarker? = null
    private val downloadingLanguageCodes = mutableSetOf<String>()
    private var isTranslating = false
    private var isSyncing = false
    private var isPickingLocation = false

    private var translationSourceLang = "en"
    private var translationTargetLang = "mr"
    private val conversationTurns = mutableListOf<ConversationTurn>()
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var voiceInputButton: TextView? = null
    private var pendingVoiceInput: EditText? = null
    private var pendingVoiceSourceLanguage = "en"
    private var pendingVoiceTranslation: (() -> Unit)? = null

    private data class ConversationTurn(
        val sourceLanguage: String,
        val targetLanguage: String,
        val sourceText: String,
        val translatedText: String,
    )

    private var embeddedMapView: MapView? = null
    private var fullscreenMapDialog: Dialog? = null

    init {
        setBackgroundColor(color(R.color.midnight_navy))
        isFillViewport = true
        clipToPadding = false
        setPadding(dp(18), dp(20), dp(18), dp(32))
        // Ensure the ScrollView does not steal focus from child buttons
        descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        isClickable = false
        isFocusable = false

        initTTS()
        initSTT()

        rootLayout.orientation = LinearLayout.VERTICAL
        addView(rootLayout, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        loadDownloadedModels()
        render()
    }

    private fun initTTS() {
        if (tts != null) return
        ttsReady = false
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (!ttsReady) {
                tts = null
            }
        }
    }

    private fun initSTT() {
        if (speechRecognizer != null || !SpeechRecognizer.isRecognitionAvailable(context)) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
    }

    private fun speakText(text: String, languageCode: String) {
        val spokenText = text.trim()
        if (spokenText.isBlank()) return

        if (tts == null) initTTS()
        val engine = tts
        if (engine == null || !ttsReady) {
            Toast.makeText(context, "Voice output is still loading. Please try again in a moment.", Toast.LENGTH_SHORT).show()
            return
        }

        val locale = Locale(languageCode)
        val languageStatus = engine.isLanguageAvailable(locale)
        if (languageStatus == TextToSpeech.LANG_MISSING_DATA ||
            languageStatus == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            Toast.makeText(
                context,
                "Voice output for ${languageName(languageCode)} is not installed on this device.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val setLanguageStatus = engine.setLanguage(locale)
        if (setLanguageStatus == TextToSpeech.LANG_MISSING_DATA ||
            setLanguageStatus == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            Toast.makeText(
                context,
                "Voice output for ${languageName(languageCode)} is not supported on this device.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        engine.setSpeechRate(0.95f)
        engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, "scamurai_translation_${SystemClock.uptimeMillis()}")
    }

    private fun requestSpeechInput(
        input: EditText,
        sourceLanguage: String,
        onRecognized: () -> Unit,
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            val activity = context as? Activity
            if (activity == null) {
                Toast.makeText(context, "Microphone permission is required for voice input.", Toast.LENGTH_LONG).show()
                return
            }
            pendingVoiceInput = input
            pendingVoiceSourceLanguage = sourceLanguage
            pendingVoiceTranslation = onRecognized
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                REQUEST_CODE_RECORD_AUDIO
            )
            return
        }

        startSpeechRecognition(input, sourceLanguage, onRecognized)
    }

    private fun startSpeechRecognition(
        input: EditText,
        sourceLanguage: String,
        onRecognized: () -> Unit,
    ) {
        initSTT()
        val recognizer = speechRecognizer
        if (recognizer == null) {
            Toast.makeText(context, "Voice input is not available on this device.", Toast.LENGTH_LONG).show()
            return
        }
        if (isListening) {
            stopVoiceInput()
            Toast.makeText(context, "Voice input stopped.", Toast.LENGTH_SHORT).show()
            return
        }

        val recognitionIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale(sourceLanguage).toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in ${languageName(sourceLanguage)}")
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {}

            override fun onError(error: Int) {
                if (!isListening) return
                isListening = false
                updateVoiceInputButtonState()
                val message = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "I couldn't understand that. Please try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for voice input."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice input is busy. Please try again."
                    else -> "Voice input was unavailable. Please try again."
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }

            override fun onResults(results: Bundle?) {
                if (!isListening) return
                isListening = false
                updateVoiceInputButtonState()
                val spokenText = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (spokenText.isBlank()) {
                    Toast.makeText(context, "I couldn't understand that. Please try again.", Toast.LENGTH_SHORT).show()
                    return
                }

                input.setText(spokenText)
                input.setSelection(input.text.length)
                mainHandler.post { onRecognized() }
            }

        })

        isListening = true
        updateVoiceInputButtonState()
        try {
            recognizer.startListening(recognitionIntent)
        } catch (_: Exception) {
            isListening = false
            updateVoiceInputButtonState()
            Toast.makeText(context, "Voice input could not be started on this device.", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopVoiceInput() {
        speechRecognizer?.cancel()
        isListening = false
        updateVoiceInputButtonState()
    }

    private fun updateVoiceInputButtonState() {
        val button = voiceInputButton ?: return
        button.text = if (isListening) "⏹️\nListening…" else "🎙️\nTap to speak"
        button.textSize = if (isListening) 12f else 11.5f
        button.typeface = Typeface.DEFAULT_BOLD
        button.setTextColor(color(if (isListening) R.color.dark_icon else R.color.text_white))
        button.background = GradientDrawable().apply {
            setColor(if (isListening) color(R.color.electric_green) else color(R.color.surface_elevated))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), if (isListening) color(R.color.electric_green) else color(R.color.border_gray))
        }
        button.contentDescription = if (isListening) "Stop listening" else "Start voice input"
    }

    fun shutdownVoiceServices() {
        stopVoiceInput()
        pendingVoiceInput = null
        pendingVoiceTranslation = null
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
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

        // Trip finalized in the Trip Planner (stored on-device)
        (savedTripContainer.parent as? ViewGroup)?.removeView(savedTripContainer)
        rootLayout.addView(savedTripContainer)
        refreshSavedTrip()
        (savedChecksContainer.parent as? ViewGroup)?.removeView(savedChecksContainer)
        rootLayout.addView(savedChecksContainer)
        refreshSavedChecks()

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
        rootLayout.addView(buildReportLinkCard())
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // SAVED TRIP (from AI Trip Planner)
    // ─────────────────────────────────────────────────────────────────────────────

    /** Called when the tab is shown: pick up a region or trip saved by the Trip Planner. */
    fun onTabShown() {
        val stored = repository.getStoredRegion()
        if (stored != null && (stored.id != activeRegion.id || stored.versionHash != activeRegion.versionHash)) {
            activeRegion = stored
            selectedMarker = null
            stored.supportedLanguages.find { it.isPrimary }?.let { translationTargetLang = it.code }
        }
        refreshSavedTrip()
        refreshSavedChecks()
        // Language packs may have been downloaded by the Trip Planner; re-read them, then re-render.
        loadDownloadedModels()
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // SAVED PRODUCT CHECKS (from Product Authenticity Checker)
    // ─────────────────────────────────────────────────────────────────────────────

    private fun refreshSavedChecks() {
        savedChecksContainer.removeAllViews()
        val store = com.scamurai.app.feature.productcheck.data.SavedReportStore(context)
        com.scamurai.app.feature.productcheck.ui.SavedReportViews.buildList(context, store) { refreshSavedChecks() }?.let {
            savedChecksContainer.addView(it)
            savedChecksContainer.addView(space(14))
        }
    }

    fun refreshSavedTrip() {
        savedTripContainer.removeAllViews()
        val trip = TripStore(context).load() ?: return
        savedTripContainer.addView(buildSavedTripCard(trip))
        savedTripContainer.addView(space(14))
    }

    private fun buildSavedTripCard(trip: SavedTrip): View = card().apply {
        val plan = trip.plan
        addView(textView("YOUR TRIP · SAVED OFFLINE", 11f, R.color.electric_green, Typeface.BOLD))
        addView(textView("${plan.destination} · ${plan.days} day(s)", 18f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })
        val saved = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(trip.savedAt))
        addView(textView(
            "Budget ${formatRupees(plan.totalBudget)} · saved $saved. Prices shown were estimates when saved and may have changed.",
            12f, R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        })
        if (trip.selected.isNotEmpty()) {
            addView(textView("Selected places", 13f, R.color.text_white, Typeface.BOLD).apply {
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 12)
            })
            trip.selected.forEach { rec ->
                addView(textView("•  ${rec.name}", 13f, R.color.text_white).apply {
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 5)
                })
            }
        }
        val itineraryBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            plan.itinerary.forEach { day ->
                addView(textView("Day ${day.day}${day.date?.let { " · $it" } ?: ""}: ${day.title}", 13f, R.color.electric_green, Typeface.BOLD).apply {
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
                })
                day.items.forEach { item ->
                    addView(textView("${item.timeSlot}  ${item.title}", 12.5f, R.color.text_white).apply {
                        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 4)
                    })
                }
            }
        }
        addView(actionButton("Show itinerary", R.drawable.ic_trip).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(46), top = 12)
            setOnClickListener {
                val show = itineraryBox.visibility != View.VISIBLE
                itineraryBox.visibility = if (show) View.VISIBLE else View.GONE
                text = if (show) "Hide itinerary" else "Show itinerary"
            }
        })
        addView(itineraryBox)
        trip.documents.forEach { doc ->
            addView(actionButton("Open ${doc.name}", R.drawable.ic_image).apply {
                layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(46), top = 8)
                setOnClickListener {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(doc.uri)).apply {
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        Toast.makeText(context, "This document can no longer be opened. It may have been moved or deleted.", Toast.LENGTH_LONG).show()
                    }
                }
            })
        }
    }

    private fun buildReportLinkCard(): View = card().apply {
        addView(textView("Prepare an incident report", 18f, R.color.text_white, Typeface.BOLD))
        addView(textView(
            "Helplines, nearby police and a demo-only incident report are in the SOS tab. All of it works offline.",
            13f,
            R.color.muted_gray,
        ).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
        })
        addView(actionButton("Open SOS & report", R.drawable.ic_sos).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(48), top = 14)
            setOnClickListener { onOpenEmergency?.invoke() }
        })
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
                    if (regionId == "user_custom_location") "Selected location" else "You are here",
                    if (regionId == "user_custom_location") "Chosen manually by you" else "Your detected GPS / network location",
                    location.latitude,
                    location.longitude,
                    if (regionId == "user_custom_location") "selected_location" else "current_location"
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
        when (requestCode) {
            REQUEST_CODE_LOCATION -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    requestLocationAndDetectRegion()
                } else {
                    Toast.makeText(context, "Location permission denied. You can still use the stored destination pack.", Toast.LENGTH_LONG).show()
                }
            }

            REQUEST_CODE_RECORD_AUDIO -> {
                val voiceInput = pendingVoiceInput
                val translateVoiceInput = pendingVoiceTranslation
                pendingVoiceInput = null
                pendingVoiceTranslation = null
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED && voiceInput != null) {
                    startSpeechRecognition(
                        voiceInput,
                        pendingVoiceSourceLanguage,
                        translateVoiceInput ?: {}
                    )
                } else {
                    Toast.makeText(context, "Microphone permission denied. You can still type your message.", Toast.LENGTH_LONG).show()
                }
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
                    "Download Offline Map Pack",
                    R.drawable.ic_product_check,
                    isPrimary = true
                ).apply {
                    layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(46), top = 12)
                    isEnabled = !isMapDownloading
                    setOnClickListener {
                        startMapDownload(activeRegion, "Caching")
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
                    startMapDownload(activeRegion, "Re-caching")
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
                    "current_location" -> "📍"
                    "selected_location" -> "⌖"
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
            val mapHeight = dp(300)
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

                // Open the map in a dedicated full-screen viewer so the map gets
                // the entire display instead of sharing space with the directory.
                val expandBtn = TextView(context).apply {
                    text = "⤢ Full screen"
                    textSize = 11f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#D90F172A"))
                        cornerRadius = dp(6).toFloat()
                    }
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { showFullscreenMap() }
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
                    "current_location" -> "📍 YOUR LOCATION"
                    "selected_location" -> "⌖ SELECTED LOCATION"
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

    private fun showFullscreenMap() {
        fullscreenMapDialog?.let {
            if (it.isShowing) return
        }

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val mapRoot = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
        }
        val mapView = try {
            mapManager.createMapView(activeRegion, onMarkerClicked = { marker ->
                val markerText = "${marker.title}\n${marker.description}"
                Toast.makeText(context, markerText, Toast.LENGTH_LONG).show()
            })
        } catch (error: Exception) {
            Toast.makeText(context, "Could not open the map: ${error.message}", Toast.LENGTH_LONG).show()
            return
        }
        mapRoot.addView(mapView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60B1220"))
                cornerRadius = dp(12).toFloat()
            }
            elevation = dp(8).toFloat()
            layoutParams = FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP
                setMargins(dp(10), dp(10), dp(10), 0)
            }
        }

        val titleColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        titleColumn.addView(textView("📍 ${activeRegion.regionTitle}", 15f, R.color.text_white, Typeface.BOLD))
        titleColumn.addView(textView("Pinch to zoom • Drag to explore • Tap a marker", 11f, R.color.muted_gray).apply {
            layoutParams = marginParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, top = 2)
        })
        topBar.addView(titleColumn)

        val closeButton = TextView(context).apply {
            text = "✕"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(8), 0)
            isClickable = true
            isFocusable = true
            contentDescription = "Close full-screen map"
            setOnClickListener { dialog.dismiss() }
        }
        topBar.addView(closeButton, LinearLayout.LayoutParams(dp(44), dp(44)))
        mapRoot.addView(topBar)

        val locationBadge = TextView(context).apply {
            text = if (activeRegion.id == "user_gps_current") "📍 You are here" else "🗺️ ${activeRegion.regionTitle}"
            textSize = 12f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60B1220"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                setMargins(dp(12), 0, 0, dp(16))
            }
        }
        mapRoot.addView(locationBadge)

        dialog.setContentView(mapRoot)
        dialog.setOnDismissListener {
            mapView.onPause()
            if (fullscreenMapDialog === dialog) fullscreenMapDialog = null
        }
        dialog.show()
        dialog.window?.apply {
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            statusBarColor = Color.BLACK
            navigationBarColor = Color.BLACK
        }
        fullscreenMapDialog = dialog
    }

    private fun startMapDownload(downloadRegion: DestinationRegion, statusPrefix: String) {
        isMapDownloading = true
        mapDownloadPercent = 0
        mapDownloadStatusText = "Checking internet connection…"
        lastMapProgressRenderAt = 0L
        render()

        mapManager.downloadRegionTilesAsync(
            downloadRegion,
            onProgress = { pct, current, total ->
                mapDownloadPercent = pct
                mapDownloadStatusText = "$statusPrefix street tiles: $current of $total ($pct%)"

                // Rendering the entire ScrollView for every tile is expensive. The
                // downloader still reports every tile, but refresh the UI at most
                // four times per second so network work is not blocked by layout.
                val now = SystemClock.uptimeMillis()
                if (current == total || now - lastMapProgressRenderAt >= 250L) {
                    lastMapProgressRenderAt = now
                    post { if (isMapDownloading) render() }
                }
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
        addView(textView("TWO-WAY CONVERSATION TRANSLATOR", 11f, R.color.electric_green, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        addView(textView(
            "Talk naturally in two languages",
            17f,
            R.color.text_white,
            Typeface.BOLD
        ).apply { layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6) })

        addView(textView(
            "Type a message for either person and translate it on-device. Tap the swap button when the other person replies so both sides can keep talking with ease.",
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
        normalizeTranslationLanguages(availableLangs)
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
            contentDescription = "Person one language"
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
            text = "⇄"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(R.color.electric_green))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(color(R.color.surface_elevated))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), color(R.color.electric_green))
            }
            contentDescription = "Swap conversation languages"
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(44)).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }
        selectorsRow.addView(swapArrow)

        val targetSpinner = Spinner(context).apply {
            contentDescription = "Person two language"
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
            hint = "Type a message in the selected language, e.g. What is the meter fare to Gateway of India?"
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

        var submitTranslation: (() -> Unit)? = null

        swapArrow.setOnClickListener {
            val previousSource = translationSourceLang
            translationSourceLang = translationTargetLang
            translationTargetLang = previousSource

            sourceSpinner.setSelection(
                availableLangs.indexOfFirst { it.code == translationSourceLang }.coerceAtLeast(0)
            )
            targetSpinner.setSelection(
                availableLangs.indexOfFirst { it.code == translationTargetLang }.coerceAtLeast(0)
            )
            input.setText("")
            checkReadiness()
            Toast.makeText(
                context,
                "Now translating ${languageName(translationSourceLang)} → ${languageName(translationTargetLang)}",
                Toast.LENGTH_SHORT
            ).show()
        }

        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
        }
        input.layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        inputRow.addView(input)

        val micButton = TextView(context).apply {
            text = "🎙️\nTap to speak"
            textSize = 11.5f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(dp(4), dp(6), dp(4), dp(6))
            setTextColor(color(R.color.text_white))
            background = GradientDrawable().apply {
                setColor(color(R.color.surface_elevated))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), color(R.color.electric_green))
            }
            contentDescription = "Speak message"
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(70), dp(90)).apply {
                marginStart = dp(8)
            }
            setOnClickListener {
                requestSpeechInput(input, translationSourceLang) {
                    submitTranslation?.invoke()
                }
            }
        }
        voiceInputButton = micButton
        updateVoiceInputButtonState()
        inputRow.addView(micButton)
        addView(inputRow)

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

        // Conversation history keeps both sides visible while the language direction changes.
        val conversationHistory = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 10)
            visibility = if (conversationTurns.isEmpty()) View.GONE else View.VISIBLE
        }
        conversationHistory.addView(textView("CONVERSATION", 11f, R.color.electric_green, Typeface.BOLD))
        conversationTurns.forEach { turn ->
            conversationHistory.addView(buildConversationTurnView(turn))
        }
        addView(conversationHistory)

        val translateBtn = actionButton(
            if (isTranslating) "Translating on Device…" else "Translate Message",
            R.drawable.ic_product_check,
            isPrimary = true
        )
        translateBtn.layoutParams = marginParams(LayoutParams.MATCH_PARENT, dp(46), top = 12)
        translateBtn.isEnabled = !isTranslating
        translateBtn.setOnClickListener {
            val inputText = input.text.toString().trim()
            if (inputText.isEmpty()) {
                Toast.makeText(context, "Please enter a message first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            fun addTurn(translatedText: String, sourceLanguage: String, targetLanguage: String) {
                val turn = ConversationTurn(
                    sourceLanguage = sourceLanguage,
                    targetLanguage = targetLanguage,
                    sourceText = inputText,
                    translatedText = translatedText,
                )
                conversationTurns.add(turn)
                conversationHistory.visibility = View.VISIBLE
                conversationHistory.addView(buildConversationTurnView(turn))
                input.setText("")
            }

            if (translationSourceLang == translationTargetLang) {
                addTurn(inputText, translationSourceLang, translationTargetLang)
                return@setOnClickListener
            }

            val sourceLanguage = translationSourceLang
            val targetLanguage = translationTargetLang
            isTranslating = true
            translateBtn.text = "Translating on device…"
            translateBtn.isEnabled = false
            swapArrow.isEnabled = false
            sourceSpinner.isEnabled = false
            targetSpinner.isEnabled = false

            translationService.translate(
                text = inputText,
                sourceLang = sourceLanguage,
                targetLang = targetLanguage,
                onSuccess = { translated ->
                    isTranslating = false
                    translateBtn.text = "Translate Message"
                    translateBtn.isEnabled = true
                    swapArrow.isEnabled = true
                    sourceSpinner.isEnabled = true
                    targetSpinner.isEnabled = true
                    addTurn(translated, sourceLanguage, targetLanguage)
                },
                onFailure = { err ->
                    isTranslating = false
                    translateBtn.text = "Translate Message"
                    translateBtn.isEnabled = true
                    swapArrow.isEnabled = true
                    sourceSpinner.isEnabled = true
                    targetSpinner.isEnabled = true
                    Toast.makeText(context, err.message ?: "Translation error", Toast.LENGTH_LONG).show()
                }
            )
        }
        submitTranslation = { translateBtn.performClick() }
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
            "Every 4 hours while you have internet, Scamurai checks for changed police posts, scam alerts and contacts and downloads only those changes. If you were offline for longer, it updates as soon as you are back online. Maps and language packs are never downloaded again.",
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
                Thread {
                    val outcome = com.scamurai.app.feature.offline.sync.PackSync(context).run()
                    mainHandler.post {
                        isSyncing = false
                        Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                        // Pick up any changed markers / advisories for the active region.
                        onTabShown()
                    }
                }.apply { name = "scamurai-pack-sync"; start() }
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

    private fun normalizeTranslationLanguages(languages: List<RegionalLanguage>) {
        if (languages.isEmpty()) return
        val codes = languages.map { it.code }
        if (translationSourceLang !in codes) {
            translationSourceLang = languages.firstOrNull { it.code == "en" }?.code ?: languages.first().code
        }
        if (translationTargetLang !in codes || translationTargetLang == translationSourceLang) {
            translationTargetLang = languages.firstOrNull { it.code != translationSourceLang }?.code
                ?: translationSourceLang
        }
    }

    private fun languageName(code: String): String =
        activeRegion.supportedLanguages.firstOrNull { it.code == code }?.displayName
            ?: OfflineTranslationService.getLanguageDisplayName(code)

    private fun buildConversationTurnView(turn: ConversationTurn): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), color(R.color.border_gray))
        }
        setPadding(dp(14), dp(10), dp(14), dp(10))
        layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(textView(
            "${languageName(turn.sourceLanguage)} → ${languageName(turn.targetLanguage)}",
            11f,
            R.color.electric_green,
            Typeface.BOLD
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(context).apply {
            text = "Copy reply"
            textSize = 11.5f
            setTextColor(color(R.color.accent_blue))
            setPadding(dp(8), dp(4), dp(0), dp(4))
            isClickable = true
            isFocusable = true
            contentDescription = "Copy translated reply"
            setOnClickListener {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Translation", turn.translatedText))
                Toast.makeText(context, "Reply copied to clipboard", Toast.LENGTH_SHORT).show()
            }
        })
        addView(header)

        addView(textView("${languageName(turn.sourceLanguage)} message", 11f, R.color.muted_gray).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
        })
        addView(textView(turn.sourceText, 14f, R.color.text_white).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 2)
        })
        val replyHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
        }
        replyHeader.addView(textView("${languageName(turn.targetLanguage)} reply", 11f, R.color.muted_gray).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        replyHeader.addView(TextView(context).apply {
            text = "🔊 Speak"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(color(R.color.electric_green))
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = GradientDrawable().apply {
                setColor(color(R.color.surface_elevated))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), color(R.color.electric_green))
            }
            isClickable = true
            isFocusable = true
            contentDescription = "Speak translated reply aloud"
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginStart = dp(8)
            }
            setOnClickListener { speakText(turn.translatedText, turn.targetLanguage) }
        })
        addView(replyHeader)
        addView(textView(turn.translatedText, 14f, R.color.text_white).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 2)
        })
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
        initTTS()
        initSTT()
        embeddedMapView?.onResume()
    }

    fun onParentPause() {
        embeddedMapView?.onPause()
        stopVoiceInput()
        tts?.stop()
    }

    companion object {
        const val REQUEST_CODE_LOCATION = 3001
        const val REQUEST_CODE_RECORD_AUDIO = 3002
    }
}
