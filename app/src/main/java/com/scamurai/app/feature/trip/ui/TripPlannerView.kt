package com.scamurai.app.feature.trip.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.scamurai.app.R
import com.scamurai.app.core.ui.DonutView
import com.scamurai.app.core.ui.SceneArt
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.trip.data.ItineraryItem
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
import java.util.Locale

/**
 * AI Trip Planner (design v2): four short steps (where · when & who · budget & style · extras),
 * then a picture-led plan with a budget donut, tabs and a day timeline. Prices stay labelled as
 * estimates; the finalized trip is saved on the phone and its offline pack is downloaded.
 */
class TripPlannerView(
    private val activity: Activity,
    private val service: TripPlannerService = TripPlannerService(),
    private val onOpenOfflineShield: () -> Unit = {},
) : FrameLayout(activity) {
    private enum class Mode { STEPS, LOADING, PLAN }

    private val ui = Ui(activity)
    private val store = TripStore(activity)
    private val pack = TripOfflinePack(activity)
    private val body = FrameLayout(activity)

    // Flow state
    private var mode = if (store.load() != null) Mode.PLAN else Mode.STEPS
    private var step = 1
    private var destination = ""
    private val searchInput = EditText(activity)
    private var startDate: Calendar? = null
    private var days = 3
    private var travellers = 2
    private var budget = 30000
    private var stay = "Mid-range hotel"
    private val interests = mutableSetOf("Heritage", "Food")
    private val food = mutableSetOf<String>()
    private val transport = mutableSetOf<String>()
    private val notesInput = ui.input("Anything else? e.g. travelling with kids", multiLine = true)
    private var error: String? = null

    // Plan state
    private var plan: TripPlan? = null
    private val selectedIds = mutableSetOf<String>()
    private val documents = mutableListOf<TripDocument>()
    private var tab = 0
    private var dayIndex = 0
    private var showScams = false
    private var packRunning = false
    private var packStatusView: TextView? = null

    init {
        setBackgroundColor(ui.color(R.color.canvas))
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // Keep focus on the container so the search box does not open the keyboard by itself.
        body.isFocusableInTouchMode = true
        body.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        searchInput.apply {
            hint = "Search a city or place"
            contentDescription = "Search a city or place"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            textSize = 15.5f
            setTextColor(ui.color(R.color.ink))
            setHintTextColor(ui.color(R.color.ink_muted))
            background = null
            setPadding(ui.dp(10), 0, 0, 0)
            setOnFocusChangeListener { _, focused -> if (!focused) destination = text.toString().trim().ifBlank { destination } }
        }
        render()
    }

    /** Called when the tab is shown: pick up changes made elsewhere (e.g. data deleted in Profile). */
    fun onTabShown() {
        if (mode == Mode.PLAN && plan == null && store.load() == null) mode = Mode.STEPS
        if (mode != Mode.LOADING) render()
    }

    /** Start a new trip with the destination already chosen (from Home's carousel). */
    fun startWith(place: String) {
        destination = place
        searchInput.setText("")
        plan = null
        error = null
        mode = Mode.STEPS
        step = 2
        render()
    }

    private fun render() {
        body.removeAllViews()
        body.requestFocus()
        when (mode) {
            Mode.STEPS -> renderStep()
            Mode.LOADING -> renderLoading()
            Mode.PLAN -> renderPlan()
        }
    }

    // ── Steps ───────────────────────────────────────────────────────────────────

    private fun stepScaffold(title: String, nextLabel: String, onNext: () -> Unit, content: LinearLayout.() -> Unit) {
        val column = ui.column()
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(ui.column().apply {
                setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(24))
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val canClose = step == 1 && store.load() != null
                    if (step > 1 || canClose) {
                        addView(ui.circleButton(if (step > 1) R.drawable.ic2_back else R.drawable.ic2_close, if (step > 1) "Back" else "Close") {
                            if (step > 1) { step--; error = null; render() } else { mode = Mode.PLAN; render() }
                        }.apply { background = ui.rounded(R.color.surface, 22, R.color.hairline) })
                    }
                    addView(ui.stepProgress(step, 4), LinearLayout.LayoutParams(0, ui.dp(5), 1f).apply {
                        marginStart = if (step > 1 || canClose) ui.dp(12) else 0; marginEnd = ui.dp(12)
                    })
                    addView(ui.text("$step of 4", 12.5f, R.color.ink_muted))
                })
                addView(ui.text(title, 30f, R.color.ink).apply { typeface = ui.serif; setLineSpacing(0f, 1.1f); layoutParams = ui.params(top = 22) })
                content()
                error?.let { addView(ui.banner(it, R.color.danger)) }
            })
        }
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        column.addView(View(activity).apply { setBackgroundColor(ui.color(R.color.hairline)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(1)))
        column.addView(ui.footer().apply {
            addView(ui.primaryWide(nextLabel, R.drawable.ic2_arrow_right) { onNext() }, LinearLayout.LayoutParams(0, ui.dp(54), 1f))
        })
        body.addView(column)
    }

    private fun renderStep() {
        when (step) {
            1 -> stepScaffold("Where are you going?", "Next: dates & people", {
                val typed = searchInput.text.toString().trim()
                if (typed.length >= 2) destination = typed
                if (destination.length < 2) { error = "Pick a destination or type one."; render() } else { error = null; step = 2; render() }
            }) {
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = ui.rounded(R.color.surface, 16, R.color.hairline)
                    setPadding(ui.dp(16), 0, ui.dp(12), 0)
                    layoutParams = ui.params(top = 16)
                    addView(ui.icon(R.drawable.ic2_search, R.color.ink_muted, 20))
                    (searchInput.parent as? ViewGroup)?.removeView(searchInput)
                    addView(searchInput, LinearLayout.LayoutParams(0, ui.dp(52), 1f))
                })
                addView(ui.label("Popular · offline pack included", top = 22))
                addView(ui.grid(2, SceneArt.destinations.map { d -> destinationCard(d) }, topDp = 10))
            }
            2 -> stepScaffold("When and who?", "Next: budget", { error = null; step = 3; render() }) {
                addView(ui.text(destination, 15f, R.color.brand, Typeface.BOLD).apply { layoutParams = ui.params(top = 6) })
                addView(rowCard(R.drawable.ic2_calendar, "Start date", startDate?.let { SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(it.time) } ?: "Any dates") { pickDate() })
                addView(stepperCard(R.drawable.ic2_calendar, "Days", days, 1, 14) { days = it })
                addView(stepperCard(R.drawable.ic2_users, "People", travellers, 1, 20) { travellers = it })
            }
            3 -> stepScaffold("What's your budget?", "Next: food & getting around", { error = null; step = 4; render() }) {
                addView(budgetCard())
                addView(ui.label("How do you like to stay?", top = 24))
                addView(ui.grid(3, listOf(
                    stayOption(R.drawable.ic2_bed, "Budget", "₹", "Guesthouse"),
                    stayOption(R.drawable.ic2_building, "Hotel", "₹₹", "Mid-range hotel"),
                    stayOption(R.drawable.ic2_star, "Premium", "₹₹₹", "Premium hotel"),
                ), gapDp = 10, topDp = 10))
                addView(ui.label("What do you enjoy?", top = 24))
                addView(ui.grid(3, listOf(
                    interestChip(R.drawable.ic2_heritage, "Heritage"),
                    interestChip(R.drawable.ic2_food, "Food"),
                    interestChip(R.drawable.ic2_leaf, "Nature"),
                    interestChip(R.drawable.ic2_bag, "Shopping"),
                    interestChip(R.drawable.ic2_flame, "Spiritual"),
                    interestChip(R.drawable.ic2_wave, "Beaches"),
                ), gapDp = 8, topDp = 10))
            }
            else -> stepScaffold("Anything else?", "Build my plan", { submit() }) {
                addView(ui.label("Food", top = 18))
                addView(ui.chipGroup(listOf("Vegetarian", "Non-veg", "Vegan", "Jain", "Street food", "No spicy"), food))
                addView(ui.label("Getting around", top = 20))
                addView(ui.chipGroup(listOf("Public transport", "Auto / taxi", "Rental car", "Walking"), transport))
                addView(ui.label("Notes", top = 20))
                (notesInput.parent as? ViewGroup)?.removeView(notesInput)
                addView(notesInput)
                addView(ui.text("Your trip details are sent to the Scamurai server to make suggestions. No account needed.", 12f, R.color.ink_muted).apply { layoutParams = ui.params(top = 12) })
            }
        }
    }

    private fun destinationCard(d: SceneArt.Destination): View {
        val selected = destination.equals(d.name, ignoreCase = true)
        return FrameLayout(activity).apply {
            background = ui.rounded(R.color.surface, 18, R.color.hairline)
            // The selection ring is drawn on top so the picture cannot cover it.
            if (selected) foreground = android.graphics.drawable.GradientDrawable().apply {
                setStroke(ui.dp(2), ui.color(R.color.brand)); cornerRadius = ui.dpf(18f)
            }
            ui.clip(this, 18)
            ui.pressable(this, 18)
            contentDescription = d.name + if (selected) ", selected" else ""
            setOnClickListener {
                destination = d.name
                searchInput.setText("")
                render()
            }
            addView(ui.column().apply {
                addView(ui.scene(d.scene, 100))
                addView(ui.column().apply {
                    setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12))
                    addView(ui.text(d.name, 16f, R.color.ink).apply { typeface = ui.serif })
                    addView(ui.text(d.area, 12f, R.color.ink_muted).apply { setPadding(0, ui.dp(2), 0, 0) })
                })
            })
            if (selected) addView(ui.icon(R.drawable.ic2_check, R.color.on_brand, 26).apply {
                background = ui.rounded(R.color.brand, 13)
                setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6))
            }, LayoutParams(ui.dp(26), ui.dp(26), Gravity.END).apply { topMargin = ui.dp(8); rightMargin = ui.dp(8) })
        }
    }

    private fun rowCard(icon: Int, label: String, value: String, onClick: () -> Unit): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = ui.rounded(R.color.surface, 18, R.color.hairline)
        setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
        layoutParams = ui.params(top = 16)
        contentDescription = "$label: $value"
        ui.pressable(this, 18)
        setOnClickListener { onClick() }
        addView(ui.iconTile(icon, R.color.link, size = 40, tileRes = R.color.surface_sunken))
        addView(ui.column().apply {
            layoutParams = ui.weighted(start = 12)
            addView(ui.text(label, 12.5f, R.color.ink_muted))
            addView(ui.text(value, 16f, R.color.ink, Typeface.BOLD).apply { setPadding(0, ui.dp(2), 0, 0) })
        })
        addView(ui.icon(R.drawable.ic2_chevron_right, R.color.ink_muted, 18))
    }

    private fun stepperCard(icon: Int, label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit): View =
        LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.rounded(R.color.surface, 18, R.color.hairline)
            setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(12))
            layoutParams = ui.params(top = 12)
            addView(ui.iconTile(icon, R.color.link, size = 40, tileRes = R.color.surface_sunken))
            addView(ui.text(label, 16f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.weighted(start = 12) })
            addView(roundStep("−", "Fewer $label") { if (value > min) { onChange(value - 1); render() } })
            addView(ui.text(value.toString(), 18f, R.color.ink, Typeface.BOLD).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(ui.dp(44), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            addView(roundStep("+", "More $label") { if (value < max) { onChange(value + 1); render() } })
        }

    private fun roundStep(symbol: String, description: String, onClick: () -> Unit): TextView =
        ui.text(symbol, 22f, R.color.ink).apply {
            gravity = Gravity.CENTER
            background = ui.rounded(R.color.surface, 22, R.color.hairline)
            contentDescription = description
            isClickable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ui.dp(44), ui.dp(44))
        }

    private fun budgetCard(): View = ui.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        background = ui.rounded(R.color.surface, 24, R.color.hairline)
        setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20))
        layoutParams = ui.params(top = 18)
        val amount = ui.text(formatRupees(budget.toDouble()), 44f, R.color.ink).apply { typeface = ui.serif; gravity = Gravity.CENTER }
        val perDay = ui.text("", 13f, R.color.success, Typeface.BOLD)
        val perDayPill = LinearLayout(activity).apply {
            setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6))
            addView(perDay)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(12) }
        }
        fun refresh() {
            amount.text = formatRupees(budget.toDouble())
            val daily = budget / travellers.coerceAtLeast(1) / days.coerceAtLeast(1)
            val (word, tone) = when {
                daily >= 3000 -> "comfortable" to R.color.success
                daily >= 1500 -> "doable" to R.color.link
                else -> "tight" to R.color.caution
            }
            perDay.text = "≈ ${formatRupees(daily.toDouble())} per person a day · $word"
            perDay.setTextColor(ui.color(tone))
            perDayPill.background = android.graphics.drawable.GradientDrawable().apply {
                val c = ui.color(tone)
                setColor(android.graphics.Color.argb(26, android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c)))
                cornerRadius = ui.dpf(12f)
            }
        }
        val slider = SeekBar(activity).apply {
            max = 199
            progress = (budget / 1000 - 1).coerceIn(0, 199)
            contentDescription = "Budget"
            progressTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.brand))
            thumbTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.brand))
            layoutParams = ui.params(top = 16)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) { budget = (p + 1) * 1000; refresh() } }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(roundStep("−", "Decrease budget") { budget = (budget - 1000).coerceAtLeast(1000); slider.progress = budget / 1000 - 1; refresh() })
            addView(amount, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(roundStep("+", "Increase budget") { budget = (budget + 1000).coerceAtMost(200000); slider.progress = budget / 1000 - 1; refresh() })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(ui.text("for $travellers ${if (travellers == 1) "person" else "people"} · $days ${if (days == 1) "day" else "days"}", 13.5f, R.color.ink_muted).apply { setPadding(0, ui.dp(4), 0, 0) })
        addView(slider)
        addView(perDayPill)
        refresh()
    }

    private fun stayOption(icon: Int, label: String, price: String, value: String): View {
        val on = stay == value
        return ui.column().apply {
            gravity = Gravity.CENTER
            background = if (on) ui.rounded(R.color.brand_tint, 18).apply { setStroke(ui.dp(2), ui.color(R.color.brand)) } else ui.rounded(R.color.surface, 18, R.color.hairline)
            setPadding(0, ui.dp(16), 0, ui.dp(16))
            contentDescription = "$label stay" + if (on) ", selected" else ""
            ui.pressable(this, 18)
            setOnClickListener { stay = value; render() }
            addView(ui.icon(icon, if (on) R.color.brand else R.color.ink_muted, 26))
            addView(ui.text(label, 13.5f, if (on) R.color.brand_deep else R.color.ink, Typeface.BOLD).apply { setPadding(0, ui.dp(6), 0, 0) })
            addView(ui.text(price, 12f, if (on) R.color.brand_deep else R.color.ink_muted).apply { setPadding(0, ui.dp(2), 0, 0) })
        }
    }

    private fun interestChip(icon: Int, label: String): View {
        val on = label in interests
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = if (on) ui.rounded(R.color.ink, 22) else ui.rounded(R.color.surface, 22, R.color.hairline)
            minimumHeight = ui.dp(44)
            contentDescription = label + if (on) ", selected" else ""
            isClickable = true
            setOnClickListener { if (on) interests -= label else interests += label; render() }
            addView(ui.icon(icon, if (on) R.color.on_brand else R.color.ink_muted, 16))
            addView(ui.text(label, 13.5f, if (on) R.color.on_brand else R.color.ink, if (on) Typeface.BOLD else Typeface.NORMAL).apply { setPadding(ui.dp(6), 0, 0, 0) })
        }
    }

    private fun pickDate() {
        val now = Calendar.getInstance()
        val initial = startDate ?: now
        DatePickerDialog(activity, { _, y, m, d ->
            startDate = Calendar.getInstance().apply { set(y, m, d) }
            render()
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.minDate = now.timeInMillis - 1000
        }.show()
    }

    private fun submit() {
        val request = TripRequest(
            destination = destination,
            startDate = startDate?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(it.time) },
            days = days,
            budget = budget.toDouble(),
            travellers = travellers,
            accommodation = stay,
            interests = interests.toList(),
            food = food.toList(),
            transport = transport.toList(),
            notes = notesInput.text.toString().trim(),
        )
        error = null
        mode = Mode.LOADING
        render()
        service.plan(request) { result ->
            result.onSuccess {
                plan = it
                selectedIds.clear()
                documents.clear()
                it.recommendations.groupBy { r -> r.category }.values.forEach { list -> list.firstOrNull()?.let { r -> selectedIds += r.id } }
                tab = 0
                dayIndex = 0
                mode = Mode.PLAN
            }.onFailure {
                error = it.message ?: "Something went wrong. Please try again."
                mode = Mode.STEPS
                step = 4
            }
            render()
        }
    }

    private fun renderLoading() {
        body.addView(ui.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ui.dp(20), ui.dp(60), ui.dp(20), ui.dp(20))
            addView(ui.scene(SceneArt.forDestination(destination), 200, radius = 24))
            addView(ProgressBar(activity).apply {
                indeterminateTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.brand))
                layoutParams = LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)).apply { topMargin = ui.dp(28) }
            })
            addView(ui.text("Planning your $destination trip…", 22f, R.color.ink).apply { typeface = ui.serif; gravity = Gravity.CENTER; layoutParams = ui.params(top = 16) })
            addView(ui.text("Splitting your budget and finding places. The first plan can take up to a minute.", 14f, R.color.ink_muted).apply { gravity = Gravity.CENTER; layoutParams = ui.params(top = 8) })
        })
    }

    // ── Plan ────────────────────────────────────────────────────────────────────

    private fun renderPlan() {
        val saved = store.load()
        val current = plan ?: saved?.plan ?: run { mode = Mode.STEPS; renderStep(); return }
        val isSaved = plan == null || (saved != null && saved.plan.raw.toString() == current.raw.toString())
        val activeSelected = if (plan == null && saved != null) saved.selectedIds else selectedIds
        val activeDocs = if (plan == null && saved != null) saved.documents else documents

        val column = ui.column()
        val content = ui.column()
        column.addView(ScrollView(activity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        content.addView(FrameLayout(activity).apply {
            addView(ui.scene(SceneArt.forDestination(current.destination), 260), LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(260)))
            if (!isSaved) addView(ui.circleButton(R.drawable.ic2_back, "Change trip details") { mode = Mode.STEPS; step = 3; render() },
                LayoutParams(ui.dp(44), ui.dp(44)).apply { leftMargin = ui.dp(16); topMargin = ui.dp(16) })
            addView(ui.circleButton(R.drawable.ic2_share, "Share trip") {
                shareTrip(SavedTrip(current, activeSelected.toSet(), activeDocs.toList(), System.currentTimeMillis()))
            }, LayoutParams(ui.dp(44), ui.dp(44), Gravity.END).apply { rightMargin = ui.dp(16); topMargin = ui.dp(16) })
        })

        val sheet = ui.sheet(28)
        content.addView(sheet)
        sheet.addView(ui.text(current.destination, 32f, R.color.ink).apply { typeface = ui.serif })
        sheet.addView(ui.text(listOfNotNull(dateRange(current), "${current.travellers} ${if (current.travellers == 1) "traveller" else "travellers"}",
            if (current.generatedByAi) "AI suggestions" else "Basic plan").joinToString(" · "), 14f, R.color.ink_muted).apply { layoutParams = ui.params(top = 4) })
        if (isSaved) {
            sheet.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ui.params(top = 12)
                addView(ui.pill("Saved offline", R.color.success, withCheck = true))
                val status = store.packStatus
                // A status that still says "Downloading…/Preparing…" while nothing is running means
                // the app was closed mid-download: say so and offer to resume.
                val interrupted = !packRunning && status != null &&
                    (status.startsWith("Preparing") || status.startsWith("Downloading") || status.contains(". Downloading") || status.startsWith("Finding"))
                if (interrupted) {
                    addView(ui.text("The offline download was interrupted.", 12.5f, R.color.caution).apply { layoutParams = ui.params(top = 6) })
                    addView(ui.textButton("Resume download").apply {
                        setOnClickListener { saved?.let { preparePack(it) } }
                    })
                } else if (status != null) {
                    addView(ui.text(status, 12.5f, if (packRunning) R.color.link else R.color.ink_muted).apply {
                        layoutParams = ui.params(top = 6)
                        packStatusView = this
                    })
                }
            })
        }

        sheet.addView(budgetSummary(current))
        scamStrip(current.destination)?.let { sheet.addView(it) }

        sheet.addView(ui.segmented(listOf("Days", "Stay", "Eat", "See", "Go"), tab) { tab = it; render() }.apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = ui.dp(20)
        })
        when (tab) {
            0 -> renderDays(sheet, current)
            else -> {
                val category = listOf("stay", "food", "attraction", "transport")[tab - 1]
                val items = current.recommendations.filter { it.category == category }
                if (items.isEmpty()) sheet.addView(ui.body("No suggestions in this section.", top = 14))
                items.forEach { sheet.addView(recommendationCard(it, activeSelected, editable = !isSaved)) }
            }
        }
        sheet.addView(ui.text(current.caveats.firstOrNull() ?: "Prices are estimates. Confirm with the provider before paying.", 12.5f, R.color.ink_muted).apply { layoutParams = ui.params(top = 14) })

        column.addView(View(activity).apply { setBackgroundColor(ui.color(R.color.hairline)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(1)))
        column.addView(ui.footer().apply {
            addView(ui.button(if (activeDocs.isEmpty()) "Bookings" else "Bookings (${activeDocs.size})").apply {
                setOnClickListener { showBookings(isSaved) }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(54)).apply { marginEnd = ui.dp(10) }
            })
            if (isSaved) {
                addView(ui.primaryWide("New trip") {
                    plan = null; destination = ""; error = null; step = 1; mode = Mode.STEPS; render()
                }, LinearLayout.LayoutParams(0, ui.dp(54), 1f))
            } else {
                addView(ui.primaryWide("Save offline", R.drawable.ic2_download) {
                    val savedTrip = SavedTrip(current, selectedIds.toSet(), documents.toList(), System.currentTimeMillis())
                    store.save(savedTrip)
                    plan = null
                    Toast.makeText(activity, "Trip saved. Downloading the offline map…", Toast.LENGTH_SHORT).show()
                    preparePack(savedTrip)
                }, LinearLayout.LayoutParams(0, ui.dp(54), 1f))
            }
        })
        body.addView(column)
    }

    private fun dateRange(plan: TripPlan): String? {
        val start = plan.startDate ?: return "${plan.days} ${if (plan.days == 1) "day" else "days"}"
        return runCatching {
            val cal = Calendar.getInstance().apply { time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(start)!! }
            val first = SimpleDateFormat("d", Locale.getDefault()).format(cal.time)
            cal.add(Calendar.DAY_OF_MONTH, plan.days - 1)
            "$first–${SimpleDateFormat("d MMM", Locale.getDefault()).format(cal.time)}"
        }.getOrNull()
    }

    private fun formatK(amount: Double): String =
        if (amount >= 1000) "₹" + String.format(Locale.US, "%.1f", amount / 1000).removeSuffix(".0") + "k" else formatRupees(amount)

    private fun budgetSummary(plan: TripPlan): View = ui.column().apply {
        layoutParams = ui.params(top = 16)
        val colors = mapOf(
            "accommodation" to ui.color(R.color.brand), "food" to ui.color(R.color.marigold),
            "activities" to ui.color(R.color.plum), "transport" to ui.color(R.color.link), "reserve" to 0xFFCFC6B6.toInt(),
        )
        val short = mapOf("accommodation" to "Stay", "food" to "Food", "activities" to "Activities", "transport" to "Transport", "reserve" to "Reserve")
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.rounded(R.color.surface, 22, R.color.hairline)
            setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
            addView(DonutView(activity, plan.budget.map { it.percent.toFloat() to (colors[it.category] ?: ui.color(R.color.ink_faint)) }).apply {
                contentDescription = "Budget split: " + plan.budget.joinToString { "${it.label} ${it.percent}%" }
            }, LinearLayout.LayoutParams(ui.dp(104), ui.dp(104)))
            addView(ui.column().apply {
                layoutParams = ui.weighted(start = 16)
                addView(ui.text("Plan estimate", 12.5f, R.color.ink_muted))
                addView(ui.text(plan.estimatedTotal?.let { "≈ ${formatRupees(it)}" } ?: "Not available", 26f, R.color.ink).apply { typeface = ui.serif })
                addView(ui.text("of ${formatRupees(plan.totalBudget)} budget", 13f, R.color.ink_muted))
                addView((if (plan.overBudget) ui.pill("Over budget", R.color.caution) else ui.pill("Fits, reserve untouched", R.color.success)).apply {
                    (layoutParams as LinearLayout.LayoutParams).topMargin = ui.dp(8)
                })
            })
        })
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ui.params(top = 10)
            plan.budget.chunked(3).forEach { rowLines ->
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = ui.params(top = 4)
                    rowLines.forEach { line ->
                        addView(View(activity).apply {
                            background = android.graphics.drawable.GradientDrawable().apply { setColor(colors[line.category] ?: 0); cornerRadius = ui.dpf(5f) }
                        }, LinearLayout.LayoutParams(ui.dp(9), ui.dp(9)).apply { gravity = Gravity.CENTER_VERTICAL; marginEnd = ui.dp(6) })
                        addView(ui.text("${short[line.category] ?: line.label} ${formatK(line.amount)}", 12.5f, R.color.ink_muted), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = ui.dp(14) })
                    }
                })
            }
        })
        if (plan.overBudget) {
            addView(ui.banner(plan.budgetWarning ?: "This plan may go over your budget.", R.color.caution))
            plan.alternatives.take(3).forEach { addView(ui.body("•  $it", R.color.ink, top = 6)) }
        }
    }

    private fun scamStrip(destination: String): View? {
        val advisories = pack.scamAdvisories(destination)
        if (advisories.isEmpty()) return null
        return ui.column().apply {
            background = ui.rounded(R.color.surface_sunken, 16)
            layoutParams = ui.params(top = 14)
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
                ui.pressable(this, 16)
                contentDescription = "${advisories.size} scams to know about in $destination"
                setOnClickListener { showScams = !showScams; render() }
                addView(ui.icon(R.drawable.ic2_alert, R.color.caution, 22))
                addView(ui.text("${advisories.size} scams to know about in $destination", 14f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.weighted(start = 12) })
                addView(ui.icon(R.drawable.ic2_chevron_down, R.color.caution, 18).apply { rotation = if (showScams) 180f else 0f })
            })
            if (showScams) addView(ui.column().apply {
                setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(14))
                advisories.forEach { a ->
                    addView(ui.text(a.substringBefore(':').trim(), 14f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.params(top = 8) })
                    addView(ui.text(a.substringAfter(':', "").trim(), 13.5f, R.color.ink_muted).apply { layoutParams = ui.params(top = 2) })
                }
            })
        }
    }

    private fun renderDays(sheet: LinearLayout, plan: TripPlan) {
        if (plan.itinerary.isEmpty()) return
        dayIndex = dayIndex.coerceIn(0, plan.itinerary.lastIndex)
        val chips = plan.itinerary.mapIndexed { index, day ->
            val on = index == dayIndex
            val (top, big) = day.date?.let { d ->
                runCatching {
                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d)!!
                    SimpleDateFormat("EEE", Locale.getDefault()).format(date) to SimpleDateFormat("d", Locale.getDefault()).format(date)
                }.getOrNull()
            } ?: ("Day" to day.day.toString())
            ui.column().apply {
                gravity = Gravity.CENTER
                background = if (on) ui.rounded(R.color.ink, 16) else ui.rounded(R.color.surface, 16, R.color.hairline)
                setPadding(0, ui.dp(10), 0, ui.dp(10))
                contentDescription = "Day ${day.day}" + if (on) ", selected" else ""
                isClickable = true
                setOnClickListener { dayIndex = index; render() }
                addView(ui.text(top, 12f, if (on) R.color.hairline else R.color.ink_muted))
                addView(ui.text(big, 17f, if (on) R.color.on_brand else R.color.ink, Typeface.BOLD).apply { setPadding(0, ui.dp(2), 0, 0) })
            }
        }
        sheet.addView(ui.grid(minOf(plan.itinerary.size, 4).coerceAtLeast(3), chips, gapDp = 8, topDp = 14))
        val day = plan.itinerary[dayIndex]
        sheet.addView(ui.text(day.title, 20f, R.color.ink).apply { typeface = ui.serif; layoutParams = ui.params(top = 20) })
        day.items.forEachIndexed { index, item -> sheet.addView(itineraryRow(item, index == 0, plan.destination)) }
    }

    private fun itineraryRow(item: ItineraryItem, first: Boolean, destination: String): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = ui.rounded(R.color.surface, 18, R.color.hairline)
        setPadding(ui.dp(12), ui.dp(12), ui.dp(14), ui.dp(12))
        layoutParams = ui.params(top = 10)
        val text = (item.title + " " + item.details).lowercase(Locale.ROOT)
        val (icon, tint, tile, kind) = when {
            listOf("lunch", "dinner", "breakfast", "food", "thali", "cafe", "restaurant", "eat").any { it in text } -> listOf(R.drawable.ic2_food, R.color.caution, R.color.surface_sunken, "Food")
            listOf("market", "bazaar", "shop").any { it in text } -> listOf(R.drawable.ic2_bag, R.color.plum, R.color.surface_sunken, "Markets")
            listOf("taxi", "auto", "train", "flight", "travel", "check in", "airport", "station").any { it in text } -> listOf(R.drawable.ic2_pin, R.color.link, R.color.surface_sunken, "Travel")
            else -> listOf(R.drawable.ic2_heritage, R.color.link, R.color.surface_sunken, "Sight")
        }
        if (first && kind == "Sight") {
            addView(ui.scene(SceneArt.forDestination(destination), 52, radius = 14).apply { layoutParams = LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)) })
        } else {
            addView(ui.iconTile(icon as Int, tint as Int, size = 52, tileRes = tile as Int).apply { setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14)) })
        }
        addView(ui.column().apply {
            layoutParams = ui.weighted(start = 12)
            addView(ui.text(listOf(item.timeSlot, kind as String).filter { it.isNotBlank() }.joinToString(" · "), 12f, R.color.ink_muted))
            addView(ui.text(item.title, 15f, R.color.ink, Typeface.BOLD).apply { setPadding(0, ui.dp(2), 0, 0) })
        })
        val cost = item.estimatedCost
        addView(ui.text(if (cost == null) "" else if (cost == 0.0) "Free" else "≈ ${formatRupees(cost)}", 13f, if (cost == 0.0) R.color.ink_muted else R.color.caution, Typeface.BOLD))
    }

    private fun recommendationCard(rec: Recommendation, selected: Set<String>, editable: Boolean): View = ui.card().apply {
        val inTrip = rec.id in selected
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text(rec.name, 16f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.weighted() })
            if (editable) {
                addView((if (inTrip) ui.pill("In my trip", R.color.success, withCheck = true) else ui.pill("Add", R.color.link)).apply {
                    isClickable = true
                    contentDescription = if (inTrip) "Remove ${rec.name} from trip" else "Add ${rec.name} to trip"
                    setOnClickListener { if (inTrip) selectedIds -= rec.id else selectedIds += rec.id; render() }
                })
            } else if (inTrip) addView(ui.pill("In my trip", R.color.success, withCheck = true))
        })
        if (rec.description.isNotBlank()) addView(ui.text(rec.description, 13.5f, R.color.ink_muted).apply {
            maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.25f); layoutParams = ui.params(top = 6)
        })
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = ui.params(top = 10)
            addView(ui.text(rec.estimatedPrice?.let { "${formatRupees(it)} ${rec.priceUnit}".trim() } ?: "Price not available", 14f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.weighted() })
            addView(when (rec.priceStatus) {
                "confirmed" -> ui.pill("Confirmed", R.color.success)
                "estimated" -> ui.pill("Estimate", R.color.caution)
                else -> ui.pill("Not checked", R.color.caution)
            })
        })
        if (rec.bookingUrl.startsWith("https://")) addView(ui.textButton(if (rec.category == "stay") "Search & book" else "Open in maps").apply {
            setOnClickListener { openUrl(rec.bookingUrl) }
        })
    }

    // ── Bookings, offline pack, sharing ─────────────────────────────────────────

    private fun showBookings(isSaved: Boolean) {
        val docs = if (isSaved) store.load()?.documents.orEmpty() else documents
        val content = ui.column().apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0) }
        content.addView(ui.text("Confirmations and tickets stay on this phone and open offline.", 13.5f, R.color.ink_muted))
        if (docs.isEmpty()) content.addView(ui.body("Nothing attached yet.", top = 12))
        docs.forEach { doc ->
            content.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ui.rounded(R.color.input_bg, 12, R.color.hairline)
                setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
                layoutParams = ui.params(top = 10)
                addView(ui.icon(R.drawable.ic2_doc, R.color.ink_muted, 20))
                addView(ui.text(doc.name, 14f, R.color.ink).apply { layoutParams = ui.weighted(start = 10) })
                if (isSaved) addView(ui.textButton("Open").apply { setOnClickListener { openDoc(doc) } })
                else addView(ui.textButton("Remove", R.color.danger).apply { setOnClickListener { documents.remove(doc); render() } })
            })
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Bookings")
            .setView(content)
            .setNegativeButton("Close", null)
        if (!isSaved) dialog.setPositiveButton("Attach document") { _, _ -> pickDocument() }
        dialog.show()
    }

    private fun openDoc(doc: TripDocument) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(doc.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: Exception) {
            Toast.makeText(activity, "This document can no longer be opened.", Toast.LENGTH_LONG).show()
        }
    }

    private fun preparePack(trip: SavedTrip) {
        if (packRunning) return
        packRunning = true
        store.packStatus = "Preparing the offline pack…"
        render()
        pack.prepare(
            trip.plan.destination,
            onStatus = { status ->
                store.packStatus = status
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
        runCatching { activity.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = runCatching {
            activity.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "Booking document"
        documents += TripDocument(name, uri.toString())
        render()
        Toast.makeText(activity, "Attached $name", Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val REQUEST_TRIP_DOCUMENT = 4101
    }
}
