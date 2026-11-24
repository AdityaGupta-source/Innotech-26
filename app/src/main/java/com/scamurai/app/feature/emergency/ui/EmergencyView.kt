package com.scamurai.app.feature.emergency.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.provider.MediaStore
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.scamurai.app.feature.emergency.data.EvidencePhotos
import java.io.File
import android.view.Gravity
import android.graphics.drawable.GradientDrawable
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
        setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(40))
    }
    private val scroll = ScrollView(activity).apply {
        isFillViewport = true
        setBackgroundColor(ui.color(R.color.canvas))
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
    private var pendingCameraFile: File? = null

    init {
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        render()
    }

    /** Called when the SOS tab is shown again: refresh lists without losing a half-written report. */
    fun onTabShown() {
        if (step == Step.HOME) render()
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

    private var showAllHelplines = false
    private var showRoutes = false
    private var showTips = false

    private fun renderHome() {
        root.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ui.text("Get help", 30f, R.color.ink).apply { typeface = ui.serif; layoutParams = ui.weighted() })
            addView(ui.pill("Works offline", R.color.success, withCheck = true))
        })

        // One big red button: the only large red element in the app.
        root.addView(FrameLayout(activity).apply {
            layoutParams = ui.params(height = ui.dp(236), top = 22)
            val outer = View(activity).apply { background = ui.rounded(R.color.danger_tint, 118) }
            addView(outer, FrameLayout.LayoutParams(ui.dp(236), ui.dp(236), Gravity.CENTER))
            val middle = View(activity).apply { background = GradientDrawable().apply { setColor(0xFFF2D2C9.toInt()); cornerRadius = ui.dpf(98f) } }
            addView(middle, FrameLayout.LayoutParams(ui.dp(196), ui.dp(196), Gravity.CENTER))
            val call = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = ui.rounded(R.color.danger, 79)
                contentDescription = "Call 112, India emergency number"
                ui.pressable(this, 79)
                setOnClickListener { dial("112") }
                addView(ui.text("112", 52f, R.color.on_brand).apply { typeface = ui.serif })
                addView(ui.text("Tap to call", 13f, R.color.on_brand, Typeface.BOLD).apply { setPadding(0, ui.dp(2), 0, 0) })
            }
            addView(call, FrameLayout.LayoutParams(ui.dp(158), ui.dp(158), Gravity.CENTER))
        })
        root.addView(ui.text("Police, fire and ambulance, anywhere in India", 14f, R.color.ink_muted).apply {
            gravity = Gravity.CENTER
            layoutParams = ui.params(top = 12)
        })

        root.addView(ui.grid(2, listOf(
            actionTile(R.drawable.ic2_pin, R.color.brand, R.color.brand_tint, "Share location", "You press send", R.color.ink_muted) { shareHelpMessage() },
            actionTile(R.drawable.ic2_doc, R.color.caution, R.color.surface_sunken, "Write a report", "Demo · not sent", R.color.caution) {
                step = Step.FORM
                render()
            },
        ), topDp = 22))

        root.addView(ui.label("Helplines", top = 24))
        val tiles = listOf(
            Triple("100", "Police", R.drawable.ic2_shield to R.color.link),
            Triple("108", "Ambulance", R.drawable.ic2_cross to R.color.danger),
            Triple("1091", "Women", R.drawable.ic2_woman to R.color.plum),
            Triple("1363", "Tourist", R.drawable.ic2_globe to R.color.brand),
            Triple("1930", "Cyber fraud", R.drawable.ic2_device to R.color.caution),
            Triple("1915", "Consumer", R.drawable.ic2_cart to R.color.success),
        ).map { (number, label, art) -> helplineTile(number, label, art.first, art.second) }
        root.addView(ui.grid(3, tiles, gapDp = 10, topDp = 10))
        root.addView(ui.textButton(if (showAllHelplines) "Hide other numbers" else "All helplines (${EmergencyContacts.helplines.size})").apply {
            setOnClickListener { showAllHelplines = !showAllHelplines; render() }
        })
        if (showAllHelplines) root.addView(ui.card().apply {
            EmergencyContacts.helplines.forEachIndexed { index, line ->
                if (index > 0) addView(ui.divider())
                val row = ui.row()
                row.addView(ui.column().apply {
                    layoutParams = ui.weighted()
                    addView(ui.text(line.name, 14.5f, R.color.ink, Typeface.BOLD))
                    if (line.note.isNotBlank()) addView(ui.text(line.note, 12.5f, R.color.ink_muted).apply { setPadding(0, ui.dp(2), 0, 0) })
                })
                row.addView(ui.text(line.number, 15f, R.color.brand, Typeface.BOLD).apply {
                    setPadding(ui.dp(12), ui.dp(10), 0, ui.dp(10))
                    contentDescription = "Call ${line.name}, ${line.number}"
                    isClickable = true
                    setOnClickListener { dial(line.number) }
                })
                addView(row)
            }
        })

        root.addView(nearestHelp())

        root.addView(accordion("Complaint, police report or FIR?", showRoutes, { showRoutes = !showRoutes; render() }) {
            addView(ui.label("Consumer complaint", top = 4))
            addView(ui.body("Overcharging, a fake product or bad service. Call 1915 or use the National Consumer Helpline.", R.color.ink, top = 4))
            addView(ui.textButton("Open consumerhelpline.gov.in").apply { setOnClickListener { openUri(EmergencyContacts.CONSUMER_PORTAL) } })
            addView(ui.label("Police complaint", top = 8))
            addView(ui.body("Theft, threats, harassment, cheating. Go to the nearest station or call 112. Online or UPI fraud: call 1930.", R.color.ink, top = 4))
            addView(ui.textButton("Open cybercrime.gov.in").apply { setOnClickListener { openUri(EmergencyContacts.CYBER_PORTAL) } })
            addView(ui.label("FIR", top = 8))
            addView(ui.body("Only the police can register an FIR. Ask for a free copy and the FIR number. No app can file one for you.", R.color.ink, top = 4))
        })
        root.addView(accordion("Staying safe", showTips, { showTips = !showTips; render() }) {
            listOf(
                "Move to a busy, well-lit place before making calls.",
                "Only hand your passport to officials at a counter.",
                "For fraud, call 1930 fast: banks can sometimes freeze the money.",
                "Note vehicle numbers, shop names and times.",
                "You can ask for a female police officer.",
            ).forEach { addView(ui.body("•  $it", R.color.ink, top = 6)) }
        })

        val reports = store.all()
        if (reports.isNotEmpty()) root.addView(savedReportsCard(reports))
    }

    private fun actionTile(icon: Int, tint: Int, tile: Int, title: String, subtitle: String, subtitleColor: Int, onClick: () -> Unit): View =
        ui.column().apply {
            background = ui.rounded(R.color.surface, 20, R.color.hairline)
            setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14))
            minimumHeight = ui.dp(116)
            contentDescription = "$title. $subtitle"
            ui.pressable(this, 20)
            setOnClickListener { onClick() }
            addView(ui.iconTile(icon, tint, size = 40, tileRes = tile).apply { background = ui.rounded(tile, 13); setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10)) })
            addView(View(activity), LinearLayout.LayoutParams(1, 0, 1f))
            addView(ui.text(title, 15f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.params(top = 14) })
            addView(ui.text(subtitle, 12f, subtitleColor).apply { layoutParams = ui.params(top = 2) })
        }

    private fun helplineTile(number: String, label: String, icon: Int, tint: Int): View = ui.column().apply {
        gravity = Gravity.CENTER
        background = ui.rounded(R.color.surface, 18, R.color.hairline)
        setPadding(0, ui.dp(14), 0, ui.dp(14))
        contentDescription = "Call $label, $number"
        ui.pressable(this, 18)
        setOnClickListener { dial(number) }
        addView(ui.icon(icon, tint, 22))
        addView(ui.text(number, 18f, R.color.ink, Typeface.BOLD).apply { setPadding(0, ui.dp(4), 0, 0) })
        addView(ui.text(label, 12f, R.color.ink_muted).apply { setPadding(0, ui.dp(2), 0, 0) })
    }

    private fun nearestHelp(): View {
        val region = runCatching { OfflineShieldRepository(activity).getStoredRegion() }.getOrNull()
        val marker = region?.markers?.firstOrNull { it.type == "police" || it.type == "verified_desk" || it.type == "helpline" }
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.rounded(R.color.surface, 20, R.color.hairline)
            setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14))
            layoutParams = ui.params(top = 16)
            addView(ui.iconTile(R.drawable.ic2_shield, R.color.link, size = 44, tileRes = R.color.surface_sunken))
            addView(ui.column().apply {
                layoutParams = ui.weighted(start = 12)
                addView(ui.text(if (marker != null) "Nearest saved help" else "No saved police nearby", 12f, R.color.ink_muted))
                addView(ui.text(marker?.title ?: "Find police near me (needs internet)", 14.5f, R.color.ink, Typeface.BOLD).apply { setPadding(0, ui.dp(2), 0, 0) })
            })
            addView(ui.text("Go", 13.5f, R.color.on_brand, Typeface.BOLD).apply {
                gravity = Gravity.CENTER
                background = ui.rounded(R.color.brand, 12)
                setPadding(ui.dp(16), 0, ui.dp(16), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40))
                contentDescription = "Directions"
                isClickable = true
                setOnClickListener {
                    if (marker != null) openUri("geo:${marker.latitude},${marker.longitude}?q=${marker.latitude},${marker.longitude}(${Uri.encode(marker.title)})")
                    else openUri("geo:0,0?q=${Uri.encode("police station")}")
                }
            })
        }
    }

    private fun accordion(title: String, open: Boolean, toggle: () -> Unit, content: LinearLayout.() -> Unit): View =
        ui.column().apply {
            background = ui.rounded(R.color.surface, 18, R.color.hairline)
            layoutParams = ui.params(top = 12)
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(16), 0, ui.dp(14), 0)
                minimumHeight = ui.dp(54)
                contentDescription = "$title, ${if (open) "expanded" else "collapsed"}"
                ui.pressable(this, 18)
                setOnClickListener { toggle() }
                addView(ui.text(title, 14.5f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.weighted() })
                addView(ui.icon(R.drawable.ic2_chevron_down, R.color.ink_muted, 18).apply { rotation = if (open) 180f else 0f })
            })
            if (open) addView(ui.column().apply {
                setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(14))
                content()
            })
        }

    private fun savedReportsCard(reports: List<IncidentReport>): View = ui.card().apply {
        addView(ui.title("Your demo reports"))
        addView(ui.body("Stored only on this phone. Delete them when you no longer need them."))
        reports.forEach { report ->
            addView(ui.divider())
            addView(ui.text("${report.reference} · ${report.title}", 14f, R.color.ink, Typeface.BOLD).apply { layoutParams = ui.params(top = 10) })
            val photos = if (report.photoPaths.isNotEmpty()) " · ${report.photoPaths.size} photo(s)" else ""
            addView(ui.body("${report.type} · ${formatDate(report.createdAt)}$photos", top = 3))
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
        root.addView(backLink("Cancel") {
            EvidencePhotos.clearDraft(activity)
            clearForm()
            step = Step.HOME
            render()
        })
        root.addView(ui.display("Incident details", top = 10))
        root.addView(ui.banner("DEMO ONLY — nothing you enter here is sent anywhere. It stays on this phone.", R.color.caution))
        root.addView(ui.card().apply {
            addView(ui.label("What kind of incident?", top = 0))
            addView(ui.chipGroup(listOf("Theft", "Harassment", "Fraud / scam", "Threat", "Assault", "Lost item", "Other"), type, single = true))
            addView(ui.label("Title")); addView(titleInput.detach())
            addView(ui.label("When")); addView(whenInput.detach())
            addView(ui.label("Where")); addView(whereInput.detach())
            addView(ui.label("What happened")); addView(descriptionInput.detach())
            addView(ui.label("People involved")); addView(peopleInput.detach())
            addView(ui.label("Evidence")); addView(evidenceInput.detach())
            addView(ui.label("Photos (optional)"))
            addView(ui.body("Up to ${EvidencePhotos.MAX_PHOTOS} photos. They stay on this phone and are only shared if you share the report.", top = 4).apply { textSize = 12f })
            addView(photoStrip(removable = true))
            if (EvidencePhotos.draftPhotos(activity).size < EvidencePhotos.MAX_PHOTOS) {
                val photoRow = ui.row()
                photoRow.addView(ui.button("Take photo").apply { layoutParams = ui.weighted(); setOnClickListener { takePhoto() } })
                photoRow.addView(ui.button("Choose photo").apply { layoutParams = ui.weighted(start = 8); setOnClickListener { choosePhoto() } })
                addView(photoRow)
            }
            addView(ui.body("Only add what is needed. Do not enter passport, bank or card numbers.", top = 10).apply { textSize = 12f })
            formError?.let { addView(ui.banner(it, R.color.danger)) }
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
        root.addView(ui.display("Review your report", top = 10))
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
                addView(ui.body(value, R.color.ink, top = 4))
            }
            if (EvidencePhotos.draftPhotos(activity).isNotEmpty()) {
                addView(ui.label("Photos"))
                addView(photoStrip(removable = false))
            }
        })
        val confirm = CheckBox(activity).apply {
            text = "I understand this is a demonstration. It will NOT be sent to the police and is NOT an FIR."
            setTextColor(ui.color(R.color.ink))
            textSize = 13f
            buttonTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.brand))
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
                val reference = IncidentStore.newDemoReference()
                val saved = draft(reference).copy(photoPaths = EvidencePhotos.commitDraft(activity, reference))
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
            addView(ui.text(report.reference, 32f, R.color.ink).apply {
                typeface = ui.serif
                gravity = Gravity.CENTER
                layoutParams = ui.params(top = 10)
            })
            addView(ui.body("Simulated reference number", top = 6).apply { gravity = Gravity.CENTER })
        })
        root.addView(ui.banner(
            "No real submission happened. The police have NOT received this report and no FIR has been registered. " +
                "To report for real, call 112 or visit the nearest police station and show them this report.",
            R.color.caution,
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
        ui.text("‹  $label", 14f, R.color.link, Typeface.BOLD).apply {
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
        val uris = report.photoPaths.mapNotNull { path ->
            runCatching { FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", File(path)) }.getOrNull()
        }
        val intent = if (uris.isEmpty()) {
            Intent(Intent.ACTION_SEND).apply { type = "text/plain" }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }.apply {
            putExtra(Intent.EXTRA_SUBJECT, "Incident report ${report.reference} (demo copy)")
            putExtra(Intent.EXTRA_TEXT, report.asText())
        }
        try {
            activity.startActivity(Intent.createChooser(intent, "Share report"))
        } catch (_: Exception) {
            Toast.makeText(activity, "No app is available to share with.", Toast.LENGTH_LONG).show()
        }
    }

    // ── Photos ──────────────────────────────────────────────────────────────────

    private fun photoStrip(removable: Boolean): View {
        val strip = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = ui.params(top = 8)
        }
        EvidencePhotos.draftPhotos(activity).forEach { file ->
            val cell = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(ui.dp(60), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = ui.dp(8) }
            }
            cell.addView(ImageView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(ui.dp(60), ui.dp(60))
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(thumbnail(file))
                contentDescription = "Evidence photo"
            })
            if (removable) {
                cell.addView(ui.text("Remove", 11f, R.color.danger, Typeface.BOLD).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, ui.dp(4), 0, ui.dp(4))
                    layoutParams = ui.params()
                    setOnClickListener { file.delete(); render() }
                })
            }
            strip.addView(cell)
        }
        return strip
    }

    private fun thumbnail(file: File): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 240 || bounds.outHeight / sample > 240) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun takePhoto() {
        val file = EvidencePhotos.newDraftFile(activity)
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            pendingCameraFile = file
            activity.startActivityForResult(intent, REQUEST_EVIDENCE_CAMERA)
        } catch (_: Exception) {
            pendingCameraFile = null
            Toast.makeText(activity, "No camera app is available.", Toast.LENGTH_LONG).show()
        }
    }

    private fun choosePhoto() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            activity.startActivityForResult(intent, REQUEST_EVIDENCE_GALLERY)
        } catch (_: Exception) {
            Toast.makeText(activity, "No photo picker is available.", Toast.LENGTH_LONG).show()
        }
    }

    fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        when (requestCode) {
            REQUEST_EVIDENCE_CAMERA -> {
                val file = pendingCameraFile
                pendingCameraFile = null
                if (resultCode != Activity.RESULT_OK || file == null || !file.exists() || file.length() == 0L) {
                    file?.delete()
                    return
                }
            }
            REQUEST_EVIDENCE_GALLERY -> {
                if (resultCode != Activity.RESULT_OK) return
                val uri = data?.data ?: return
                if (!EvidencePhotos.importToDraft(activity, uri)) {
                    Toast.makeText(activity, "That photo could not be added.", Toast.LENGTH_LONG).show()
                }
            }
            else -> return
        }
        if (step == Step.FORM) render()
    }

    // ── Help message ────────────────────────────────────────────────────────────

    private fun lastKnownLocation(): Location? {
        val fine = ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        val manager = activity.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return runCatching {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { manager.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
        }.getOrNull()
    }

    private fun shareHelpMessage() {
        val location = lastKnownLocation()
        val text = buildString {
            appendLine("I need help.")
            if (location != null) {
                val ageMinutes = (System.currentTimeMillis() - location.time) / 60_000
                appendLine("My last known location: https://maps.google.com/?q=${location.latitude},${location.longitude}")
                appendLine("(accurate to about ${location.accuracy.toInt()} m, from ${if (ageMinutes < 1) "just now" else "$ageMinutes min ago"})")
            } else {
                appendLine("I could not get my location. I am near: ")
            }
            append("Please call me. If you cannot reach me, call 112 (India emergency).")
        }
        if (location == null) {
            Toast.makeText(activity, "Location not available. Add where you are before sending. Allow location in Offline Shield to include it next time.", Toast.LENGTH_LONG).show()
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            activity.startActivity(Intent.createChooser(intent, "Send help message with"))
        } catch (_: Exception) {
            Toast.makeText(activity, "No messaging app is available.", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val REQUEST_EVIDENCE_CAMERA = 4201
        const val REQUEST_EVIDENCE_GALLERY = 4202
    }
}
