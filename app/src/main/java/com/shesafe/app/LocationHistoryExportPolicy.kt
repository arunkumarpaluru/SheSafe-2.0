package com.shesafe.app

import java.time.Instant
import java.time.format.DateTimeFormatter

data class RouteExportPoint(val latitude: Double, val longitude: Double, val capturedAtMillis: Long)

object LocationHistoryExportPolicy {
    fun toGpx(points: List<RouteExportPoint>): String? {
        if (points.isEmpty() || points.size > 500) return null
        if (points.any {
            !it.latitude.isFinite() || it.latitude !in -90.0..90.0 ||
                !it.longitude.isFinite() || it.longitude !in -180.0..180.0 ||
                it.capturedAtMillis <= 0L
        }) return null
        if (points.zipWithNext().any { (a, b) -> b.capturedAtMillis <= a.capturedAtMillis }) return null
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<gpx version=\"1.1\" creator=\"SheSafe 2.0\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
            append("  <trk><name>SheSafe saved route</name><trkseg>\n")
            points.forEach { point ->
                val time = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(point.capturedAtMillis))
                append("    <trkpt lat=\"")
                append(point.latitude)
                append("\" lon=\"")
                append(point.longitude)
                append("\"><time>")
                append(time)
                append("</time></trkpt>\n")
            }
            append("  </trkseg></trk>\n</gpx>\n")
        }
    }
}
