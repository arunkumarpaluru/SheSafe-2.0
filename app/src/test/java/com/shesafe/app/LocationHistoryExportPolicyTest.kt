package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationHistoryExportPolicyTest {
    @Test fun exportsOrderedValidPointsAsGpxWithTimestamps() {
        val gpx = LocationHistoryExportPolicy.toGpx(listOf(
            RouteExportPoint(16.5, 80.6, 1_800_000_000_000),
            RouteExportPoint(16.51, 80.61, 1_800_000_030_000)
        ))
        assertNotNull(gpx)
        assertTrue(gpx!!.contains("<gpx version=\"1.1\""))
        assertTrue(gpx.contains("lat=\"16.5\" lon=\"80.6\""))
        assertTrue(gpx.contains("2027-01-15T08:00:00Z"))
    }

    @Test fun rejectsEmptyInvalidUnorderedOrOversizedRoutes() {
        assertNull(LocationHistoryExportPolicy.toGpx(emptyList()))
        assertNull(LocationHistoryExportPolicy.toGpx(listOf(RouteExportPoint(91.0, 0.0, 1L))))
        assertNull(LocationHistoryExportPolicy.toGpx(listOf(RouteExportPoint(0.0, 0.0, 0L))))
        assertNull(LocationHistoryExportPolicy.toGpx(listOf(
            RouteExportPoint(0.0, 0.0, 2L), RouteExportPoint(1.0, 1.0, 1L)
        )))
        assertFalse(LocationHistoryExportPolicy.toGpx((1..501).map {
            RouteExportPoint(0.0, 0.0, it.toLong())
        }) != null)
    }
}
