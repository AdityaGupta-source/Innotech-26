package com.scamurai.app.feature.trip.data

import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.os.Handler
import android.os.Looper
import com.scamurai.app.feature.offline.data.DestinationRegion
import com.scamurai.app.feature.offline.data.GeoBoundingBox
import com.scamurai.app.feature.offline.data.OfflineMapManager
import com.scamurai.app.feature.offline.data.OfflineShieldRepository
import com.scamurai.app.feature.offline.data.OfflineTranslationService
import com.scamurai.app.feature.offline.data.SafetyMarker
import java.util.Locale

/**
 * Turns a finalized trip into an Offline Shield destination pack: picks the matching curated
 * region (or geocodes the destination), makes it the active region, then downloads the street
 * map and the region's main language for offline translation.
 */
class TripOfflinePack(context: Context) {
    private val appContext = context.applicationContext
    private val repository = OfflineShieldRepository(appContext)
    private val main = Handler(Looper.getMainLooper())

    /** Curated region for a destination name, or null if none matches. */
    fun matchRegion(destination: String): DestinationRegion? {
        val query = destination.lowercase(Locale.ROOT)
        ALIASES.entries.firstOrNull { (alias, _) -> query.contains(alias) }?.let { (_, id) ->
            return repository.allRegions.firstOrNull { it.id == id }
        }
        return repository.allRegions.firstOrNull { region ->
            val words = (region.regionTitle + " " + region.stateName).lowercase(Locale.ROOT)
                .split(" ", "&", ",").filter { it.length > 3 }
            words.any { query.contains(it) }
        }
    }

    /** Scam advisories for the destination, if it matches a curated region. */
    fun scamAdvisories(destination: String): List<String> = matchRegion(destination)?.scamAdvisories.orEmpty()

    /**
     * Prepares the pack. [onStatus] receives short, human-readable progress lines on the main
     * thread; [onDone] is called once with the final status.
     */
    fun prepare(destination: String, onStatus: (String) -> Unit, onDone: (Boolean, String) -> Unit) {
        val curated = matchRegion(destination)
        if (curated != null) {
            start(curated, onStatus, onDone)
            return
        }
        onStatus("Finding $destination on the map…")
        Thread {
            val region = runCatching { geocode(destination) }.getOrNull()
            main.post {
                if (region == null) {
                    onDone(false, "No offline map for \"$destination\" yet. Open Offline Shield and choose the place manually.")
                } else {
                    start(region, onStatus, onDone)
                }
            }
        }.apply { name = "scamurai-trip-geocode"; start() }
    }

    private fun start(region: DestinationRegion, onStatus: (String) -> Unit, onDone: (Boolean, String) -> Unit) {
        repository.saveStoredRegion(region)
        if (repository.isMapDownloaded(region.id)) {
            downloadLanguage(region, mapOk = true, onStatus, onDone)
            return
        }
        onStatus("Downloading the offline map for ${region.regionTitle}…")
        OfflineMapManager(appContext).downloadRegionTilesAsync(
            region,
            onProgress = { pct, _, _ -> main.post { onStatus("Downloading the offline map for ${region.regionTitle}: $pct%") } },
            onComplete = { success, _ ->
                repository.setMapDownloaded(region.id, success)
                main.post { downloadLanguage(region, success, onStatus, onDone) }
            },
        )
    }

    private fun downloadLanguage(region: DestinationRegion, mapOk: Boolean, onStatus: (String) -> Unit, onDone: (Boolean, String) -> Unit) {
        val language = region.supportedLanguages.firstOrNull { it.isPrimary && it.code != "en" }
        val mapText = if (mapOk) "Offline map ready" else "Map download failed (try again in Offline Shield)"
        if (language == null) {
            onDone(mapOk, "$mapText for ${region.regionTitle}.")
            return
        }
        onStatus("$mapText. Downloading ${language.displayName} for offline translation…")
        // ML Kit retries quietly on a bad network and may never call back. Stop waiting after
        // 90 s and say it continues in the background; Offline Shield picks the pack up when it lands.
        var finished = false
        fun finish(ok: Boolean, text: String) {
            if (finished) return
            finished = true
            onDone(ok, text)
        }
        main.postDelayed({
            finish(mapOk, "$mapText. ${language.displayName} is still downloading in the background; check Offline Shield later.")
        }, 90_000)
        OfflineTranslationService().downloadModel(
            language.code,
            onSuccess = { finish(mapOk, "$mapText. ${language.displayName} translation works offline.") },
            onFailure = { finish(false, "$mapText. ${language.displayName} could not be downloaded; try again in Offline Shield.") },
        )
    }

    /** Builds a custom region around a geocoded place, borrowing safety info from the nearest curated region. */
    @Suppress("DEPRECATION")
    private fun geocode(destination: String): DestinationRegion? {
        if (!Geocoder.isPresent()) return null
        val address = Geocoder(appContext, Locale.ENGLISH).getFromLocationName("$destination, India", 1)?.firstOrNull() ?: return null
        val location = Location("trip_destination").apply {
            latitude = address.latitude
            longitude = address.longitude
        }
        val nearest = repository.resolveRegionFromLocation(location)
        val lat = address.latitude
        val lon = address.longitude
        return DestinationRegion(
            id = "user_custom_location",
            stateName = address.adminArea ?: nearest.stateName,
            regionTitle = destination.trim().take(100),
            description = "Trip destination from the Trip Planner (${String.format(Locale.US, "%.4f°N, %.4f°E", lat, lon)}).",
            centerLatitude = lat,
            centerLongitude = lon,
            boundingBox = GeoBoundingBox(lat - 0.20, lat + 0.20, lon - 0.20, lon + 0.20),
            supportedLanguages = nearest.supportedLanguages,
            emergencyContacts = nearest.emergencyContacts,
            scamAdvisories = nearest.scamAdvisories,
            markers = listOf(SafetyMarker("Trip destination", "From your saved trip", lat, lon, "selected_location")),
            versionHash = "trip-${System.currentTimeMillis()}",
        )
    }

    private companion object {
        val ALIASES = linkedMapOf(
            "bangalore" to "karnataka_bengaluru",
            "bengaluru" to "karnataka_bengaluru",
            "mysore" to "karnataka_bengaluru",
            "bombay" to "maharashtra_mumbai",
            "mumbai" to "maharashtra_mumbai",
            "pune" to "maharashtra_mumbai",
            "srinagar" to "jammu_kashmir",
            "kashmir" to "jammu_kashmir",
            "gulmarg" to "jammu_kashmir",
            "delhi" to "delhi_ncr",
            "gurgaon" to "delhi_ncr",
            "noida" to "delhi_ncr",
            "jaipur" to "rajasthan_jaipur",
            "goa" to "goa_coastal",
            "panaji" to "goa_coastal",
            "agra" to "uttar_pradesh_agra",
            "varanasi" to "uttar_pradesh_varanasi",
            "banaras" to "uttar_pradesh_varanasi",
            "kochi" to "kerala_kochi",
            "cochin" to "kerala_kochi",
            "alleppey" to "kerala_kochi",
            "amritsar" to "punjab_amritsar",
        )
    }
}
