package com.scamurai.app.feature.offline.data

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File

class OfflineMapManager(private val context: Context) {

    init {
        val basePath = File(context.filesDir, "osmdroid").apply {
            if (!exists()) mkdirs()
        }
        val tileCache = File(basePath, "tiles").apply {
            if (!exists()) mkdirs()
        }
        Configuration.getInstance().userAgentValue = "com.scamurai.app/1.0 (Linux; Android)"
        Configuration.getInstance().osmdroidBasePath = basePath
        Configuration.getInstance().osmdroidTileCache = tileCache
    }

    fun createMapView(region: DestinationRegion, isOfflineMode: Boolean = true): MapView {
        val mapView = MapView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            setUseDataConnection(!isOfflineMode)
        }

        val mapController = mapView.controller
        mapController.setZoom(13.5)
        val centerPoint = GeoPoint(region.centerLatitude, region.centerLongitude)
        mapController.setCenter(centerPoint)

        // Add safety markers
        for (item in region.markers) {
            val marker = Marker(mapView).apply {
                position = GeoPoint(item.latitude, item.longitude)
                title = item.title
                snippet = item.description
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)

                // Visual pin background based on type
                val pinColor = when (item.type) {
                    "police" -> Color.parseColor("#3B82F6") // Blue
                    "verified_desk" -> Color.parseColor("#10B981") // Green
                    "hospital" -> Color.parseColor("#EF4444") // Red
                    else -> Color.parseColor("#F59E0B") // Amber
                }
                icon = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setSize(36, 36)
                    setColor(pinColor)
                    setStroke(3, Color.WHITE)
                }
            }
            mapView.overlays.add(marker)
        }

        mapView.invalidate()
        return mapView
    }
}
