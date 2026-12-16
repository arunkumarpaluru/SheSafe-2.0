package com.shesafe.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.util.PriorityQueue
import kotlin.math.*

data class RoadCoordinate(val latitude: Double, val longitude: Double)
data class RoadRouteResult(val points: List<RoadCoordinate>, val distanceMeters: Double)
private data class RoadNode(val latE5: Int, val lonE5: Int) {
    fun coordinate() = RoadCoordinate(latE5 / 100_000.0, lonE5 / 100_000.0)
}
private data class RoadEdge(val to: RoadNode, val distance: Double)
private data class QueueEntry(val node: RoadNode, val distance: Double)

/** Dijkstra over a user-imported, explicitly licensed GeoJSON road graph. */
class OfflineRoadGraph private constructor(private val edges: Map<RoadNode, List<RoadEdge>>) {
    val nodeCount: Int get() = edges.size

    fun route(start: RoadCoordinate, destination: RoadCoordinate, maxSnapMeters: Double = 500.0): RoadRouteResult? {
        if (!valid(start) || !valid(destination) || maxSnapMeters !in 1.0..5_000.0) return null
        val source = nearest(start, maxSnapMeters) ?: return null
        val target = nearest(destination, maxSnapMeters) ?: return null
        val distances = HashMap<RoadNode, Double>()
        val previous = HashMap<RoadNode, RoadNode>()
        val queue = PriorityQueue(compareBy<QueueEntry> { it.distance })
        distances[source] = 0.0
        queue.add(QueueEntry(source, 0.0))
        while (queue.isNotEmpty()) {
            val current = queue.remove()
            if (current.distance != distances[current.node]) continue
            if (current.node == target) break
            for (edge in edges[current.node].orEmpty()) {
                val nextDistance = current.distance + edge.distance
                if (nextDistance < (distances[edge.to] ?: Double.POSITIVE_INFINITY)) {
                    distances[edge.to] = nextDistance
                    previous[edge.to] = current.node
                    queue.add(QueueEntry(edge.to, nextDistance))
                }
            }
        }
        val total = distances[target] ?: return null
        val path = mutableListOf(target)
        var cursor = target
        while (cursor != source) {
            cursor = previous[cursor] ?: return null
            path += cursor
            if (path.size > edges.size) return null
        }
        path.reverse()
        return RoadRouteResult(path.map { it.coordinate() }, total)
    }

    private fun nearest(point: RoadCoordinate, maxDistance: Double): RoadNode? =
        edges.keys.asSequence().map { it to haversine(point, it.coordinate()) }
            .filter { it.second <= maxDistance }.minByOrNull { it.second }?.first

    companion object {
        private const val MAX_GEOJSON_BYTES = 15 * 1024 * 1024
        private const val MAX_NODES = 150_000

        fun parseGeoJson(bytes: ByteArray): OfflineRoadGraph {
            require(bytes.isNotEmpty() && bytes.size <= MAX_GEOJSON_BYTES) { "GeoJSON must be between 1 byte and 15 MB." }
            val root = JsonParser.parseString(String(bytes, Charsets.UTF_8)).asJsonObject
            require(root.stringValue("type") == "FeatureCollection") { "Import a GeoJSON FeatureCollection of road LineStrings." }
            val features = root.arrayValue("features") ?: error("GeoJSON features are missing.")
            require(features.length() in 1..50_000) { "GeoJSON must contain 1 to 50,000 features." }
            val adjacency = HashMap<RoadNode, MutableMap<RoadNode, Double>>()
            fun addLine(coordinates: JsonArray) {
                require(coordinates.length() >= 2) { "Each road line must have at least two coordinates." }
                var previous: RoadNode? = null
                for (i in 0 until coordinates.length()) {
                    val pair = coordinates[i].takeIf { it.isJsonArray }?.asJsonArray ?: error("Invalid GeoJSON coordinate.")
                    require(pair.size() >= 2) { "GeoJSON coordinate needs longitude and latitude." }
                    val lon = pair[0].asDouble
                    val lat = pair[1].asDouble
                    require(valid(RoadCoordinate(lat, lon))) { "GeoJSON contains an invalid coordinate." }
                    val node = RoadNode((lat * 100_000).roundToInt(), (lon * 100_000).roundToInt())
                    adjacency.getOrPut(node) { HashMap() }
                    require(adjacency.size <= MAX_NODES) { "Road network exceeds the 150,000-node safety limit." }
                    previous?.let { from ->
                        if (from != node) {
                            val distance = haversine(from.coordinate(), node.coordinate())
                            if (distance > 0.1 && distance <= 100_000.0) {
                                adjacency.getOrPut(from) { HashMap() }[node] = minOf(adjacency[from]?.get(node) ?: Double.POSITIVE_INFINITY, distance)
                                adjacency.getOrPut(node) { HashMap() }[from] = minOf(adjacency[node]?.get(from) ?: Double.POSITIVE_INFINITY, distance)
                            }
                        }
                    }
                    previous = node
                }
            }
            for (i in 0 until features.length()) {
                val geometry = features[i].takeIf { it.isJsonObject }?.asJsonObject?.objectValue("geometry") ?: continue
                when (geometry.stringValue("type")) {
                    "LineString" -> geometry.arrayValue("coordinates")?.let(::addLine)
                    "MultiLineString" -> {
                        val lines = geometry.arrayValue("coordinates") ?: error("MultiLineString coordinates are missing.")
                        for (j in 0 until lines.size()) addLine(lines[j].asJsonArray)
                    }
                }
            }
            require(adjacency.size >= 2) { "No usable road LineStrings were found." }
            return OfflineRoadGraph(adjacency.mapValues { entry -> entry.value.map { RoadEdge(it.key, it.value) } })
        }

        private fun valid(point: RoadCoordinate): Boolean =
            point.latitude.isFinite() && point.longitude.isFinite() &&
                point.latitude in -90.0..90.0 && point.longitude in -180.0..180.0

        private fun haversine(a: RoadCoordinate, b: RoadCoordinate): Double {
            val dLat = Math.toRadians(b.latitude - a.latitude)
            val dLon = Math.toRadians(b.longitude - a.longitude)
            val lat1 = Math.toRadians(a.latitude)
            val lat2 = Math.toRadians(b.latitude)
            val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
            return 6_371_000.0 * 2 * atan2(sqrt(h), sqrt(1 - h))
        }
    }
}

private fun JsonObject.stringValue(name: String): String = get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
private fun JsonObject.arrayValue(name: String): JsonArray? = get(name)?.takeIf { it.isJsonArray }?.asJsonArray
private fun JsonObject.objectValue(name: String): JsonObject? = get(name)?.takeIf { it.isJsonObject }?.asJsonObject

@Composable
fun OfflineRoadRoutingCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var graph by remember { mutableStateOf<OfflineRoadGraph?>(null) }
    var startLat by remember { mutableStateOf("") }
    var startLon by remember { mutableStateOf("") }
    var endLat by remember { mutableStateOf("") }
    var endLon by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Import a properly licensed GeoJSON road network to calculate a route without internet.") }
    var busy by remember { mutableStateOf(false) }
    var route by remember { mutableStateOf<RoadRouteResult?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(32 * 1024)
                            var total = 0
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= 15 * 1024 * 1024) { "GeoJSON exceeds the 15 MB limit." }
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        } ?: error("Could not read GeoJSON file.")
                        try { OfflineRoadGraph.parseGeoJson(bytes) } finally { bytes.fill(0) }
                    }
                }
                parsed.onSuccess {
                    graph = it
                    route = null
                    status = "Road graph loaded: ${it.nodeCount} nodes. Enter start and destination coordinates."
                }.onFailure { status = it.message ?: "Could not load road graph." }
                busy = false
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Offline road routing (imported data)", style = MaterialTheme.typography.titleLarge)
            Text("Imports a GeoJSON FeatureCollection containing LineString or MultiLineString roads and runs a local shortest-path search. No road data is bundled. Import only data whose licence permits offline use and retain its attribution.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { picker.launch(arrayOf("application/geo+json", "application/json", "application/octet-stream", "*/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Loading road network…" else "Import GeoJSON road network")
            }
            if (graph != null) {
                Text("Loaded ${graph!!.nodeCount} road nodes. Start/end must be within 500 metres of the imported network.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(startLat, { startLat = it.take(16) }, label = { Text("Start latitude") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(startLon, { startLon = it.take(16) }, label = { Text("Start longitude") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(endLat, { endLat = it.take(16) }, label = { Text("Destination latitude") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(endLon, { endLon = it.take(16) }, label = { Text("Destination longitude") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Button(onClick = {
                    val a = RoadCoordinate(startLat.toDoubleOrNull() ?: Double.NaN, startLon.toDoubleOrNull() ?: Double.NaN)
                    val b = RoadCoordinate(endLat.toDoubleOrNull() ?: Double.NaN, endLon.toDoubleOrNull() ?: Double.NaN)
                    val activeGraph = graph ?: return@Button
                    scope.launch {
                        val result = withContext(Dispatchers.Default) { activeGraph.route(a, b) }
                        route = result
                        status = if (result == null) "No connected route found. Check coordinates and imported road coverage."
                        else "Route found: ${"%.2f".format(result.distanceMeters / 1000.0)} km across ${result.points.size} road nodes. This is a graph path, not turn-by-turn navigation."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Calculate offline route") }
                route?.let { result ->
                    Text("Distance: ${"%.2f".format(result.distanceMeters / 1000.0)} km", style = MaterialTheme.typography.titleMedium)
                    Text("Route path (${result.points.size} nodes; first 8 shown):", style = MaterialTheme.typography.bodySmall)
                    result.points.take(8).forEachIndexed { index, point ->
                        Text("${index + 1}. ${"%.5f".format(point.latitude)}, ${"%.5f".format(point.longitude)}", style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Distance covers the road graph only, not the up-to-500m endpoint snap gaps. Follow local road signs; this graph path does not provide spoken or manoeuvre-level directions.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
