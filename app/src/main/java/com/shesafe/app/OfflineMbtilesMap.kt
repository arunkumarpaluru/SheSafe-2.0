package com.shesafe.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.StandardCopyOption
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.tan

data class OfflineMbtilesMetadata(
    val name: String,
    val format: String,
    val attribution: String,
    val minZoom: Int,
    val maxZoom: Int,
    val scheme: String
)

data class OfflineTileCoordinate(val zoom: Int, val x: Int, val y: Int)
data class OfflineMapTrackPoint(val x: Float, val y: Float)
data class OfflineMapTileImage(val column: Int, val row: Int, val bitmap: Bitmap)
data class OfflineMapSnapshot(
    val metadata: OfflineMbtilesMetadata,
    val tiles: List<OfflineMapTileImage>,
    val track: List<OfflineMapTrackPoint>
)

object OfflineMbtilesPolicy {
    fun tileFor(latitude: Double, longitude: Double, zoom: Int): OfflineTileCoordinate? {
        if (!latitude.isFinite() || !longitude.isFinite() ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0 || zoom !in 0..22
        ) return null
        val z = 1 shl zoom
        val lat = latitude.coerceIn(-85.05112878, 85.05112878)
        val x = ((longitude + 180.0) / 360.0 * z).toInt().coerceIn(0, z - 1)
        val radians = Math.toRadians(lat)
        val y = ((1.0 - ln(tan(radians) + 1.0 / kotlin.math.cos(radians)) / PI) / 2.0 * z)
            .toInt().coerceIn(0, z - 1)
        return OfflineTileCoordinate(zoom, x, y)
    }

    fun tmsRow(zoom: Int, xyzY: Int): Int? {
        if (zoom !in 0..22) return null
        val world = 1 shl zoom
        if (xyzY !in 0 until world) return null
        return world - 1 - xyzY
    }

    fun trackInThreeByThreeGrid(
        points: List<OfflineRoutePoint>,
        center: OfflineTileCoordinate
    ): List<OfflineMapTrackPoint> {
        val world = 1 shl center.zoom
        fun project(point: OfflineRoutePoint): OfflineMapTrackPoint? {
            if (!point.latitude.isFinite() || !point.longitude.isFinite() ||
                point.latitude !in -90.0..90.0 || point.longitude !in -180.0..180.0
            ) return null
            val lat = Math.toRadians(point.latitude.coerceIn(-85.05112878, 85.05112878))
            val x = (point.longitude + 180.0) / 360.0 * world
            val y = (1.0 - ln(tan(lat) + 1.0 / kotlin.math.cos(lat)) / PI) / 2.0 * world
            val localX = (x - (center.x - 1)) / 3.0
            val localY = (y - (center.y - 1)) / 3.0
            if (localX !in 0.0..1.0 || localY !in 0.0..1.0) return null
            return OfflineMapTrackPoint(localX.toFloat(), localY.toFloat())
        }
        val projected = points.map(::project)
        return if (projected.any { it == null }) emptyList() else projected.filterNotNull()
    }
}

object OfflineMbtilesStore {
    private const val MAX_PACKAGE_BYTES = 200L * 1024L * 1024L
    private const val MAX_TILE_BYTES = 1_000_000
    private const val FILE_NAME = "offline-map.mbtiles"

    private fun mapFile(context: Context) = File(context.filesDir, FILE_NAME)

    fun readMetadata(context: Context): OfflineMbtilesMetadata? {
        val file = mapFile(context)
        if (!file.isFile || file.length() <= 0L || file.length() > MAX_PACKAGE_BYTES) return null
        return runCatching {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                readMetadata(db)
            }
        }.getOrNull()
    }

    fun importPackage(context: Context, uri: Uri): Result<OfflineMbtilesMetadata> = runCatching {
        val temp = File(context.filesDir, "$FILE_NAME.importing")
        if (temp.exists()) temp.delete()
        context.contentResolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_PACKAGE_BYTES) { "Map package exceeds the 200 MB import limit." }
                    output.write(buffer, 0, count)
                }
            }
        } ?: error("Could not open the selected map package.")
        require(temp.length() > 0L) { "The selected map package is empty." }
        val metadata = SQLiteDatabase.openDatabase(temp.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val parsed = readMetadata(db)
            val count = db.rawQuery("SELECT COUNT(*) FROM tiles", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else 0L
            }
            require(count > 0L) { "The MBTiles package contains no map tiles." }
            parsed
        }
        val target = mapFile(context)
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        metadata
    }.onFailure {
        File(context.filesDir, "$FILE_NAME.importing").delete()
    }

    fun delete(context: Context): Boolean {
        val file = mapFile(context)
        val temp = File(context.filesDir, "$FILE_NAME.importing")
        val mapDeleted = !file.exists() || file.delete()
        val tempDeleted = !temp.exists() || temp.delete()
        return mapDeleted && tempDeleted
    }

    fun loadSnapshot(context: Context, points: List<OfflineRoutePoint>): OfflineMapSnapshot? {
        val file = mapFile(context)
        if (!file.isFile || points.isEmpty()) return null
        return runCatching {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val metadata = readMetadata(db)
                val centerPoint = points.last()
                val zoom = 15.coerceIn(metadata.minZoom, metadata.maxZoom)
                val center = OfflineMbtilesPolicy.tileFor(centerPoint.latitude, centerPoint.longitude, zoom)
                    ?: return@use null
                val world = 1 shl zoom
                val tiles = mutableListOf<OfflineMapTileImage>()
                for (rowOffset in -1..1) {
                    for (columnOffset in -1..1) {
                        val y = center.y + rowOffset
                        if (y !in 0 until world) continue
                        val x = ((center.x + columnOffset) % world + world) % world
                        val storedRow = if (metadata.scheme == "tms") OfflineMbtilesPolicy.tmsRow(zoom, y) ?: continue else y
                        val bytes = db.rawQuery(
                            "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=? LIMIT 1",
                            arrayOf(zoom.toString(), x.toString(), storedRow.toString())
                        ).use { cursor ->
                            if (cursor.moveToFirst()) cursor.getBlob(0) else null
                        } ?: continue
                        if (bytes.isEmpty() || bytes.size > MAX_TILE_BYTES) continue
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        if (bounds.outWidth !in 1..512 || bounds.outHeight !in 1..512) continue
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                        tiles += OfflineMapTileImage(columnOffset + 1, rowOffset + 1, bitmap)
                    }
                }
                OfflineMapSnapshot(
                    metadata,
                    tiles,
                    OfflineMbtilesPolicy.trackInThreeByThreeGrid(points, center)
                )
            }
        }.getOrNull()
    }

    private fun readMetadata(db: SQLiteDatabase): OfflineMbtilesMetadata {
        val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        require("metadata" in tables && "tiles" in tables) { "The file is not a valid MBTiles database." }
        val values = mutableMapOf<String, String>()
        db.rawQuery("SELECT name, value FROM metadata", null).use { cursor ->
            while (cursor.moveToNext()) values[cursor.getString(0)] = cursor.getString(1).orEmpty()
        }
        val format = values["format"].orEmpty().lowercase()
        require(format in setOf("png", "jpg", "jpeg", "webp")) {
            "Only raster PNG, JPEG or WebP MBTiles are supported; vector PBF packages are not supported."
        }
        val attribution = values["attribution"].orEmpty().trim()
        require(attribution.isNotBlank() && attribution.length <= 4000) { "The map package must include a valid attribution (maximum 4,000 characters) in MBTiles metadata." }
        val scheme = values["scheme"].orEmpty().lowercase().ifBlank { "tms" }
        require(scheme in setOf("tms", "xyz")) { "Unsupported MBTiles row scheme." }
        val minZoom = values["minzoom"]?.toIntOrNull() ?: 0
        val maxZoom = values["maxzoom"]?.toIntOrNull() ?: 22
        require(minZoom in 0..22 && maxZoom in minZoom..22) { "Invalid map zoom metadata." }
        return OfflineMbtilesMetadata(values["name"].orEmpty().ifBlank { "Offline map" }, format, attribution, minZoom, maxZoom, scheme)
    }
}

@Composable
fun OfflineMbtilesMapCard(points: List<OfflineRoutePoint>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var metadata by remember { mutableStateOf<OfflineMbtilesMetadata?>(null) }
    var snapshot by remember { mutableStateOf<OfflineMapSnapshot?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { OfflineMbtilesStore.importPackage(context, uri) }
                importing = false
                result.onSuccess {
                    metadata = it
                    status = "Offline map imported. Required attribution is shown below."
                }.onFailure {
                    metadata = OfflineMbtilesStore.readMetadata(context)
                    status = "Map import failed: " + (it.message ?: "invalid MBTiles package")
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        metadata = withContext(Dispatchers.IO) { OfflineMbtilesStore.readMetadata(context) }
    }
    LaunchedEffect(points, metadata) {
        val next = if (metadata == null || points.isEmpty()) null
        else withContext(Dispatchers.IO) { OfflineMbtilesStore.loadSnapshot(context, points) }
        val previous = snapshot
        snapshot = next
        previous?.tiles?.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
    }
    DisposableEffect(Unit) {
        onDispose { snapshot?.tiles?.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() } }
    }
    val routeColor = MaterialTheme.colorScheme.primary
    val latestColor = MaterialTheme.colorScheme.error
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Offline street map package", style = MaterialTheme.typography.titleMedium)
            Text(
                "Import a raster MBTiles package that you obtained under a licence allowing offline storage. SheSafe does not download tiles from public servers.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = { picker.launch(arrayOf("application/octet-stream", "application/x-sqlite3", "application/vnd.sqlite3", "*/*")) },
                enabled = !importing,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (importing) "Importing map…" else "Import licensed MBTiles package") }
            metadata?.let {
                Text(it.name + " • " + it.format.uppercase() + " • zoom " + it.minZoom + "–" + it.maxZoom, style = MaterialTheme.typography.labelMedium)
                Text("Map attribution: " + it.attribution, style = MaterialTheme.typography.bodySmall)
                if (snapshot != null) {
                    Canvas(
                        Modifier.fillMaxWidth().height(260.dp).semantics {
                            contentDescription = "Offline raster map with ${snapshot?.tiles?.size ?: 0} loaded tiles and saved route overlay."
                        }
                    ) {
                        val tileWidth = (size.width / 3f).toInt().coerceAtLeast(1)
                        val tileHeight = (size.height / 3f).toInt().coerceAtLeast(1)
                        snapshot?.tiles?.forEach { tile ->
                            drawImage(
                                tile.bitmap.asImageBitmap(),
                                dstOffset = IntOffset(tile.column * tileWidth, tile.row * tileHeight),
                                dstSize = IntSize(tileWidth, tileHeight)
                            )
                        }
                        val route = snapshot?.track.orEmpty().map { Offset(it.x * size.width, it.y * size.height) }
                        route.zipWithNext().forEach { (a, b) ->
                            drawLine(routeColor, a, b, strokeWidth = 4f)
                        }
                        route.forEachIndexed { index, point ->
                            drawCircle(
                                if (index == route.lastIndex) latestColor else routeColor,
                                radius = if (index == route.lastIndex) 8f else 4f,
                                center = point
                            )
                        }
                    }
                    if (snapshot?.tiles.isNullOrEmpty()) Text("No tiles for this location and zoom are included in the imported package.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Record a location point to center the offline map.", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = {
                    if (OfflineMbtilesStore.delete(context)) {
                        snapshot?.tiles?.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
                        metadata = null
                        snapshot = null
                        status = "Offline map package deleted from this device."
                    } else status = "Could not delete the offline map package."
                }, modifier = Modifier.fillMaxWidth()) { Text("Delete offline map package") }
            } ?: Text("No offline map package is installed. Import an MBTiles raster package to view saved locations without internet.", style = MaterialTheme.typography.bodySmall)
            status?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
