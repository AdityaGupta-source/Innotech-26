package com.scamurai.app.feature.productcheck.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedTurn(val isUser: Boolean, val text: String)

/**
 * A product-check conversation saved for offline viewing. It is a snapshot: when shown later it
 * must be presented as "checked on <date>", never as a fresh verification.
 */
data class SavedProductReport(
    val id: String,
    val productName: String,
    val sellerClaims: String,
    val savedAt: Long,
    val overallStatus: String,
    val governingBody: String,
    val requiredMark: String,
    val verificationUrl: String,
    val redFlags: List<String>,
    val transcript: List<SavedTurn>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("product", productName)
        put("claims", sellerClaims)
        put("saved_at", savedAt)
        put("status", overallStatus)
        put("body", governingBody)
        put("mark", requiredMark)
        put("url", verificationUrl)
        put("red_flags", JSONArray(redFlags))
        put("transcript", JSONArray(transcript.map { JSONObject().put("user", it.isUser).put("text", it.text) }))
    }

    companion object {
        fun fromJson(json: JSONObject): SavedProductReport {
            val flags = json.optJSONArray("red_flags") ?: JSONArray()
            val turns = json.optJSONArray("transcript") ?: JSONArray()
            return SavedProductReport(
                id = json.optString("id"),
                productName = json.optString("product"),
                sellerClaims = json.optString("claims"),
                savedAt = json.optLong("saved_at"),
                overallStatus = json.optString("status"),
                governingBody = json.optString("body"),
                requiredMark = json.optString("mark"),
                verificationUrl = json.optString("url"),
                redFlags = (0 until flags.length()).map { flags.optString(it) }.filter { it.isNotBlank() },
                transcript = (0 until turns.length()).mapNotNull { turns.optJSONObject(it) }
                    .map { SavedTurn(it.optBoolean("user"), it.optString("text")) },
            )
        }
    }
}

/** Keeps the most recent reports on this device only (text, no photos). */
class SavedReportStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scamurai_product_reports", Context.MODE_PRIVATE)

    fun all(): List<SavedProductReport> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(SavedProductReport::fromJson) }
        }.getOrDefault(emptyList()).sortedByDescending { it.savedAt }
    }

    /** Saving the same conversation again replaces the earlier copy. */
    fun save(report: SavedProductReport) {
        val reports = (listOf(report) + all().filterNot { it.id == report.id }).take(MAX_REPORTS)
        write(reports)
    }

    fun delete(id: String) = write(all().filterNot { it.id == id })

    private fun write(reports: List<SavedProductReport>) {
        prefs.edit().putString(KEY, JSONArray(reports.map { it.toJson() }).toString()).apply()
    }

    private companion object {
        const val KEY = "reports"
        const val MAX_REPORTS = 20
    }
}
