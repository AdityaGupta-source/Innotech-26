package com.scamurai.app.feature.emergency.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.scamurai.app.R
import com.scamurai.app.core.ui.Ui
import com.scamurai.app.feature.emergency.data.EmergencyContacts
import com.scamurai.app.feature.emergency.data.IncidentReport
import com.scamurai.app.feature.emergency.data.IncidentStore
import com.scamurai.app.feature.offline.data.OfflineShieldRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Emergency & Police Assistance. Everything here works offline except the map search and the
 * official portals. The incident workflow is a DEMO: it never contacts any police system.
 */
class EmergencyView(private val activity: Activity) : FrameLayout(activity) {
    private enum class Step { HOME, FORM, REVIEW, DONE }

    private val ui = Ui(activity)
    private val store = IncidentStore(activity)
    private val root = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ui.dp(18), ui.dp(22), ui.dp(18), ui.dp(32))
    }
    private val scroll = ScrollView(activity).apply {
        isFillViewport = true
        setBackgroundColor(ui.color(R.color.midnight_navy))
        addView(root)
    }

    private var step = Step.HOME
    private val type = mutableSetOf<String>()
    private val titleInput = ui.input("Short title, e.g. Phone snatched near market")
    private val whenInput = ui.input("When? e.g. Today around 7:30 pm")
    private val whereInput = ui.input("Where? Street, landmark or area")
    private val descriptionInput = ui.input("What happened, in your own words", multiLine = true)
    private val peopleInput = ui.input("People involved (optional): appearance, vehicle number…", multiLine = true)
    private val evidenceInput = ui.input("Evidence you have (optional): photos, receipts, chat screenshots…")
    private var formError: String? = null
    private var lastReport: IncidentReport? = null

    init {
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        render()
    }

    private fun render() {
        root.removeAllViews()
        when (step) {
            Step.HOME -> renderHome()
            Step.FORM -> renderForm()
            Step.REVIEW -> renderReview()
            Step.DONE -> renderDone()
        }
        scroll.post { scroll.scrollTo(0, 0) }
    }

    // ── Home ────────────────────────────────────────────────────────────────────

    private fun renderHome() {
        root.addView(ui.label("Emergency & Police", top = 0))
        root.addView(ui.text("Get help fast", 24f, R.color.text_white, Typeface.BOLD).apply { layoutParams = ui.params(top = 6) })
        root.addView(ui.body("These numbers are saved in the app and work without internet. Calls need mobile signal."))

        root.addView(ui.card().apply {
            addView(ui.title("In danger right now?"))
            addView(ui.body("112 is India's single emergency number for police, fire and ambulance. Your phone's dialer will open — press call to connect."))
            addView(ui.button("Call 112", danger = true).apply {
                textSize = 18f
                layoutParams = ui.params(height = ui.dp(60), top = 14)
                setOnClickListener { dial("112") }
            })
        })

        root.addView(ui.card().apply {
            addView(ui.title("Helplines"))
            EmergencyContacts.helplines.forEach { line ->
                addView(ui.divider())
                val row = ui.row()
                val texts = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = ui.weighted()
                    addView(ui.text(line.name, 14f, R.color.text_white, Typeface.BOLD))
                    if (line.note.isNotBlank()) addView(ui.body(line.note, top = 3).apply { textSize = 12f })
                }
                row.addView(texts)
                row.addView(ui.button("Call ${line.number}").apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(42))
                    minHeight = ui.dp(42)
                    setOnClickListener { dial(line.number) }
                })
                addView(row)
            }
        })

        root.addView(policeStationsCard())
        root.addView(whichRouteCard())

        root.addView(ui.card().apply {
            addView(ui.title("Prepare an incident report"))
            addView(ui.banner("DEMO ONLY — this prepares a report on your phone. It does not send anything to the police and does not file an FIR.", R.color.warning_amber))
            addView(ui.body("Writing things down while they are fresh helps when you speak to the police. You can copy or share the report yourself."))
            addView(ui.button("Start a report", primary = true).apply {
                setOnClickListener {
                    step = Step.FORM
                    render()
                }
            })
        })

        val reports = store.all()
        if (reports.isNotEmpty()) root.addView(savedReportsCard(reports))

        root.addView(ui.card().apply {
            addView(ui.title("Stay safe"))
            listOf(
                "Move to a busy, well-lit place before making calls.",
                "Do not hand over your passport to anyone except officials at a counter.",
                "For fraud, call 1930 quickly — banks can sometimes freeze the money.",
                "Note vehicle numbers, shop names and times. Take photos if it is safe.",
                "You can ask for a female police officer when reporting harassment.",
            ).forEach { addView(ui.body("•  $it", R.color.text_white, top = 6)) }
        })
    }

    private fun policeStationsCard(): View = ui.card().apply {
        addView(ui.title("Nearby police"))
        val region = runCatching { OfflineShieldRepository(activity).getStoredRegion() }.getOrNull()
        val stations = region?.markers?.filter { it.type == "police" || it.type == "helpline" }.orEmpty()
        if (stations.isEmpty()) {
            addView(ui.body("No offline police list yet. Choose your destination in Offline Shield to save local police and help desks for offline use."))
        } else {
            addView(ui.body("Saved offline for ${region!!.regionTitle}:"))
            stations.forEach { marker ->
                addView(ui.divider())
                addView(ui.text(marker.title, 14f, R.color.text_white, Typeface.BOLD).apply { layoutParams = ui.params(top = 10) })
                if (marker.description.isNotBlank()) addView(ui.body(marker.description, top = 3))
                addView(ui.button("Directions").apply {
                    setOnClickListener {
                        openUri("geo:${marker.latitude},${marker.longitude}?q=${marker.latitude},${marker.longitude}(${Uri.encode(marker.title)})")
                    }
                })
            }
        }
        addView(ui.button("Find police stations near me (needs internet)").apply {
            setOnClickListener { openUri("geo:0,0?q=${Uri.encode("police station")}") }
        })
    }

    private fun whichRouteCard(): View = ui.card().apply {
        addView(ui.title("Which kind of report do I need?"))
        addView(ui.label("Consumer complaint"))
        addView(ui.body("Overcharging, a fake product or a bad service. No crime involved. Call 1915 or use the National Consumer Helpline.", R.color.text_white, top = 4))
        addView(ui.button("Open consumerhelpline.gov.in").apply { setOnClickListener { openUri(EmergencyContacts.CONSUMER_PORTAL) } })
        addView(ui.label("Police complaint"))
        addView(ui.body("Theft, threats, harassment, cheating. Go to the nearest police station or call 112. For online or UPI fraud, call 1930 or use the cyber crime portal.", R.color.text_white, top = 4))
        addView(ui.button("Open cybercrime.gov.in").apply { setOnClickListener { openUri(EmergencyContacts.CYBER_PORTAL) } })
        addView(ui.label("FIR (First Information Report)"))
        addView(ui.body("Only the police can register an FIR for a serious offence. Ask for a free copy and the FIR number. No app — including Scamurai — can file an FIR for you.", R.color.text_white, top = 4))
    }

    private fun savedReportsCard(reports: List<IncidentReport>): View = ui.card().apply {
        addView(ui.title("Your demo reports"))
        addView(ui.body("Stored only on this phone. Delete them when you no longer need them."))
        reports.forEach { report ->
            addView(ui.divider())
            addView(ui.text("${report.reference} · ${report.title}", 14f, R.color.text_white, Typeface.BOLD).apply { layoutParams = ui.params(top = 10) })
            addView(ui.body("${report.type} · ${formatDate(report.createdAt)}", top = 3))
            val row = ui.row()
            row.addView(ui.button("Share").apply { layoutParams = ui.weighted(); setOnClickListener { share(report) } })
            row.addView(ui.button("Delete").apply {
                layoutParams = ui.weighted(start = 8)
                setOnClickListener {
                    store.delete(report.reference)
                    render()
                }
            })
            addView(row)
        }
    }

    // ── Form → Review → Done ────────────────────────────────────────────────────

    private fun renderForm() {
        root.addView(backLink("Cancel") { step = Step.HOME; formError = null; render() })
        root.addView(ui.text("Incident details", 24f, R.color.text_white, Typeface.BOLD).apply { layoutParams = ui.params(top = 10) })
        root.addView(ui.banner("DEMO ONLY — nothing you enter here is sent anywhere. It stays on this phone.", R.color.warning_amber))
        root.addView(ui.card().apply {
            addView(ui.label("What kind of incident?", top = 0))
            addView(ui.chipGroup(listOf("Theft", "Harassment", "Fraud / scam", "Threat", "Assault", "Lost item", "Other"), type, single = true))
            addView(ui.label("Title")); addView(titleInput.detach())
            addView(ui.label("When")); addView(whenInput.detach())
            addView(ui.label("Where")); addView(whereInput.detach())
            addView(ui.label("What happened")); addView(descriptionInput.detach())
            addView(ui.label("People involved")); addView(peopleInput.detach())
            addView(ui.label("Evidence")); addView(evidenceInput.detach())
            addView(ui.body("Only add what is needed. Do not enter passport, bank or card numbers.", top = 10).apply { textSize = 12f })
            formError?.let { addView(ui.banner(it, R.color.danger_coral)) }
            addView(ui.button("Review report", primary = true).apply {
                layoutParams = ui.params(height = ui.dp(52), top = 16)
                setOnClickListener {
                    formError = when {
                        type.isEmpty() -> "Choose what kind of incident this is."
                        titleInput.text.isBlank() -> "Add a short title."
                        descriptionInput.text.toString().trim().length < 10 -> "Describe what happened (at least a sentence)."
                        else -> null
                    }
                    step = if (formError == null) Step.REVIEW else Step.FORM
                    render()
                }
            })
        })
    }

    private fun draft(reference: String = "DEMO-PENDING") = IncidentReport(
        reference = reference,
        createdAt = System.currentTimeMillis(),
        type = type.firstOrNull() ?: "Other",
        title = titleInput.text.toString().trim(),
        whenText = whenInput.text.toString().trim(),
        location = whereInput.text.toString().trim(),
        description = descriptionInput.text.toString().trim(),
        peopleInvolved = peopleInput.text.toString().trim(),
        evidenceNotes = evidenceInput.text.toString().trim(),
    )

    private fun renderReview() {
        root.addView(backLink("Edit details") { step = Step.FORM; render() })
        root.addView(ui.text("Review your report", 24f, R.color.text_white, Typeface.BOLD).apply { layoutParams = ui.params(top = 10) })
        val report = draft()
        root.addView(ui.card().apply {
            listOf(
                "Type" to report.type,
                "Title" to report.title,
                "When" to report.whenText,
                "Where" to report.location,
                "What happened" to report.description,
                "People involved" to report.peopleInvolved,
                "Evidence" to report.evidenceNotes,
            ).filter { it.second.isNotBlank() }.forEachIndexed { index, (label, value) ->
                addView(ui.label(label, top = if (index == 0) 0 else 14))
                addView(ui.body(value, R.color.text_white, top = 4))
            }
        })
        val confirm = CheckBox(activity).apply {
            text = "I understand this is a demonstration. It will NOT be sent to the police and is NOT an FIR."
            setTextColor(ui.color(R.color.text_white))
            textSize = 13f
            buttonTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.electric_green))
            layoutParams = ui.params(top = 14)
        }
        root.addView(confirm)
        root.addView(ui.button("Create demo report", primary = true).apply {
            layoutParams = ui.params(height = ui.dp(52), top = 12)
            setOnClickListener {
                if (!confirm.isChecked) {
                    Toast.makeText(activity, "Tick the box to confirm you understand this is a demo.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val saved = draft(IncidentStore.newDemoReference())
                store.add(saved)
                lastReport = saved
                clearForm()
                step = Step.DONE
                render()
            }
        })
    }

    private fun renderDone() {
        val report = lastReport ?: run { step = Step.HOME; render(); return }
        root.addView(ui.card().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(ui.label("Demo report created", top = 0).apply { gravity = Gravity.CENTER })
            addView(ui.text(report.reference, 30f, R.color.electric_green, Typeface.BOLD).apply {
                gravity = Gravity.CENTER
                layoutParams = ui.params(top = 10)
            })
            addView(ui.body("Simulated reference number", top = 6).apply { gravity = Gravity.CENTER })
        })
        root.addView(ui.banner(
            "No real submission happened. The police have NOT received this report and no FIR has been registered. " +
                "To report for real, call 112 or visit the nearest police station and show them this report.",
            R.color.warning_amber,
        ))
        root.addView(ui.card().apply {
            addView(ui.title("What next?"))
            addView(ui.button("Call 112", danger = true).apply { setOnClickListener { dial("112") } })
            addView(ui.button("Copy report text").apply {
                setOnClickListener {
                    val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Incident report", report.asText()))
                    Toast.makeText(activity, "Report copied", Toast.LENGTH_SHORT).show()
                }
            })
            addView(ui.button("Share report…").apply { setOnClickListener { share(report) } })
            addView(ui.button("Done", primary = true).apply {
                setOnClickListener { step = Step.HOME; render() }
            })
        })
    }

    private fun clearForm() {
        type.clear()
        listOf(titleInput, whenInput, whereInput, descriptionInput, peopleInput, evidenceInput).forEach { it.setText("") }
        formError = null
    }

    // ── Helpers ─────────────────────────────────────────────────────────────────

    private fun backLink(label: String, onClick: () -> Unit) =
        ui.text("‹  $label", 14f, R.color.accent_blue, Typeface.BOLD).apply {
            setPadding(0, ui.dp(4), ui.dp(12), ui.dp(4))
            setOnClickListener { onClick() }
        }

    private fun <T : View> T.detach(): T {
        (parent as? ViewGroup)?.removeView(this)
        return this
    }

    private fun formatDate(ms: Long) = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))

    private fun dial(number: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
        } catch (_: Exception) {
            Toast.makeText(activity, "No phone dialer on this device. Dial $number from another phone.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openUri(uri: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
        } catch (_: Exception) {
            Toast.makeText(activity, "No app is available to open this.", Toast.LENGTH_LONG).show()
        }
    }

    private fun share(report: IncidentReport) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Incident report ${report.reference} (demo copy)")
            putExtra(Intent.EXTRA_TEXT, report.asText())
        }
        try {
            activity.startActivity(Intent.createChooser(intent, "Share report"))
        } catch (_: Exception) {
            Toast.makeText(activity, "No app is available to share with.", Toast.LENGTH_LONG).show()
        }
    }
}
