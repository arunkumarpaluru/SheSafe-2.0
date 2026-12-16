package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineRouteProjectionPolicyTest {
    @Test fun projectsAllValidPointsInsidePaddedCanvas() {
        val result = OfflineRouteProjectionPolicy.project(listOf(
            OfflineRoutePoint(16.5, 80.6),
            OfflineRoutePoint(16.51, 80.61),
            OfflineRoutePoint(16.52, 80.62)
        ))
        assertEquals(3, result.size)
        assertTrue(result.all { it.x in 0.08f..0.92f && it.y in 0.08f..0.92f })
        assertTrue(result.first().x < result.last().x)
        assertTrue(result.first().y > result.last().y)
    }

    @Test fun centersDegenerateSinglePointAndSameAxis() {
        val single = OfflineRouteProjectionPolicy.project(listOf(OfflineRoutePoint(0.0, 0.0))).single()
        assertEquals(0.5f, single.x, 0.0001f)
        assertEquals(0.5f, single.y, 0.0001f)
        val sameLatitude = OfflineRouteProjectionPolicy.project(listOf(
            OfflineRoutePoint(10.0, 20.0), OfflineRoutePoint(10.0, 21.0)
        ))
        assertTrue(sameLatitude.all { it.y == 0.5f })
    }

    @Test fun rejectsInvalidCoordinateSets() {
        assertTrue(OfflineRouteProjectionPolicy.project(emptyList()).isEmpty())
        assertTrue(OfflineRouteProjectionPolicy.project(listOf(OfflineRoutePoint(91.0, 0.0))).isEmpty())
        assertTrue(OfflineRouteProjectionPolicy.project(listOf(OfflineRoutePoint(0.0, Double.NaN))).isEmpty())
    }
}
