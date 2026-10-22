package com.scamurai.app.feature.offline

import com.scamurai.app.feature.offline.data.GeoBoundingBox
import com.scamurai.app.feature.offline.data.OfflineTranslationService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineShieldTest {

    @Test
    fun testGeoBoundingBoxContainsLocation() {
        // Mumbai bounding box
        val mumbaiBox = GeoBoundingBox(minLat = 18.5, maxLat = 20.0, minLon = 72.5, maxLon = 74.0)

        // Gateway of India coordinates: ~18.9220 N, 72.8347 E
        assertTrue(mumbaiBox.contains(18.9220, 72.8347))

        // Outside Mumbai (e.g. Delhi: 28.6139, 77.2090)
        assertFalse(mumbaiBox.contains(28.6139, 77.2090))
    }

    @Test
    fun testKashmirBoundingBoxContainsLocation() {
        val kashmirBox = GeoBoundingBox(minLat = 33.5, maxLat = 34.8, minLon = 74.2, maxLon = 75.6)

        // Srinagar Dal Lake: 34.0837, 74.7973
        assertTrue(kashmirBox.contains(34.0837, 74.7973))

        // Outside (e.g. Bengaluru: 12.9716, 77.5946)
        assertFalse(kashmirBox.contains(12.9716, 77.5946))
    }

    @Test
    fun testLanguageDisplayNameResolution() {
        assertEquals("English", OfflineTranslationService.getLanguageDisplayName("en"))
        assertEquals("Hindi (हिन्दी)", OfflineTranslationService.getLanguageDisplayName("hi"))
        assertEquals("Marathi (मराठी)", OfflineTranslationService.getLanguageDisplayName("mr"))
        assertEquals("Urdu (اردو)", OfflineTranslationService.getLanguageDisplayName("ur"))
        assertEquals("Kannada (ಕನ್ನಡ)", OfflineTranslationService.getLanguageDisplayName("kn"))
    }
}
