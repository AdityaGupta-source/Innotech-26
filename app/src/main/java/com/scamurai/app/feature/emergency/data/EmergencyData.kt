package com.scamurai.app.feature.emergency.data

import android.content.Context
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
        )
    }
}

/** Demo reports are kept only on this device and can be deleted at any time. */
class IncidentStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scamurai_incidents", Context.MODE_PRIVATE)

    fun all(): List<IncidentReport> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(IncidentReport::fromJson) }
        }.getOrDefault(emptyList()).sortedByDescending { it.createdAt }
    }

    fun add(report: IncidentReport) = write(all() + report)

    fun delete(reference: String) = write(all().filterNot { it.reference == reference })

    private fun write(reports: List<IncidentReport>) {
        prefs.edit().putString(KEY, JSONArray(reports.map { it.toJson() }).toString()).apply()
    }

    companion object {
        private const val KEY = "demo_reports"

        /** Simulated reference — clearly prefixed so it can never be mistaken for a real FIR number. */
        fun newDemoReference(): String = "DEMO-" + (10000..99999).random()
    }
}
