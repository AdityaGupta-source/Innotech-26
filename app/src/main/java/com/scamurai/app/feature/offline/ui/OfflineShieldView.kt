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

    private val ui = com.scamurai.app.core.ui.Ui(context)
    private var offlineTab = 0
    private val phraseTranslations = mutableMapOf<String, String>()
    private val pendingPhrases = mutableSetOf<String>()
    var onOpenTrip: (() -> Unit)? = null

    private val phrases = listOf(
        "Please use the meter",
        "How much is this?",
        "Is this the real price?",
        "Where is the police station?",
        "Please call the police",
        "I need help",
    )


    init {
        setBackgroundColor(color(R.color.canvas))
        isFillViewport = true
        clipToPadding = false
        setPadding(0, 0, 0, 0)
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
        button.text = if (isListening) "Listening… tap to stop" else "Tap to speak"
        button.textSize = if (isListening) 12f else 11.5f
        button.typeface = Typeface.DEFAULT_BOLD
        button.setTextColor(color(if (isListening) R.color.on_brand else R.color.ink))
        button.background = GradientDrawable().apply {
            setColor(if (isListening) color(R.color.brand) else color(R.color.surface_sunken))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), if (isListening) color(R.color.brand) else color(R.color.hairline))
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

    // ─────────────────────────────────────────────────────────────────────────────
    // DESIGN v2: map first, "ready without internet" checklist, then tabs
    // ─────────────────────────────────────────────────────────────────────────────

    private fun render() {
        rootLayout.removeAllViews()
        rootLayout.addView(buildMapHero())
        val sheet = ui.sheet(24)
        rootLayout.addView(sheet)

        selectedMarker?.let { sheet.addView(buildMarkerCard(it)); sheet.addView(space(16)) }

        sheet.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text("Ready without internet", 22f, R.color.ink).apply { typeface = ui.serif; layoutParams = ui.weighted() })
            addView(ui.text(if (isSyncing) "Checking…" else syncAgeText(), 12f, R.color.ink_muted).apply {
                setPadding(dp(8), dp(10), 0, dp(10))
                contentDescription = "Check for updates. ${syncAgeText()}"
                isClickable = true
                setOnClickListener { runSync() }
            })
        })
        sheet.addView(buildReadiness())

        sheet.addView(ui.segmented(listOf("Phrases", "Scam alerts", "Local help"), offlineTab) { offlineTab = it; render() }.apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(20)
        })
        when (offlineTab) {
            0 -> {
                sheet.addView(buildPhraseCards())
                sheet.addView(space(16))
                sheet.addView(buildOfflineTranslatorCard())
            }
            1 -> sheet.addView(buildAlertsList())
            else -> sheet.addView(buildLocalHelp())
        }
    }

    private fun syncAgeText(): String {
        val ts = repository.getLastSyncTimestamp()
        if (ts <= 0) return "Not checked yet"
        val minutes = (System.currentTimeMillis() - ts) / 60_000
        return when {
            minutes < 1 -> "Updated just now"
            minutes < 60 -> "Updated $minutes min ago"
            minutes < 24 * 60 -> "Updated ${minutes / 60} h ago"
            else -> "Updated " + SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ts))
        }
    }

    private fun runSync() {
        if (isSyncing) return
        isSyncing = true
        render()
        Thread {
            val outcome = com.scamurai.app.feature.offline.sync.PackSync(context).run()
            mainHandler.post {
                isSyncing = false
                Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                onTabShown()
            }
        }.apply { name = "scamurai-pack-sync"; start() }
    }

    private fun regionShortName(): String =
        activeRegion.regionTitle.substringBefore(" &").substringBefore(",").trim().ifBlank { activeRegion.stateName }

    private fun buildMapHero(): View {
        val hero = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(340))
            setBackgroundColor(color(R.color.surface_sunken))
        }
        val mapReady = repository.isMapDownloaded(activeRegion.id)
        if (mapReady) {
            try {
                val mapView = mapManager.createMapView(activeRegion, onMarkerClicked = { clicked ->
                    selectedMarker = clicked
                    render()
                })
                embeddedMapView = mapView
                // Pinch to zoom; the stock +/- overlay does not fit the design.
                mapView.zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                mapView.setMultiTouchControls(true)
                mapView.setOnTouchListener { v, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> v.parent?.requestDisallowInterceptTouchEvent(true)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    false
                }
                hero.addView(mapView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                selectedMarker?.let { m ->
                    mapView.controller.setCenter(GeoPoint(m.latitude, m.longitude))
                    mapView.controller.setZoom(15.5)
                }
            } catch (e: Exception) {
                hero.addView(textView("Map could not be shown: ${e.message}", 12f, R.color.ink_muted), FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }
            hero.addView(ui.circleButton(R.drawable.ic2_target, "Full screen map") { showFullscreenMap() },
                FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END).apply { rightMargin = dp(16); bottomMargin = dp(40) })
        } else {
            embeddedMapView = null
            hero.addView(ImageView(context).apply {
                setImageResource(com.scamurai.app.core.ui.SceneArt.forDestination(activeRegion.regionTitle + " " + activeRegion.stateName))
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            val label = if (isMapDownloading) "Downloading map… $mapDownloadPercent%" else "Download offline map"
            hero.addView(ui.text(label, 14.5f, R.color.brand_deep, Typeface.BOLD).apply {
                gravity = Gravity.CENTER
                background = ui.rounded(R.color.surface, 16)
                setPadding(dp(18), 0, dp(18), 0)
                isClickable = !isMapDownloading
                contentDescription = label
                setOnClickListener { if (!isMapDownloading) startMapDownload(activeRegion, "Saving") }
            }, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(48), Gravity.CENTER).apply { topMargin = -dp(12) })
        }
        // Region chip (top-left) and change-region button (top-right)
        hero.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.rounded(R.color.surface, 18)
            setPadding(dp(12), 0, dp(12), 0)
            addView(View(context).apply {
                background = ui.rounded(if (mapReady) R.color.success else R.color.caution, 4)
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) }
            })
            addView(ui.text("${regionShortName()} · ${if (mapReady) "offline" else "map not saved"}", 13.5f, R.color.ink, Typeface.BOLD))
        }, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)).apply { leftMargin = dp(16); topMargin = dp(16) })
        hero.addView(ui.circleButton(R.drawable.ic2_sliders, "Change region") { showRegionOptions() },
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.END).apply { rightMargin = dp(16); topMargin = dp(12) })
        return hero
    }

    private fun showRegionOptions() {
        android.app.AlertDialog.Builder(context)
            .setTitle("Change region")
            .setItems(arrayOf("Use my current location", "Choose a destination or place")) { _, which ->
                if (which == 0) requestLocationAndDetectRegion() else showTouristDestinationPicker()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMapOptions() {
        android.app.AlertDialog.Builder(context)
            .setTitle("Offline map")
            .setItems(arrayOf("Open full screen", "Update map", "Remove map from phone")) { _, which ->
                when (which) {
                    0 -> showFullscreenMap()
                    1 -> {
                        repository.setMapDownloaded(activeRegion.id, false)
                        startMapDownload(activeRegion, "Updating")
                    }
                    else -> {
                        mapManager.clearCache()
                        repository.setMapDownloaded(activeRegion.id, false)
                        selectedMarker = null
                        Toast.makeText(context, "Offline map removed", Toast.LENGTH_SHORT).show()
                        render()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showLanguagePacksDialog() {
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(ui.text("Downloaded languages translate on your phone without internet.", 13.5f, R.color.ink_muted))
            activeRegion.supportedLanguages.forEach { addView(buildLanguageRow(it)) }
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Languages for ${regionShortName()}")
            .setView(ScrollView(context).apply { addView(list) })
            .setPositiveButton("Done") { _, _ -> render() }
            .show()
    }

    private fun primaryLanguage(): RegionalLanguage? =
        activeRegion.supportedLanguages.firstOrNull { it.isPrimary && it.code != "en" }
            ?: activeRegion.supportedLanguages.firstOrNull { it.code != "en" }

    private fun buildReadiness(): View {
        val mapReady = repository.isMapDownloaded(activeRegion.id)
        val lang = primaryLanguage()
        val langReady = lang != null && downloadedModelCodes.contains(lang.code)
        val langBusy = lang != null && downloadingLanguageCodes.contains(lang.code)
        val trip = com.scamurai.app.feature.trip.data.TripStore(context).load()
        fun tile(icon: Int, title: String, ready: Boolean, status: String, onClick: () -> Unit): View =
            ui.infoTile(icon, if (ready) R.color.success else R.color.ink_muted, if (ready) R.color.success_tint else R.color.surface_sunken,
                title, status, if (ready) R.color.success else R.color.ink_muted).apply {
                contentDescription = "$title, $status"
                ui.pressable(this, 16)
                setOnClickListener { onClick() }
            }
        return ui.grid(2, listOf(
            tile(R.drawable.ic2_map, "Street map", mapReady,
                when { mapReady -> "Saved"; isMapDownloading -> "$mapDownloadPercent%"; else -> "Tap to download" }) {
                when {
                    isMapDownloading -> Unit
                    mapReady -> showMapOptions()
                    else -> startMapDownload(activeRegion, "Saving")
                }
            },
            tile(R.drawable.ic2_chat, lang?.displayName?.substringBefore(" (") ?: "Language", langReady,
                when { langReady -> "Saved"; langBusy -> "Downloading…"; else -> "Tap to download" }) { showLanguagePacksDialog() },
            tile(R.drawable.ic2_alert, "${activeRegion.scamAdvisories.size} scam alerts", true, "Saved") { offlineTab = 1; render() },
            tile(R.drawable.ic2_pin, "Your trip", trip != null, if (trip != null) trip.plan.destination else "No trip yet") { onOpenTrip?.invoke() },
        ), gapDp = 10, topDp = 14)
    }

    private fun buildPhraseCards(): View {
        val lang = primaryLanguage()
        val ready = lang != null && downloadedModelCodes.contains(lang.code)
        val column = ui.column().apply { layoutParams = ui.params(top = 14) }
        if (lang == null) return column
        if (!ready) {
            column.addView(ui.banner("Download ${lang.displayName.substringBefore(" (")} to see these phrases and translate without internet.", R.color.caution))
        }
        val cards = phrases.map { phrase ->
            val key = "${lang.code}|$phrase"
            val translated = phraseTranslations[key]
            if (ready && translated == null && key !in pendingPhrases) {
                pendingPhrases += key
                translationService.translate(phrase, "en", lang.code,
                    onSuccess = { out -> phraseTranslations[key] = out.substringAfter("]: ").substringBefore("\n(").trim(); pendingPhrases -= key; render() },
                    onFailure = { pendingPhrases -= key })
            }
            val urgent = phrase == "I need help" || phrase == "Please call the police"
            ui.column().apply {
                background = if (urgent) ui.rounded(R.color.danger_tint, 18) else ui.rounded(R.color.surface, 18, R.color.hairline)
                setPadding(dp(14), dp(14), dp(14), dp(12))
                minimumHeight = dp(118)
                addView(ui.text(phrase, 13.5f, R.color.ink, Typeface.BOLD))
                addView(ui.text(translated ?: if (ready) "…" else "—", 16f, if (urgent) R.color.danger else R.color.brand_deep).apply {
                    layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(6) }
                })
                if (translated != null) addView(ui.icon(R.drawable.ic2_speaker, if (urgent) R.color.danger else R.color.brand, 36).apply {
                    setPadding(dp(9), dp(9), dp(9), dp(9))
                    background = ui.rounded(if (urgent) R.color.surface else R.color.brand_tint, 18)
                    contentDescription = "Play \"$phrase\" in ${lang.displayName}"
                    isClickable = true
                    setOnClickListener { speakText(translated, lang.code) }
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { gravity = Gravity.END }
                })
            }
        }
        column.addView(ui.grid(2, cards, gapDp = 10, topDp = 10))
        return column
    }

    private fun buildAlertsList(): View = ui.column().apply {
        layoutParams = ui.params(top = 14)
        if (activeRegion.scamAdvisories.isEmpty()) addView(ui.body("No scam alerts saved for this region yet."))
        activeRegion.scamAdvisories.forEach { advisory ->
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                background = ui.rounded(R.color.surface, 18, R.color.hairline)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = ui.params(top = 10)
                addView(ui.iconTile(R.drawable.ic2_alert, R.color.caution, size = 40, tileRes = R.color.surface_sunken))
                addView(ui.column().apply {
                    layoutParams = ui.weighted(start = 12)
                    addView(ui.text(advisory.substringBefore(':').trim(), 14.5f, R.color.ink, Typeface.BOLD))
                    addView(ui.text(advisory.substringAfter(':', "").trim(), 13.5f, R.color.ink_muted).apply {
                        setLineSpacing(0f, 1.25f); setPadding(0, dp(4), 0, 0)
                    })
                })
            })
        }
    }

    private fun buildLocalHelp(): View = ui.column().apply {
        layoutParams = ui.params(top = 14)
        addView(ui.column().apply {
            background = ui.rounded(R.color.surface, 18, R.color.hairline)
            setPadding(dp(14), dp(2), dp(14), dp(2))
            activeRegion.emergencyContacts.forEachIndexed { index, contact ->
                if (index > 0) addView(View(context).apply { setBackgroundColor(color(R.color.hairline)) }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(1)))
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(12), 0, dp(12))
                    contentDescription = "Call $contact"
                    ui.pressable(this, 12)
                    setOnClickListener { dialContact(contact) }
                    addView(ui.column().apply {
                        layoutParams = ui.weighted()
                        addView(ui.text(contact.substringBefore(':').trim(), 14.5f, R.color.ink, Typeface.BOLD))
                        val number = contact.substringAfter(':', "").trim()
                        if (number.isNotBlank()) addView(ui.text(number, 13f, R.color.ink_muted).apply { setPadding(0, dp(2), 0, 0) })
                    })
                    addView(ui.icon(R.drawable.ic2_phone, R.color.brand, 20))
                })
            }
        })
        val places = activeRegion.markers.filter { it.type in setOf("police", "verified_desk", "hospital", "helpline") }
        if (places.isNotEmpty()) {
            addView(ui.label("Places saved on the map", top = 20))
            places.forEach { marker ->
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = ui.rounded(R.color.surface, 16, R.color.hairline)
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    layoutParams = ui.params(top = 8)
                    val (icon, tint) = when (marker.type) {
                        "hospital" -> R.drawable.ic2_cross to R.color.danger
                        "police" -> R.drawable.ic2_shield to R.color.link
                        else -> R.drawable.ic2_pin to R.color.brand
                    }
                    addView(ui.iconTile(icon, tint, size = 40, tileRes = R.color.surface_sunken))
                    addView(ui.column().apply {
                        layoutParams = ui.weighted(start = 12)
                        addView(ui.text(marker.title, 14f, R.color.ink, Typeface.BOLD))
                        if (marker.description.isNotBlank()) addView(ui.text(marker.description, 12.5f, R.color.ink_muted).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(2), 0, 0) })
                    })
                    addView(ui.textButton("Show").apply {
                        contentDescription = "Show ${marker.title} on the map"
                        setOnClickListener {
                            selectedMarker = marker
                            render()
                            post { smoothScrollTo(0, 0) }
                        }
                    })
                })
            }
        }
        addView(ui.button("Open SOS", danger = true).apply {
            layoutParams = ui.params(height = dp(52), top = 18)
            setOnClickListener { onOpenEmergency?.invoke() }
        })
    }

    private fun buildMarkerCard(marker: SafetyMarker): View = ui.column().apply {
        background = ui.rounded(R.color.surface, 18, R.color.hairline)
        setPadding(dp(16), dp(14), dp(12), dp(14))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.column().apply {
                layoutParams = ui.weighted()
                addView(ui.text(marker.title, 15f, R.color.ink, Typeface.BOLD))
                if (marker.description.isNotBlank()) addView(ui.text(marker.description, 13f, R.color.ink_muted).apply { setPadding(0, dp(2), 0, 0) })
            })
            addView(ui.icon(R.drawable.ic2_close, R.color.ink_muted, 36).apply {
                setPadding(dp(9), dp(9), dp(9), dp(9))
                contentDescription = "Close"
                isClickable = true
                setOnClickListener { selectedMarker = null; render() }
            })
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = ui.params(top = 6)
            Regex("""\+?\d[\d\s\-]{7,}\d""").find(marker.description)?.value?.let { phone ->
                addView(ui.textButton("Call").apply { setOnClickListener { dialContact(phone) } })
                addView(View(context), LinearLayout.LayoutParams(dp(16), 1))
            }
            addView(ui.textButton("Directions").apply {
                setOnClickListener {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${marker.latitude},${marker.longitude}?q=${marker.latitude},${marker.longitude}(${Uri.encode(marker.title)})")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {
                        Toast.makeText(context, "No maps app is available.", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        })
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
        // Language packs may have been downloaded by the Trip Planner; re-read them, then re-render.
        loadDownloadedModels()
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // SAVED PRODUCT CHECKS (from Product Authenticity Checker)
    // ─────────────────────────────────────────────────────────────────────────────

    // ─────────────────────────────────────────────────────────────────────────────
    // HEADER & STATUS
    // ─────────────────────────────────────────────────────────────────────────────

    // ─────────────────────────────────────────────────────────────────────────────
    // STEP 2: FETCH USER CURRENT LOCATION
    // ─────────────────────────────────────────────────────────────────────────────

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
            "${region.regionTitle}  ·  ${region.stateName}"
        }.toMutableList()

        // The built-in packs are useful shortcuts, but users can also choose any
        // place by searching for an address or entering exact coordinates.
        items.add(0, "Choose any location…")

        android.app.AlertDialog.Builder(context)
            .setTitle("Choose a destination")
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
            R.color.ink_muted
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
        titleColumn.addView(textView("${activeRegion.regionTitle}", 15f, R.color.ink, Typeface.BOLD))
        titleColumn.addView(textView("Pinch to zoom • Drag to explore • Tap a marker", 11f, R.color.ink_muted).apply {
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
            text = if (activeRegion.id == "user_gps_current") "You are here" else "${activeRegion.regionTitle}"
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
        addView(textView("REGIONAL LANGUAGE RESOURCES", 11f, R.color.brand, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        addView(textView(
            "Download On-Device Language Models",
            17f,
            R.color.ink,
            Typeface.BOLD
        ).apply { layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6) })

        addView(textView(
            "Languages relevant to ${activeRegion.regionTitle}. Once downloaded, models perform full neural translation completely on your device without internet.",
            13f,
            R.color.ink_muted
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
                setColor(color(R.color.surface_sunken))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), color(R.color.hairline))
            }
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6)
        }

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        col.addView(textView(lang.displayName, 14.5f, R.color.ink, Typeface.BOLD))

        val isDownloaded = downloadedModelCodes.contains(lang.code)
        val isDownloading = downloadingLanguageCodes.contains(lang.code)

        val status = when {
            isDownloading -> "Downloading model (${lang.estimatedSizeMb} MB)…"
            isDownloaded -> "Downloaded · works offline"
            else -> "Available to download (${lang.estimatedSizeMb} MB)"
        }
        val statusColor = when {
            isDownloading -> R.color.caution
            isDownloaded -> R.color.brand
            else -> R.color.ink_muted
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
                setTextColor(color(R.color.brand))
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(6).toFloat()
                    setStroke(dp(1), color(R.color.brand))
                }
                isEnabled = false
            } else if (isDownloading) {
                text = "Downloading…"
                setTextColor(color(R.color.caution))
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(6).toFloat()
                }
                isEnabled = false
            } else {
                text = "Download"
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(color(R.color.link))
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
        addView(textView("TWO-WAY CONVERSATION TRANSLATOR", 11f, R.color.brand, Typeface.BOLD).apply {
            letterSpacing = 0.1f
        })
        addView(textView(
            "Talk naturally in two languages",
            17f,
            R.color.ink,
            Typeface.BOLD
        ).apply { layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 6) })

        addView(textView(
            "Type a message for either person and translate it on-device. Tap the swap button when the other person replies so both sides can keep talking with ease.",
            13f,
            R.color.ink_muted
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
                readinessText.text = "Language packs on this device. Translation works offline."
                readinessText.setTextColor(color(R.color.brand))
            } else {
                readinessText.text = "Built-in travel phrasebook ready. Tap Translate."
                readinessText.setTextColor(color(R.color.brand))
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
                    tv.setTextColor(color(R.color.ink))
                    tv.textSize = 12.5f
                    tv.text = "${langNames[position]}  ▼"
                    return tv
                }
                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val tv = super.getDropDownView(position, convertView, parent) as TextView
                    tv.setBackgroundColor(color(R.color.surface))
                    tv.setTextColor(color(R.color.ink))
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
            setTextColor(color(R.color.brand))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(color(R.color.surface_sunken))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), color(R.color.brand))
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
            setHintTextColor(color(R.color.ink_muted))
            setTextColor(color(R.color.ink))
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
            text = "Tap to speak"
            textSize = 11.5f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(dp(4), dp(6), dp(4), dp(6))
            setTextColor(color(R.color.ink))
            background = GradientDrawable().apply {
                setColor(color(R.color.surface_sunken))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), color(R.color.brand))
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
                setTextColor(color(R.color.link))
                background = GradientDrawable().apply {
                    setColor(color(R.color.surface_sunken))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), color(R.color.link))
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
        conversationHistory.addView(textView("CONVERSATION", 11f, R.color.brand, Typeface.BOLD))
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

    // ─────────────────────────────────────────────────────────────────────────────
    // EMERGENCY & INCIDENT REPORTING
    // ─────────────────────────────────────────────────────────────────────────────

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
            setColor(color(R.color.surface_sunken))
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), color(R.color.hairline))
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
            R.color.brand,
            Typeface.BOLD
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(context).apply {
            text = "Copy reply"
            textSize = 11.5f
            setTextColor(color(R.color.link))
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

        addView(textView("${languageName(turn.sourceLanguage)} message", 11f, R.color.ink_muted).apply {
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 7)
        })
        addView(textView(turn.sourceText, 14f, R.color.ink).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 2)
        })
        val replyHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = marginParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, top = 8)
        }
        replyHeader.addView(textView("${languageName(turn.targetLanguage)} reply", 11f, R.color.ink_muted).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        replyHeader.addView(TextView(context).apply {
            text = "Speak"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(color(R.color.brand))
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = GradientDrawable().apply {
                setColor(color(R.color.surface_sunken))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), color(R.color.brand))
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
        addView(textView(turn.translatedText, 14f, R.color.ink).apply {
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
        setHintTextColor(color(R.color.ink_muted))
        setTextColor(color(R.color.ink))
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
        setTextColor(color(R.color.ink))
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
                icon.setTint(color(if (isPrimary) R.color.on_brand else R.color.link))
                setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
                compoundDrawablePadding = dp(7)
            }
        }
        if (isPrimary) {
            setTextColor(color(R.color.on_brand))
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
            setTextColor(if (isSelected) color(R.color.on_brand) else color(R.color.ink))
            background = GradientDrawable().apply {
                setColor(if (isSelected) color(R.color.ink) else color(R.color.surface))
                cornerRadius = dp(16).toFloat()
                if (!isSelected) {
                    setStroke(dp(1), color(R.color.hairline))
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
