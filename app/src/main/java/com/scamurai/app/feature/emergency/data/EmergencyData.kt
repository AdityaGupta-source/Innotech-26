package com.scamurai.app.feature.emergency.data

import android.content.Context
import android.net.Uri
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class Helpline(val name: String, val number: String, val note: String)

/** National numbers bundled in the app so they work offline. 112 works across India. */
object EmergencyContacts {
    val helplines = listOf(
        Helpline("Police", "100", "Also reachable through 112"),
        Helpline("Ambulance", "108", "Available in most states"),
        Helpline("Fire", "101", ""),
        Helpline("Women helpline", "1091", "Harassment or threats to women"),
        Helpline("Child helpline", "1098", "Children in danger or lost"),
        Helpline("Tourist helpline", "1363", "Ministry of Tourism, multilingual"),
        Helpline("Cyber fraud", "1930", "Report online or UPI fraud fast"),
        Helpline("Consumer helpline", "1915", "Overcharging and consumer disputes"),
    )

    const val CYBER_PORTAL = "https://cybercrime.gov.in"
    const val CONSUMER_PORTAL = "https://consumerhelpline.gov.in"
}

data class IncidentReport(
    val reference: String,
    val createdAt: Long,
    val type: String,
    val title: String,
    val whenText: String,
    val location: String,
    val description: String,
    val peopleInvolved: String,
    val evidenceNotes: String,
    val photoPaths: List<String> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("reference", reference)
        put("created_at", createdAt)
        put("type", type)
        put("title", title)
        put("when", whenText)
        put("location", location)
        put("description", description)
        put("people", peopleInvolved)
        put("evidence", evidenceNotes)
        put("photos", JSONArray(photoPaths))
    }

    /** Plain-text copy the user can share with police or keep for themselves. */
    fun asText(): String = buildString {
        appendLine("INCIDENT REPORT — DEMO COPY ($reference)")
        appendLine("Prepared in Scamurai. This is NOT a police complaint or FIR and has not been sent to anyone.")
        appendLine()
        appendLine("Type: $type")
        appendLine("Title: $title")
        if (whenText.isNotBlank()) appendLine("When: $whenText")
        if (location.isNotBlank()) appendLine("Where: $location")
        appendLine()
        appendLine("What happened:")
        appendLine(description)
        if (peopleInvolved.isNotBlank()) {
            appendLine()
            appendLine("People involved / description: $peopleInvolved")
        }
        if (evidenceNotes.isNotBlank()) {
            appendLine()
            appendLine("Evidence I have: $evidenceNotes")
        }
        if (photoPaths.isNotEmpty()) {
            appendLine()
            appendLine("Photos attached: ${photoPaths.size}")
        }
    }

    companion object {
        fun fromJson(json: JSONObject) = IncidentReport(
            reference = json.optString("reference"),
            createdAt = json.optLong("created_at"),
            type = json.optString("type"),
            title = json.optString("title"),
            whenText = json.optString("when"),
            location = json.optString("location"),
            description = json.optString("description"),
            peopleInvolved = json.optString("people"),
            evidenceNotes = json.optString("evidence"),
            photoPaths = json.optJSONArray("photos")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                .filter { File(it).exists() },
        )
    }
}

/** Demo reports are kept only on this device and can be deleted at any time. */
class IncidentStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences("scamurai_incidents", Context.MODE_PRIVATE)

    fun all(): List<IncidentReport> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(IncidentReport::fromJson) }
        }.getOrDefault(emptyList()).sortedByDescending { it.createdAt }
    }

    fun add(report: IncidentReport) = write(all() + report)

    fun delete(reference: String) {
        EvidencePhotos.deleteFor(reference, appContext)
        write(all().filterNot { it.reference == reference })
    }

    private fun write(reports: List<IncidentReport>) {
        prefs.edit().putString(KEY, JSONArray(reports.map { it.toJson() }).toString()).apply()
    }

    companion object {
        private const val KEY = "demo_reports"

        /** Simulated reference — clearly prefixed so it can never be mistaken for a real FIR number. */
        fun newDemoReference(): String = "DEMO-" + (10000..99999).random()
    }
}

/**
 * Evidence photos are copied into app-private storage (files/incident_evidence/<reference>/).
 * They never leave the phone unless the user shares the report, and are deleted with it.
 */
object EvidencePhotos {
    const val MAX_PHOTOS = 5
    private const val DRAFT = "draft"

    private fun root(context: Context) = File(context.filesDir, "incident_evidence")
    fun draftDir(context: Context) = File(root(context), DRAFT).apply { mkdirs() }

    fun draftPhotos(context: Context): List<File> =
        draftDir(context).listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()

    /** New empty file for the camera to write into. */
    fun newDraftFile(context: Context): File = File(draftDir(context), "photo_${System.currentTimeMillis()}.jpg")

    /** Copies a picked image into the draft folder. Returns false if it could not be read. */
    fun importToDraft(context: Context, uri: Uri): Boolean = runCatching {
        val target = newDraftFile(context)
        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            ?: return false
        target.length() > 0
    }.getOrDefault(false)

    /** Moves draft photos into the report's own folder and returns their paths. */
    fun commitDraft(context: Context, reference: String): List<String> {
        val dir = File(root(context), reference).apply { mkdirs() }
        return draftPhotos(context).mapNotNull { file ->
            val dest = File(dir, file.name)
            if (file.renameTo(dest)) dest.absolutePath else null
        }
    }

    fun clearDraft(context: Context) {
        draftDir(context).deleteRecursively()
    }

    fun deleteFor(reference: String, context: Context) {
        File(root(context), reference).deleteRecursively()
    }
}
