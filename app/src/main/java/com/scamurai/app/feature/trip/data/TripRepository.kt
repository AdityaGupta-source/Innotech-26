package com.scamurai.app.feature.trip.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.scamurai.app.core.network.BackendException
import com.scamurai.app.core.network.BackendHttp
import org.json.JSONArray
import org.json.JSONObject

/** Calls the trip-planner endpoint. */
class TripPlannerService {
    private val main = Handler(Looper.getMainLooper())

    fun plan(request: TripRequest, callback: (Result<TripPlan>) -> Unit) {
        Thread {
            val result = runCatching {
                val raw = BackendHttp.postJson("/trips/plan", request.toJson().toString())
                TripPlan.parse(JSONObject(raw))
            }.recoverCatching { error ->
                if (error is BackendException) throw error
                throw BackendException("The trip plan could not be read. Please try again.", error)
            }
            main.post { callback(result) }
        }.apply { name = "scamurai-trip-plan"; start() }
    }
}

/**
 * The finalized trip lives only on this device so Offline Shield can show it without a
 * connection. One trip at a time keeps the data small and easy to delete.
 */
class TripStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scamurai_trip", Context.MODE_PRIVATE)

    fun load(): SavedTrip? {
        val raw = prefs.getString(KEY_TRIP, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            SavedTrip(
                plan = TripPlan.parse(json.getJSONObject("plan")),
                selectedIds = json.optJSONArray("selected").strings().toSet(),
                documents = json.optJSONArray("documents").objects().map {
                    TripDocument(it.optString("name"), it.optString("uri"))
                },
                savedAt = json.optLong("saved_at"),
            )
        }.getOrNull()
    }

    fun save(trip: SavedTrip) {
        val json = JSONObject().apply {
            put("plan", trip.plan.raw)
            put("selected", JSONArray(trip.selectedIds.toList()))
            put("documents", JSONArray(trip.documents.map { JSONObject().put("name", it.name).put("uri", it.uri) }))
            put("saved_at", trip.savedAt)
        }
        prefs.edit().putString(KEY_TRIP, json.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_TRIP).remove(KEY_PACK_STATUS).apply()
    }

    /** Last status line from preparing the offline pack (map + language) for the saved trip. */
    var packStatus: String?
        get() = prefs.getString(KEY_PACK_STATUS, null)
        set(value) = prefs.edit().putString(KEY_PACK_STATUS, value).apply()

    private companion object {
        const val KEY_TRIP = "finalized_trip"
        const val KEY_PACK_STATUS = "offline_pack_status"
    }
}
