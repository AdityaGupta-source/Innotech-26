package com.scamurai.app.feature.trip.data

import org.json.JSONArray
import org.json.JSONObject

data class TripRequest(
    val destination: String,
    val startDate: String?,
    val days: Int,
    val budget: Double,
    val travellers: Int,
    val accommodation: String?,
    val interests: List<String>,
    val food: List<String>,
    val transport: List<String>,
    val notes: String?,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("destination", destination)
        startDate?.let { put("start_date", it) }
        put("days", days)
        put("budget", budget)
        put("currency", "INR")
        put("travellers", travellers)
        accommodation?.let { put("accommodation", it) }
        put("interests", JSONArray(interests))
        put("food_preferences", JSONArray(food))
        put("transport_preferences", JSONArray(transport))
        if (!notes.isNullOrBlank()) put("notes", notes)
    }
}

data class BudgetLine(val category: String, val label: String, val amount: Double, val percent: Int)

data class Recommendation(
    val id: String,
    val category: String,
    val name: String,
    val description: String,
    val estimatedPrice: Double?,
    val priceUnit: String,
    val priceStatus: String,
    val source: String,
    val bookingUrl: String,
)

data class ItineraryItem(val timeSlot: String, val title: String, val details: String, val estimatedCost: Double?)
data class ItineraryDay(val day: Int, val date: String?, val title: String, val items: List<ItineraryItem>)

data class TripPlan(
    val raw: JSONObject,
    val destination: String,
    val startDate: String?,
    val days: Int,
    val travellers: Int,
    val currency: String,
    val totalBudget: Double,
    val budget: List<BudgetLine>,
    val estimatedTotal: Double?,
    val overBudget: Boolean,
    val budgetWarning: String?,
    val alternatives: List<String>,
    val summary: String,
    val recommendations: List<Recommendation>,
    val itinerary: List<ItineraryDay>,
    val dataSource: String,
    val generatedByAi: Boolean,
    val caveats: List<String>,
) {
    companion object {
        fun parse(json: JSONObject): TripPlan = TripPlan(
            raw = json,
            destination = json.optString("destination"),
            startDate = json.optNullableString("start_date"),
            days = json.optInt("days", 1),
            travellers = json.optInt("travellers", 1),
            currency = json.optString("currency", "INR"),
            totalBudget = json.optDouble("total_budget", 0.0),
            budget = json.optJSONArray("budget_allocation").objects().map {
                BudgetLine(it.optString("category"), it.optString("label"), it.optDouble("amount", 0.0), it.optInt("percent"))
            },
            estimatedTotal = json.optNullableDouble("estimated_total"),
            overBudget = json.optBoolean("over_budget"),
            budgetWarning = json.optNullableString("budget_warning"),
            alternatives = json.optJSONArray("alternatives").strings(),
            summary = json.optString("summary"),
            recommendations = json.optJSONArray("recommendations").objects().map {
                Recommendation(
                    id = it.optString("id"),
                    category = it.optString("category"),
                    name = it.optString("name"),
                    description = it.optString("description"),
                    estimatedPrice = it.optNullableDouble("estimated_price"),
                    priceUnit = it.optString("price_unit"),
                    priceStatus = it.optString("price_status", "estimated"),
                    source = it.optString("source"),
                    bookingUrl = it.optString("booking_url"),
                )
            },
            itinerary = json.optJSONArray("itinerary").objects().map { day ->
                ItineraryDay(
                    day = day.optInt("day"),
                    date = day.optNullableString("date"),
                    title = day.optString("title"),
                    items = day.optJSONArray("items").objects().map {
                        ItineraryItem(it.optString("time_slot"), it.optString("title"), it.optString("details"), it.optNullableDouble("estimated_cost"))
                    },
                )
            },
            dataSource = json.optString("data_source"),
            generatedByAi = json.optBoolean("generated_by_ai"),
            caveats = json.optJSONArray("caveats").strings(),
        )
    }
}

data class TripDocument(val name: String, val uri: String)

data class SavedTrip(
    val plan: TripPlan,
    val selectedIds: Set<String>,
    val documents: List<TripDocument>,
    val savedAt: Long,
) {
    val selected: List<Recommendation> get() = plan.recommendations.filter { it.id in selectedIds }

    /** Plain-text summary for sharing with a trusted contact via the system share sheet. */
    fun asShareText(): String = buildString {
        appendLine("My trip: ${plan.destination} (${plan.days} day(s), ${plan.travellers} people)")
        plan.startDate?.let { appendLine("Starting: $it") }
        if (selected.isNotEmpty()) {
            appendLine()
            appendLine("Places I plan to use:")
            selected.forEach { appendLine("• ${it.name}") }
        }
        appendLine()
        appendLine("Itinerary:")
        plan.itinerary.forEach { day ->
            appendLine("Day ${day.day}${day.date?.let { " ($it)" } ?: ""}: ${day.title}")
            day.items.forEach { appendLine("   ${it.timeSlot} ${it.title}".trimEnd()) }
        }
        appendLine()
        append("Shared from Scamurai so you know where I am. In an emergency in India, call 112.")
    }
}

internal fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }

internal fun JSONObject.optNullableString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

internal fun JSONObject.optNullableDouble(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

fun formatRupees(amount: Double): String = "₹" + String.format(java.util.Locale.US, "%,.0f", amount)
