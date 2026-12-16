package com.shesafe.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

data class OfflineRoutePoint(val latitude: Double, val longitude: Double)
data class OfflineRoutePlotPoint(val x: Float, val y: Float)

object OfflineRouteProjectionPolicy {
    fun project(points: List<OfflineRoutePoint>): List<OfflineRoutePlotPoint> {
        if (points.isEmpty() || points.any {
            !it.latitude.isFinite() || !it.longitude.isFinite() ||
                it.latitude !in -90.0..90.0 || it.longitude !in -180.0..180.0
        }) return emptyList()
        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLon = points.minOf { it.longitude }
        val maxLon = points.maxOf { it.longitude }
        val latSpan = maxLat - minLat
        val lonSpan = maxLon - minLon
        return points.map {
            OfflineRoutePlotPoint(
                x = if (lonSpan <= 1e-9) 0.5f else (0.08 + ((it.longitude - minLon) / lonSpan) * 0.84).toFloat(),
                y = if (latSpan <= 1e-9) 0.5f else (0.92 - ((it.latitude - minLat) / latSpan) * 0.84).toFloat()
            )
        }
    }
}

@Composable
fun OfflineRouteSketch(points: List<OfflineRoutePoint>) {
    val projected = OfflineRouteProjectionPolicy.project(points)
    val primary = MaterialTheme.colorScheme.primary
    val startColor = MaterialTheme.colorScheme.tertiary
    val endColor = MaterialTheme.colorScheme.error
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Offline route sketch", style = MaterialTheme.typography.titleSmall)
        Text(
            "A local plot of saved GPS fixes. It works without internet but does not show streets, paths or turn-by-turn directions.",
            style = MaterialTheme.typography.bodySmall
        )
        Canvas(
            Modifier.fillMaxWidth().height(180.dp).semantics {
                contentDescription = "Offline route sketch showing ${points.size} saved GPS points from oldest to newest. This is not a street map."
            }
        ) {
            val inset = 8f
            for (step in 1..3) {
                val x = size.width * step / 4f
                val y = size.height * step / 4f
                drawLine(gridColor, Offset(x, inset), Offset(x, size.height - inset), strokeWidth = 1f)
                drawLine(gridColor, Offset(inset, y), Offset(size.width - inset, y), strokeWidth = 1f)
            }
            val coords = projected.map {
                Offset(inset + it.x * (size.width - 2 * inset), inset + it.y * (size.height - 2 * inset))
            }
            coords.zipWithNext().forEach { (from, to) -> drawLine(primary, from, to, strokeWidth = 5f) }
            coords.forEachIndexed { index, point ->
                val color = when (index) {
                    0 -> startColor
                    coords.lastIndex -> endColor
                    else -> primary
                }
                drawCircle(color, radius = if (index == 0 || index == coords.lastIndex) 8f else 5f, center = point)
                drawCircle(gridColor, radius = if (index == 0 || index == coords.lastIndex) 10f else 6f, center = point, style = Stroke(width = 1f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Start", color = startColor, style = MaterialTheme.typography.labelSmall)
            Text("${points.size} saved fixes", style = MaterialTheme.typography.labelSmall)
            Text("Latest", color = endColor, style = MaterialTheme.typography.labelSmall)
        }
    }
}
