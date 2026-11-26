package com.scamurai.app.feature.offline.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Changes downloaded from the server, applied on top of the safety data bundled in the app
 * (which counts as version 0). Only the changed items are stored, never a full copy.
 *
 * Item ids match the server change log:
 *  - markers:    "marker:" + slug(title)   e.g. "marker:golden-temple-police-booth"
 *  - advisories: "advisory:" + index in the bundled list (or any new id)
 *  - contacts:   "contact:" + index in the bundled list (or any new id)
 */
class PackOverlayStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scamurai_pack_overlay", Context.MODE_PRIVATE)

    fun version(regionId: String): Int = prefs.getInt(versionKey(regionId), 0)

    private fun items(regionId: String): Map<String, JSONObject> {
        val raw = prefs.getString(itemsKey(regionId), null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            json.keys().asSequence().associateWith { json.getJSONObject(it) }
        }.getOrDefault(emptyMap())
    }

    /**
     * Applies a batch of changes in one write: either the whole batch is stored together with
     * its new version, or (if anything fails) the previous data stays untouched.
     */
    fun applyChanges(regionId: String, newVersion: Int, changes: JSONArray, reset: Boolean): Int {
        val merged = (if (reset) emptyMap() else items(regionId)).toMutableMap()
        for (i in 0 until changes.length()) {
            val item = changes.getJSONObject(i)
            val id = item.getString("id")
            require(item.getString("kind") in KINDS) { "Unknown item kind for $id" }
            if (!item.optBoolean("deleted")) {
                val data = item.getJSONObject("data")
                if (item.getString("kind") == "marker") {
                    data.getString("title"); data.getDouble("latitude"); data.getDouble("longitude")
                } else {
                    data.getString("text")
                }
            }
            merged[id] = item
        }
        val out = JSONObject().apply { merged.forEach { (id, item) -> put(id, item) } }
        val saved = prefs.edit()
            .putString(itemsKey(regionId), out.toString())
            .putInt(versionKey(regionId), newVersion)
            .commit()
        check(saved) { "Could not save offline pack update" }
        return changes.length()
    }

    /** Bundled region with downloaded changes applied. */
    fun apply(region: DestinationRegion): DestinationRegion {
        val overlay = items(region.id)
        if (overlay.isEmpty()) return region

        val markers = mutableListOf<SafetyMarker>()
        val usedIds = mutableSetOf<String>()
        region.markers.forEach { marker ->
            val id = "marker:" + slug(marker.title)
            usedIds += id
            val change = overlay[id]
            when {
                change == null -> markers += marker
                change.optBoolean("deleted") -> Unit
                else -> markers += marker(change.getJSONObject("data"))
            }
        }
        overlay.filter { (id, item) -> id !in usedIds && item.optString("kind") == "marker" && !item.optBoolean("deleted") }
            .values.sortedBy { it.optInt("version") }
            .forEach { markers += marker(it.getJSONObject("data")) }

        val version = version(region.id)
        return region.copy(
            markers = markers,
            scamAdvisories = applyTexts("advisory", region.scamAdvisories, overlay),
            emergencyContacts = applyTexts("contact", region.emergencyContacts, overlay),
            versionHash = "${region.versionHash}+p$version",
        )
    }

    private fun applyTexts(kind: String, bundled: List<String>, overlay: Map<String, JSONObject>): List<String> {
        val result = mutableListOf<String>()
        bundled.forEachIndexed { index, text ->
            val change = overlay["$kind:$index"]
            when {
                change == null -> result += text
                change.optBoolean("deleted") -> Unit
                else -> result += change.getJSONObject("data").getString("text")
            }
        }
        val bundledIds = bundled.indices.map { "$kind:$it" }.toSet()
        overlay.filter { (id, item) -> id !in bundledIds && item.optString("kind") == kind && !item.optBoolean("deleted") }
            .values.sortedBy { it.optInt("version") }
            .forEach { result += it.getJSONObject("data").getString("text") }
        return result
    }

    private fun marker(data: JSONObject) = SafetyMarker(
        title = data.getString("title"),
        description = data.optString("description"),
        latitude = data.getDouble("latitude"),
        longitude = data.getDouble("longitude"),
        type = data.optString("type", "verified_desk"),
    )

    private fun versionKey(regionId: String) = "v_$regionId"
    private fun itemsKey(regionId: String) = "items_$regionId"

    companion object {
        private val KINDS = setOf("marker", "advisory", "contact")

        fun slug(text: String): String =
            text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-')
    }
}
