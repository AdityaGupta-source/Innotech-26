package com.scamurai.app.feature.offline.data

data class SafetyMarker(
    val title: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val type: String // "police", "helpline", "verified_desk", "hospital"
)

data class RegionalLanguage(
    val code: String,          // ML Kit language code, e.g. "mr", "hi", "en"
    val displayName: String,   // e.g. "Marathi (मराठी)"
    val nativeScript: String,
    val isPrimary: Boolean,
    val estimatedSizeMb: Int = 30
)

data class DestinationRegion(
    val id: String,
    val stateName: String,
    val regionTitle: String,
    val description: String,
    val centerLatitude: Double,
    val centerLongitude: Double,
    val boundingBox: GeoBoundingBox,
    val supportedLanguages: List<RegionalLanguage>,
    val emergencyContacts: List<String>,
    val scamAdvisories: List<String>,
    val markers: List<SafetyMarker>,
    val versionHash: String
)

data class GeoBoundingBox(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    fun contains(lat: Double, lon: Double): Boolean {
        return lat in minLat..maxLat && lon in minLon..maxLon
    }
}

data class PackManifest(
    val regionId: String,
    val versionHash: String,
    val downloadedAt: Long,
    val mapDownloaded: Boolean,
    val downloadedLanguageCodes: Set<String>,
    val lastSyncAttempt: Long,
    val lastSyncStatus: String
)
