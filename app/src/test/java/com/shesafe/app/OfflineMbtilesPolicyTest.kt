package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMbtilesPolicyTest {
    @Test fun computesWebMercatorTileCoordinatesAndTmsRows() {
        assertEquals(OfflineTileCoordinate(1, 1, 1), OfflineMbtilesPolicy.tileFor(0.0, 0.0, 1))
        assertEquals(0, OfflineMbtilesPolicy.tmsRow(1, 1))
        assertEquals(1, OfflineMbtilesPolicy.tmsRow(1, 0))
        assertEquals(0, OfflineMbtilesPolicy.tileFor(90.0, -180.0, 2)?.y)
        assertEquals(3, OfflineMbtilesPolicy.tileFor(-90.0, 180.0, 2)?.y)
    }

    @Test fun rejectsInvalidCoordinatesAndZoomLevels() {
        assertNull(OfflineMbtilesPolicy.tileFor(91.0, 0.0, 10))
        assertNull(OfflineMbtilesPolicy.tileFor(0.0, 181.0, 10))
        assertNull(OfflineMbtilesPolicy.tileFor(0.0, 0.0, 23))
        assertNull(OfflineMbtilesPolicy.tmsRow(1, 2))
    }

    @Test fun projectsTrackPointsIntoThreeByThreeTileWindow() {
        val center = OfflineMbtilesPolicy.tileFor(16.5, 80.6, 15)!!
        val result = OfflineMbtilesPolicy.trackInThreeByThreeGrid(
            listOf(OfflineRoutePoint(16.5, 80.6), OfflineRoutePoint(16.5001, 80.6001)),
            center
        )
        assertEquals(2, result.size)
        assertTrue(result.all { it.x in 0f..1f && it.y in 0f..1f })
    }
}
