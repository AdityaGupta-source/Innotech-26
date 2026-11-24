package com.scamurai.app.feature.offline.sync

import android.content.Context
import com.scamurai.app.core.network.BackendHttp
import com.scamurai.app.feature.offline.data.OfflineShieldRepository
import com.scamurai.app.feature.offline.data.PackOverlayStore
import org.json.JSONObject

/**
 * Delta sync for Offline Shield packs. One small request lists the latest version of every
 * region; only regions whose version changed are asked for their changes, and only items newer
 * than the phone's version are downloaded. Maps and language models are never re-downloaded.
 */
class PackSync(context: Context) {
    private val appContext = context.applicationContext
    private val repository = OfflineShieldRepository(appContext)
    private val overlay = PackOverlayStore(appContext)

    data class Outcome(val success: Boolean, val changedItems: Int, val message: String)

    /** Blocking: call from a worker thread. Never throws; failures keep the saved data. */
    fun run(): Outcome {
        return try {
            val targets = regionsToSync()
            val versions = JSONObject(BackendHttp.getJson("/offline/packs")).getJSONArray("packs")
            val serverVersion = (0 until versions.length()).associate {
                val p = versions.getJSONObject(it)
                p.getString("region_id") to p.getInt("version")
            }
            var changed = 0
            for (regionId in targets) {
                val remote = serverVersion[regionId] ?: continue
                val local = overlay.version(regionId)
                if (remote == local) continue
                val changes = JSONObject(BackendHttp.getJson("/offline/packs/$regionId/changes?since=$local"))
                changed += overlay.applyChanges(
                    regionId,
                    changes.getInt("version"),
                    changes.getJSONArray("items"),
                    changes.optBoolean("reset"),
                )
            }
            val message = if (changed == 0) "Up to date (no changes)" else "Updated $changed item(s) of safety information"
            repository.setLastSyncTimestamp(System.currentTimeMillis())
            repository.setLastSyncStatus(message)
            Outcome(true, changed, message)
        } catch (e: Exception) {
            val message = "Could not check for updates. Your saved offline data is unchanged."
            repository.setLastSyncStatus(message)
            Outcome(false, 0, message)
        }
    }

    /** The active region, every region with a downloaded map, and the all-India essentials. */
    private fun regionsToSync(): List<String> {
        val ids = linkedSetOf(repository.defaultAllIndiaRegion.id)
        repository.getStoredRegion()?.id?.let { ids += it }
        repository.allRegions.filter { repository.isMapDownloaded(it.id) }.forEach { ids += it.id }
        // Custom GPS / manual regions borrow data from curated regions and have no pack of their own.
        return ids.filterNot { it.startsWith("user_") }
    }
}
