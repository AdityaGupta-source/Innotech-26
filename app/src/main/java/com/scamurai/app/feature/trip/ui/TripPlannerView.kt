package com.scamurai.app.feature.trip.ui

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.scamurai.app.R
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.trip.data.Recommendation
import com.scamurai.app.feature.trip.data.SavedTrip
import com.scamurai.app.feature.trip.data.TripDocument
import com.scamurai.app.feature.trip.data.TripOfflinePack
import com.scamurai.app.feature.trip.data.TripPlan
import com.scamurai.app.feature.trip.data.TripPlannerService
import com.scamurai.app.feature.trip.data.TripRequest
import com.scamurai.app.feature.trip.data.TripStore
import com.scamurai.app.feature.trip.data.formatRupees
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * AI Trip Planner: collect preferences → get a budget-aware plan → pick places → attach bookings
 * → finalize into Offline Shield. Prices are always shown as estimates.
 */
class TripPlannerView(
    private val activity: Activity,
    private val service: TripPlannerService = TripPlannerService(),
    private val onOpenOfflineShield: () -> Unit = {},
) : FrameLayout(activity) {
    private val ui = Ui(activity)
    private val store = TripStore(activity)
    private val pack = TripOfflinePack(activity)
    private var packRunning = false
    private var packStatusView: TextView? = null
    private val root = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ui.dp(18), ui.dp(22), ui.dp(18), ui.dp(32))
    }
    private val scroll = ScrollView(activity).apply {
        isFillViewport = true
        setBackgroundColor(ui.color(R.color.midnight_navy))
        addView(root)
    }

    // Form state (kept so switching tabs does not lose input)
    private val destinationInput = ui.input("e.g. Jaipur, Goa, Varanasi")
    private val daysInput = ui.input("Days", number = true).apply { setText("3") }
    private val budgetInput = ui.input("Total budget in ₹", number = true)
    private val travellersInput = ui.input("People", number = true).apply { setText("1") }
    private val notesInput = ui.input("Anything else? e.g. travelling with kids, avoid long walks", multiLine = true)
    private var startDate: Calendar? = null
    private val stay = mutableSetOf("Mid-range hotel")
    private val interests = mutableSetOf<String>()
    private val food = mutableSetOf<String>()
    private val transport = mutableSetOf<String>()

    private var plan: TripPlan? = null
    private val selectedIds = mutableSetOf<String>()
    private val documents = mutableListOf<TripDocument>()
    private var loading = false
    private var error: String? = null

    init {
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        render()
    }

    /** Called when the tab is shown: pick up changes made elsewhere (e.g. data deleted in Profile). */
    fun onTabShown() {
        if (!loading) render()
    }

    private fun render() {
        root.removeAllViews()
        root.addView(header())
        store.load()?.let { root.addView(savedTripCard(it)) }
        val current = plan
        when {
            loading -> root.addView(loadingCard())
            current != null -> renderPlan(current)
            else -> root.addView(formCard())
        }
        error?.let { root.addView(ui.banner(it, R.color.danger_coral)) }
    }

    private fun header(): View = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(ui.label("AI Trip Planner", top = 0))
        addView(ui.text("Plan a trip that fits your budget", 24f, R.color.text_white, Typeface.BOLD).apply {
            layoutParams = ui.params(top = 6)
        })
        addView(ui.body("Get a day-by-day plan with a budget split. Prices are estimates — always confirm with the provider before paying."))
    }

    // ── Saved trip ──────────────────────────────────────────────────────────────

    private fun savedTripCard(trip: SavedTrip): View = ui.card().apply {
        addView(ui.label("Saved to Offline Shield", top = 0))
        addView(ui.title("${trip.plan.destination} · ${trip.plan.days} day(s)").apply { layoutParams = ui.params(top = 6) })
        val saved = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(trip.savedAt))
        addView(ui.body("${trip.selected.size} selected place(s), ${trip.documents.size} booking document(s). Saved $saved. Available offline."))
        store.packStatus?.let { status ->
            addView(ui.body(status, if (packRunning) R.color.accent_blue else R.color.text_white, top = 10).apply {
                packStatusView = this
            })
        }
        if (!packRunning) {
            addView(ui.button("Download offline map & language again").apply { setOnClickListener { preparePack(trip) } })
        }
        addView(ui.button("Share trip with someone I trust").apply { setOnClickListener { shareTrip(trip) } })
        val actions = ui.row()
        actions.addView(ui.button("Open in Offline Shield", primary = true).apply {
            layoutParams = ui.weighted()
            setOnClickListener { onOpenOfflineShield() }
        })
        actions.addView(ui.button("Remove").apply {
            layoutParams = ui.weighted(0.6f, start = 8)
            setOnClickListener {
                store.clear()
                packStatusView = null
                render()
            }
        })
        addView(actions)
    }

    // ── Form ────────────────────────────────────────────────────────────────────

    private fun formCard(): View = ui.card().apply {
        addView(ui.title("Trip details"))
        addView(ui.label("Destination"))
        addView(destinationInput.detach())

        addView(ui.label("Start date (optional)"))
        val dateButton = ui.button(startDate?.let { displayDate(it) } ?: "Choose a date")
        dateButton.setOnClickListener { pickDate(dateButton) }
        addView(dateButton)

        val numbers = ui.row()
        numbers.addView(labelled("Days", daysInput).apply { layoutParams = ui.weighted() })
        numbers.addView(labelled("People", travellersInput).apply { layoutParams = ui.weighted(start = 8) })
        addView(numbers)

        addView(ui.label("Total budget (₹, for everyone)"))
        addView(budgetInput.detach())

        addView(ui.label("Where to stay"))
        addView(ui.chipGroup(listOf("Hostel", "Guesthouse", "Mid-range hotel", "Premium hotel", "Homestay"), stay, single = true))
        addView(ui.label("Interests"))
        addView(ui.chipGroup(listOf("Heritage", "Food", "Nature", "Shopping", "Spiritual", "Museums", "Nightlife", "Adventure", "Beaches"), interests))
        addView(ui.label("Food"))
        addView(ui.chipGroup(listOf("Vegetarian", "Non-veg", "Vegan", "Jain", "Street food", "No spicy"), food))
        addView(ui.label("Getting around"))
        addView(ui.chipGroup(listOf("Public transport", "Auto / taxi", "Rental car", "Walking"), transport))
        addView(ui.label("Notes"))
        addView(notesInput.detach())

        addView(ui.button("Plan my trip", primary = true).apply {
            layoutParams = ui.params(height = ui.dp(52), top = 18)
            setOnClickListener { submit() }
        })
        addView(ui.body("Your trip details are sent to the Scamurai server to generate suggestions. No account or personal details are needed.", top = 10).apply { textSize = 11.5f })
    }

    private fun labelled(label: String, input: EditText): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        addView(ui.label(label))
        addView(input.detach())
    }

    private fun <T : View> T.detach(): T {
        (parent as? ViewGroup)?.removeView(this)
        return this
    }

    private fun pickDate(button: TextView) {
        val now = Calendar.getInstance()
        val initial = startDate ?: now
        DatePickerDialog(activity, { _, y, m, d ->
            startDate = Calendar.getInstance().apply { set(y, m, d) }
            button.text = displayDate(startDate!!)
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.minDate = now.timeInMillis - 1000
        }.show()
    }

    private fun displayDate(calendar: Calendar) = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(calendar.time)

    private fun submit() {
        val destination = destinationInput.text.toString().trim()
        val days = daysInput.text.toString().toIntOrNull()
        val budget = budgetInput.text.toString().toDoubleOrNull()
        val travellers = travellersInput.text.toString().toIntOrNull()
        val problem = when {
            destination.length < 2 -> "Enter a destination."
            days == null || days !in 1..14 -> "Days must be between 1 and 14."
            travellers == null || travellers !in 1..20 -> "People must be between 1 and 20."
            budget == null || budget <= 0 -> "Enter your total budget in rupees."
            else -> null
        }
        if (problem != null) {
            error = problem
            render()
            return
        }
        val request = TripRequest(
            destination = destination,
            startDate = startDate?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(it.time) },
            days = days!!,
            budget = budget!!,
            travellers = travellers!!,
            accommodation = stay.firstOrNull(),
            interests = interests.toList(),
            food = food.toList(),
            transport = transport.toList(),
            notes = notesInput.text.toString().trim(),
        )
        error = null
        loading = true
        render()
        service.plan(request) { result ->
            loading = false
            result.onSuccess {
                plan = it
                selectedIds.clear()
                documents.clear()
                // Pre-select the first suggestion per category to make finalizing quick.
                it.recommendations.groupBy { r -> r.category }.values.forEach { list -> list.firstOrNull()?.let { r -> selectedIds += r.id } }
            }.onFailure { error = it.message ?: "Something went wrong. Please try again." }
            render()
            scroll.post { scroll.smoothScrollTo(0, 0) }
        }
    }

    private fun loadingCard(): View = ui.card().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(ProgressBar(activity).apply { layoutParams = ui.params(width = ui.dp(40), height = ui.dp(40)) })
        addView(ui.title("Planning your trip…").apply { layoutParams = ui.params(top = 12); gravity = Gravity.CENTER })
        addView(ui.body("Splitting your budget and finding suggestions. The first request can take up to a minute if the server is waking up.").apply { gravity = Gravity.CENTER })
    }

    // ── Plan ────────────────────────────────────────────────────────────────────

    private fun renderPlan(plan: TripPlan) {
        root.addView(ui.card().apply {
            addView(ui.label(if (plan.generatedByAi) "AI suggestions" else "Basic plan", top = 0))
            addView(ui.title("${plan.destination} · ${plan.days} day(s) · ${plan.travellers} people").apply { layoutParams = ui.params(top = 6) })
            if (plan.summary.isNotBlank()) addView(ui.body(plan.summary, R.color.text_white))
            addView(ui.banner(plan.caveats.firstOrNull() ?: "Prices are estimates, not live quotes.", R.color.warning_amber))
            addView(ui.body("Source: ${plan.dataSource}", top = 8).apply { textSize = 11.5f })
        })
        root.addView(budgetCard(plan))
        scamAlertsCard(plan.destination)?.let { root.addView(it) }
        listOf(
            "stay" to "Where to stay",
            "food" to "Where to eat",
            "attraction" to "Things to see",
            "transport" to "Getting around",
        ).forEach { (category, title) ->
            val items = plan.recommendations.filter { it.category == category }
            if (items.isNotEmpty()) root.addView(recommendationCard(title, items))
        }
        root.addView(itineraryCard(plan))
        root.addView(documentsCard())
        root.addView(finalizeCard(plan))
    }

    private fun budgetCard(plan: TripPlan): View = ui.card().apply {
        addView(ui.title("Budget split"))
        addView(ui.body("Total ${formatRupees(plan.totalBudget)}. This split is calculated by Scamurai, not by the AI."))
        plan.budget.forEach { line ->
            val row = ui.row()
            row.addView(ui.text(line.label, 13f, R.color.text_white).apply { layoutParams = ui.weighted() })
            row.addView(ui.text("${formatRupees(line.amount)}  (${line.percent}%)", 13f, if (line.category == "reserve") R.color.accent_blue else R.color.text_white, Typeface.BOLD))
            addView(row)
            addView(ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = line.percent
                progressTintList = android.content.res.ColorStateList.valueOf(ui.color(if (line.category == "reserve") R.color.accent_blue else R.color.electric_green))
                layoutParams = ui.params(height = ui.dp(6), top = 4)
            })
        }
        plan.estimatedTotal?.let {
            addView(ui.body("Estimated cost of the suggested plan: ${formatRupees(it)} (rough estimate).", R.color.text_white, top = 12))
        }
        if (plan.overBudget) {
            addView(ui.banner(plan.budgetWarning ?: "This plan may go over your budget.", R.color.danger_coral))
            if (plan.alternatives.isNotEmpty()) {
                addView(ui.label("Ways to save"))
                plan.alternatives.forEach { addView(ui.body("•  $it", R.color.text_white, top = 5)) }
            }
        } else {
            addView(ui.banner("This plan looks like it fits your budget, with the emergency reserve untouched.", R.color.electric_green))
        }
    }

    private fun recommendationCard(title: String, items: List<Recommendation>): View = ui.card().apply {
        addView(ui.title(title))
        addView(ui.body("Tick the ones you want to keep in your trip."))
        items.forEach { rec ->
            addView(ui.divider())
            val top = ui.row()
            top.addView(CheckBox(activity).apply {
                isChecked = rec.id in selectedIds
                buttonTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.electric_green))
                setOnCheckedChangeListener { _, checked -> if (checked) selectedIds += rec.id else selectedIds -= rec.id }
            })
            top.addView(ui.text(rec.name, 15f, R.color.text_white, Typeface.BOLD).apply { layoutParams = ui.weighted(start = 4) })
            addView(top)
            if (rec.description.isNotBlank()) addView(ui.body(rec.description))
            val price = rec.estimatedPrice?.let { "${formatRupees(it)} ${rec.priceUnit}".trim() } ?: "Price not available"
            val status = when (rec.priceStatus) {
                "confirmed" -> "Confirmed price"
                "estimated" -> "Estimate — confirm before paying"
                else -> "Not checked"
            }
            addView(ui.text("$price · $status", 12f, if (rec.priceStatus == "confirmed") R.color.electric_green else R.color.warning_amber, Typeface.BOLD).apply {
                layoutParams = ui.params(top = 8)
            })
            if (rec.bookingUrl.isNotBlank()) {
                addView(ui.button(if (rec.category == "stay") "Search & book" else "Open in maps / search").apply {
                    setOnClickListener { openUrl(rec.bookingUrl) }
                })
            }
        }
    }

    private fun itineraryCard(plan: TripPlan): View = ui.card().apply {
        addView(ui.title("Day by day"))
        plan.itinerary.forEach { day ->
            addView(ui.label("Day ${day.day}${day.date?.let { " · $it" } ?: ""}"))
            addView(ui.text(day.title, 15f, R.color.text_white, Typeface.BOLD).apply { layoutParams = ui.params(top = 5) })
            day.items.forEach { item ->
                val cost = item.estimatedCost?.let { " · ~${formatRupees(it)}" } ?: ""
                addView(ui.body("${item.timeSlot.ifBlank { "•" }}  ${item.title}$cost", R.color.text_white, top = 6))
                if (item.details.isNotBlank()) addView(ui.body(item.details, top = 2).apply { textSize = 12f })
            }
        }
    }

    private fun documentsCard(): View = ui.card().apply {
        addView(ui.title("Booking documents"))
        addView(ui.body("After you book, attach confirmations or tickets (PDF or image). They stay on this phone and are listed in Offline Shield."))
        documents.forEachIndexed { index, doc ->
            val row = ui.row()
            row.addView(ui.text("📄  ${doc.name}", 13f, R.color.text_white).apply { layoutParams = ui.weighted() })
            row.addView(ui.text("Remove", 12f, R.color.danger_coral, Typeface.BOLD).apply {
                setPadding(ui.dp(8), ui.dp(6), 0, ui.dp(6))
                setOnClickListener {
                    documents.removeAt(index)
                    render()
                }
            })
            addView(row)
        }
        addView(ui.button("Attach booking document").apply { setOnClickListener { pickDocument() } })
    }

    private fun finalizeCard(plan: TripPlan): View = ui.card().apply {
        addView(ui.title("Finalize trip"))
        addView(ui.body("Saves the itinerary, your selected places and booking documents to Offline Shield, then downloads the offline map and local language for ${plan.destination}. Use Wi-Fi if you can — maps can be large."))
        addView(ui.button("Finalize & save offline", primary = true).apply {
            layoutParams = ui.params(height = ui.dp(52), top = 14)
            setOnClickListener {
                val saved = SavedTrip(plan, selectedIds.toSet(), documents.toList(), System.currentTimeMillis())
                store.save(saved)
                Toast.makeText(activity, "Trip saved to Offline Shield", Toast.LENGTH_SHORT).show()
                preparePack(saved)
                scroll.post { scroll.smoothScrollTo(0, 0) }
            }
        })
        addView(ui.button("Change trip details").apply {
            setOnClickListener {
                this@TripPlannerView.plan = null
                error = null
                render()
            }
        })
    }

    private fun scamAlertsCard(destination: String): View? {
        val advisories = pack.scamAdvisories(destination)
        if (advisories.isEmpty()) return null
        return ui.card().apply {
            addView(ui.title("Scams to watch for"))
            addView(ui.body("Common tricks reported to tourists around $destination. They are also saved in Offline Shield."))
            advisories.forEach { addView(ui.body("⚠  $it", R.color.text_white, top = 8)) }
        }
    }

    // ── Offline pack ────────────────────────────────────────────────────────────

    private fun preparePack(trip: SavedTrip) {
        if (packRunning) return
        packRunning = true
        store.packStatus = "Preparing the offline pack…"
        render()
        pack.prepare(
            trip.plan.destination,
            onStatus = { status ->
                store.packStatus = status
                // Update only the status line; re-rendering the whole screen per tile is wasteful.
                packStatusView?.text = status
            },
            onDone = { _, status ->
                packRunning = false
                store.packStatus = status
                render()
            },
        )
    }

    private fun shareTrip(trip: SavedTrip) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "My trip to ${trip.plan.destination}")
            putExtra(Intent.EXTRA_TEXT, trip.asShareText())
        }
        try {
            activity.startActivity(Intent.createChooser(intent, "Share trip"))
        } catch (_: Exception) {
            Toast.makeText(activity, "No app is available to share with.", Toast.LENGTH_LONG).show()
        }
    }

    // ── Intents ─────────────────────────────────────────────────────────────────

    private fun openUrl(url: String) {
        if (!url.startsWith("https://")) return
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(activity, "No browser is available to open this link.", Toast.LENGTH_LONG).show()
        }
    }

    private fun pickDocument() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "image/*"))
        }
        try {
            activity.startActivityForResult(intent, REQUEST_TRIP_DOCUMENT)
        } catch (_: Exception) {
            Toast.makeText(activity, "No file picker is available.", Toast.LENGTH_LONG).show()
        }
    }

    fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQUEST_TRIP_DOCUMENT || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        runCatching {
            activity.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val name = runCatching {
            activity.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "Booking document"
        documents += TripDocument(name, uri.toString())
        render()
    }

    companion object {
        const val REQUEST_TRIP_DOCUMENT = 4101
    }
}
