package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineRoadGraphTest {
    private val geoJson = """{"type":"FeatureCollection","features":[
      {"type":"Feature","geometry":{"type":"LineString","coordinates":[[0.0,0.0],[0.001,0.0],[0.002,0.0]]}},
      {"type":"Feature","geometry":{"type":"LineString","coordinates":[[0.0,0.0],[0.001,0.001],[0.002,0.0]]}}
    ]}"""

    @Test fun findsShortestConnectedRoadPath() {
        val graph = OfflineRoadGraph.parseGeoJson(geoJson.toByteArray())
        val result = graph.route(RoadCoordinate(0.0, 0.0), RoadCoordinate(0.0, 0.002))
        assertNotNull(result)
        assertEquals(3, result!!.points.size)
        assertEquals(222.0, result.distanceMeters, 4.0)
    }

    @Test fun rejectsCoordinatesTooFarFromImportedNetwork() {
        val graph = OfflineRoadGraph.parseGeoJson(geoJson.toByteArray())
        assertNull(graph.route(RoadCoordinate(20.0, 20.0), RoadCoordinate(0.0, 0.002)))
    }

    @Test fun rejectsUnsupportedGeoJsonRoot() {
        val result = runCatching { OfflineRoadGraph.parseGeoJson("""{"type":"Point","coordinates":[0,0]}""".toByteArray()) }
        assertEquals(true, result.isFailure)
    }

    @Test fun acceptsMultiLineStringSegments() {
        val input = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"MultiLineString","coordinates":[[[0,0],[0.001,0]],[[0.001,0],[0.002,0]]]}}]}"""
        val graph = OfflineRoadGraph.parseGeoJson(input.toByteArray())
        assertNotNull(graph.route(RoadCoordinate(0.0, 0.0), RoadCoordinate(0.0, 0.002)))
    }

    @Test fun rejectsMalformedOrOutOfRangeRoadCoordinates() {
        val malformed = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"LineString","coordinates":[[181,0],[182,0]]}}]}"""
        val result = runCatching { OfflineRoadGraph.parseGeoJson(malformed.toByteArray()) }
        assertEquals(true, result.isFailure)
    }

    @Test fun rejectsEmptyOrOversizedGeoJsonInput() {
        assertEquals(true, runCatching { OfflineRoadGraph.parseGeoJson(byteArrayOf()) }.isFailure)
        val oversized = ByteArray(15 * 1024 * 1024 + 1)
        assertEquals(true, runCatching { OfflineRoadGraph.parseGeoJson(oversized) }.isFailure)
    }
}
