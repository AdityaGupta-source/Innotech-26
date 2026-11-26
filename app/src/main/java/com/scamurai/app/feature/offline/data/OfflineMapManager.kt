package com.scamurai.app.feature.offline.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

class OfflineMapManager(private val context: Context) {
    private companion object {
        // Keep a small amount of parallelism so downloads finish faster without
        // hammering the public OSM tile endpoint.
        const val MAX_CONCURRENT_TILE_DOWNLOADS = 2
        const val MAX_TILE_DOWNLOAD_ATTEMPTS = 2
        const val TILE_RETRY_DELAY_MS = 150L
    }

    init {
        try {
            val prefs = context.getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE)
            Configuration.getInstance().load(context, prefs)

            val basePath = File(context.filesDir, "osmdroid").apply {
                if (!exists()) mkdirs()
            }
            val tileCache = File(basePath, "tiles").apply {
                if (!exists()) mkdirs()
            }
            Configuration.getInstance().osmdroidBasePath = basePath
            Configuration.getInstance().osmdroidTileCache = tileCache
            Configuration.getInstance().userAgentValue = "Scamurai-TravelShield/1.0 (https://scamurai.app; contact@scamurai.app)"
            Configuration.getInstance().tileFileSystemCacheMaxBytes = 150L * 1024 * 1024
        } catch (e: Exception) {
            Log.e("OfflineMapManager", "Failed to initialize OSMDroid config", e)
        }
    }

    fun createMapView(
        region: DestinationRegion,
        onMarkerClicked: ((SafetyMarker) -> Unit)? = null
    ): MapView {
        val mapView = MapView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            // This viewer is backed by the downloaded tile cache. Do not let a
            // missing tile trigger a slow network request while the user is offline.
            setUseDataConnection(false)
            minZoomLevel = 6.0
            maxZoomLevel = 19.0
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.ALWAYS)
        }

        val mapController = mapView.controller
        mapController.setZoom(15.0)
        val centerPoint = GeoPoint(region.centerLatitude, region.centerLongitude)
        mapController.setCenter(centerPoint)

        for (item in region.markers) {
            val marker = Marker(mapView).apply {
                position = GeoPoint(item.latitude, item.longitude)
                title = item.title
                snippet = item.description
                val isCurrentLocation = item.type == "current_location"
                setAnchor(
                    Marker.ANCHOR_CENTER,
                    if (isCurrentLocation) Marker.ANCHOR_CENTER else Marker.ANCHOR_BOTTOM
                )
                icon = makeMarkerIcon(item.type)
                setOnMarkerClickListener { m, map ->
                    onMarkerClicked?.invoke(item)
                    map.controller.animateTo(m.position)
                    true
                }
            }
            mapView.overlays.add(marker)
        }

        mapView.onResume()
        mapView.invalidate()
        return mapView
    }

    /**
     * Downloads real OpenStreetMap tiles centered on the specified coordinates
     * (either tourist destination or user's GPS position) and stores them directly
     * into OSMDroid's SQLite tile cache (cache.db) for reliable offline viewing.
     * Avoids CacheManager bulk-download policy exceptions.
     */
    fun downloadRegionTilesAsync(
        region: DestinationRegion,
        onProgress: (percent: Int, current: Int, total: Int) -> Unit,
        onComplete: (success: Boolean, error: String?) -> Unit
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        if (!hasValidatedInternetConnection()) {
            mainHandler.post {
                onComplete(false, "Internet is unavailable. Connect to Wi-Fi or mobile data and try again.")
            }
            return
        }

        Thread {
            try {
                val writer = SqlTileWriter()
                val tileSource = TileSourceFactory.MAPNIK
                val userAgent = Configuration.getInstance().userAgentValue

                // Generate tile coordinates around center for zoom levels 12, 13, and 14
                val tilesToFetch = mutableListOf<Triple<Int, Int, Int>>() // zoom, x, y
                for (zoom in 12..14) {
                    val cX = getTileX(region.centerLongitude, zoom)
                    val cY = getTileY(region.centerLatitude, zoom)
                    val r = if (zoom == 14) 2 else 1
                    for (dx in -r..r) {
                        for (dy in -r..r) {
                            tilesToFetch.add(Triple(zoom, cX + dx, cY + dy))
                        }
                    }
                }

                val total = tilesToFetch.size
                var completed = 0
                var downloaded = 0
                var failed = 0
                val executor = Executors.newFixedThreadPool(MAX_CONCURRENT_TILE_DOWNLOADS)

                try {
                    mainHandler.post { onProgress(5, 0, total) }
                    val completionService = ExecutorCompletionService<Boolean>(executor)

                    // Fetch the network responses in parallel, but serialize writes to
                    // SqlTileWriter because its SQLite-backed cache is shared.
                    tilesToFetch.forEach { (zoom, x, y) ->
                        completionService.submit(Callable {
                            downloadTile(writer, tileSource, userAgent, zoom, x, y)
                        })
                    }

                    repeat(total) {
                        if (completionService.take().get()) {
                            downloaded++
                        } else {
                            failed++
                        }
                        completed++
                        val completedNow = completed
                        val pct = ((completedNow.toFloat() / total.toFloat()) * 95).toInt().coerceIn(5, 95)
                        mainHandler.post { onProgress(pct, completedNow, total) }
                    }

                    val success = failed == 0 && downloaded == total
                    val resultMessage = if (success) {
                        null
                    } else {
                        "Downloaded $downloaded of $total map tiles. $failed tile(s) could not be downloaded."
                    }
                    mainHandler.post {
                        onProgress(if (success) 100 else 95, total, total)
                        onComplete(success, resultMessage)
                    }
                } finally {
                    executor.shutdownNow()
                }
            } catch (e: Exception) {
                Log.e("OfflineMapManager", "Tile pre-download failed", e)
                mainHandler.post { onComplete(false, e.message) }
            }
        }.start()
    }

    private fun downloadTile(
        writer: SqlTileWriter,
        tileSource: ITileSource,
        userAgent: String,
        zoom: Int,
        x: Int,
        y: Int
    ): Boolean {
        val tileIndex = MapTileIndex.getTileIndex(zoom, x, y)
        val alreadyCached = synchronized(writer) {
            writer.exists(tileSource, tileIndex)
        }
        if (alreadyCached) return true

        var lastFailure: String? = null
        for (attempt in 1..MAX_TILE_DOWNLOAD_ATTEMPTS) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL("https://tile.openstreetmap.org/$zoom/$x/$y.png")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", userAgent)
                    connectTimeout = 3000
                    readTimeout = 5000
                    instanceFollowRedirects = true
                }

                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    val bytes = connection.inputStream.use { it.readBytes() }
                    if (bytes.isEmpty()) {
                        throw IllegalStateException("empty tile response")
                    }

                    synchronized(writer) {
                        // The cache may have been populated while this request was
                        // in flight, so avoid replacing an existing tile.
                        if (!writer.exists(tileSource, tileIndex)) {
                            ByteArrayInputStream(bytes).use { input ->
                                writer.saveFile(tileSource, tileIndex, input, null)
                            }
                        }
                    }
                    return true
                }

                lastFailure = "HTTP ${connection.responseCode}"
            } catch (e: Exception) {
                lastFailure = e.message ?: e.javaClass.simpleName
            } finally {
                connection?.disconnect()
            }

            if (attempt < MAX_TILE_DOWNLOAD_ATTEMPTS) {
                try {
                    Thread.sleep(TILE_RETRY_DELAY_MS * attempt)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
        }

        Log.w("OfflineMapManager", "Tile $zoom/$x/$y fetch failed after retries: $lastFailure")
        return false
    }

    private fun hasValidatedInternetConnection(): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun clearCache() {
        try {
            val basePath = File(context.filesDir, "osmdroid")
            basePath.deleteRecursively()
            basePath.mkdirs()
            File(basePath, "tiles").mkdirs()
        } catch (e: Exception) {
            Log.e("OfflineMapManager", "Failed to clear map cache", e)
        }
    }

    private fun getTileX(lon: Double, zoom: Int): Int {
        return floor((lon + 180.0) / 360.0 * (1 shl zoom)).toInt()
    }

    private fun getTileY(lat: Double, zoom: Int): Int {
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        return floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / Math.PI) / 2.0 * (1 shl zoom)).toInt()
    }

    private fun makeMarkerIcon(type: String): Drawable {
        val density = context.resources.displayMetrics.density
        val w = (36 * density).toInt()
        val h = (46 * density).toInt()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (type == "current_location") {
            val centerX = w / 2f
            val centerY = h / 2f
            val outerRadius = 13f * density
            val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0E5D59")
                style = Paint.Style.FILL
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 2.5f * density
            }
            val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            val centerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0E5D59")
                style = Paint.Style.FILL
            }
            canvas.drawCircle(centerX, centerY, outerRadius, outerPaint)
            canvas.drawCircle(centerX, centerY, outerRadius, borderPaint)
            canvas.drawCircle(centerX, centerY, 6f * density, centerPaint)
            canvas.drawCircle(centerX, centerY, 2.5f * density, centerDotPaint)
            return BitmapDrawable(context.resources, bitmap)
        }

        val pinColor = when (type) {
            "police" -> Color.parseColor("#2F5B86")       // ink blue
            "verified_desk" -> Color.parseColor("#0E5D59") // brand teal
            "hospital" -> Color.parseColor("#C23B26")     // vermilion
            else -> Color.parseColor("#A8650A")           // amber
        }

        // Draw teardrop pin shape
        val path = Path()
        val radius = (w / 2f) - (2 * density)
        val centerX = w / 2f
        val centerY = radius + (2 * density)
        path.addCircle(centerX, centerY, radius, Path.Direction.CW)
        path.moveTo(centerX - (7 * density), centerY + (radius * 0.6f))
        path.lineTo(centerX, h.toFloat() - (2 * density))
        path.lineTo(centerX + (7 * density), centerY + (radius * 0.6f))
        path.close()

        val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pinColor
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
        }

        canvas.drawPath(path, pinPaint)
        canvas.drawPath(path, strokePaint)

        // Draw center icon symbol
        val symbol = when (type) {
            "police" -> "P"
            "verified_desk" -> "i"
            "hospital" -> "✚"
            else -> "★"
        }
        val symbolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f * density
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(symbol, centerX, centerY + (5 * density), symbolPaint)

        return BitmapDrawable(context.resources, bitmap)
    }
}
