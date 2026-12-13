package cn.router.dh.transit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitSearchTest {
    private val center = SearchCenter("中心", GeoPoint(31.2304, 121.4737))

    @Test
    fun radiusIncludesBoundaryAndExcludesOutsideStops() {
        val equatorCenter = SearchCenter("中心", GeoPoint(0.0, 0.0))
        val oneKmNorth = GeoPoint(Math.toDegrees(1.0 / 6371.0088), 0.0)
        val query = TransitSearchQuery(equatorCenter, radiusKm = 1)
        val stops = listOf(
            TransitStop("inside", "上海", "范围内", GeoPoint(0.005, 0.0)),
            TransitStop("outside", "上海", "范围外", GeoPoint(0.01, 0.0)),
            TransitStop("edge", "上海", "边界", oneKmNorth),
        )

        val results = TransitSearch.withinRadius(query, stops, emptyList(), true)

        assertEquals(listOf("inside", "edge"), results.stops.map { it.stop.id })
        assertEquals(1.0, TransitSearch.distanceKm(equatorCenter.location, oneKmNorth), 1e-9)
    }

    @Test
    fun routeIsIncludedWhenAtLeastOneStopIsInRangeAndDirectionsStaySeparate() {
        val route = TransitRoute(
            id = "route-1",
            city = "上海",
            name = "42路",
            directions = listOf(
                direction("outbound", "上行", listOf(
                    stop("near", "近站", GeoPoint(31.2304, 121.48)),
                    stop("far", "远站", GeoPoint(31.2304, 121.50)),
                )),
                direction("inbound", "下行", listOf(
                    stop("far-2", "远站", GeoPoint(31.2304, 121.50)),
                    stop("near-2", "近站", GeoPoint(31.2304, 121.48)),
                )),
            ),
        )

        val results = TransitSearch.withinRadius(
            TransitSearchQuery(center, 1), emptyList(), listOf(route), true,
        )

        assertEquals(1, results.routes.size)
        assertEquals(listOf("近站", "近站"), results.routes.single().inRangeStops.map { it.stop.name })
        assertEquals(listOf("上行", "下行"), route.directions.map { it.name })
    }

    @Test
    fun stopWithoutCoordinatesCannotParticipateInRadiusSearch() {
        val results = TransitSearch.withinRadius(
            TransitSearchQuery(center, 1),
            listOf(TransitStop("missing", "上海", "无坐标站", null)),
            emptyList(),
            hasCompleteCoverage = false,
        )

        assertTrue(results.isEmpty)
        assertFalse(results.hasCompleteCoverage)
    }

    @Test
    fun fallbackIdentityKeepsDistinctPlacesAndDirectionsSeparate() {
        val sameNamedStops = listOf(
            stop(null, "人民广场", GeoPoint(31.2304, 121.48)),
            stop(null, "人民广场", GeoPoint(31.2404, 121.48)),
        )

        assertEquals(2, sameNamedStops.map(TransitSearch::stopIdentity).distinct().size)

        val unlocatedDuplicates = listOf(
            TransitStop(null, "上海", "未知位置站点", null),
            TransitStop(null, "上海", "未知位置站点", null),
        )
        assertEquals(2, unlocatedDuplicates.map(TransitSearch::stopIdentity).distinct().size)

        val orderedStop = stop("ordered", "人民广场", GeoPoint(31.2304, 121.48))
        val firstSequenceRoute = fallbackRoute(orderedStop, sequence = 1)
        val secondSequenceRoute = fallbackRoute(orderedStop, sequence = 2)
        assertTrue(
            TransitSearch.routeIdentity(firstSequenceRoute) !=
                TransitSearch.routeIdentity(secondSequenceRoute),
        )
    }

    @Test
    fun duplicateStopRecordsMergeRouteAndDirectionMetadata() {
        val duplicateRecords = listOf(
            TransitStop("shared", "上海", "同一站点", GeoPoint(31.2304, 121.48), "东侧", listOf("10路")),
            TransitStop("shared", "上海", "同一站点", GeoPoint(31.2304, 121.48), "西侧", listOf("20路")),
        )

        val results = TransitSearch.withinRadius(
            TransitSearchQuery(center, 1), duplicateRecords, emptyList(), true,
        )

        assertEquals(1, results.stops.size)
        assertEquals(listOf("10路", "20路"), results.stops.single().stop.routeNames)
        assertEquals("东侧、西侧", results.stops.single().stop.direction)
    }

    @Test
    fun routeWithMissingStopOrderIsKeptAndMarkedIncomplete() {
        val stop = stop("unordered", "无站序站点", GeoPoint(31.2304, 121.48))
        val route = TransitRoute(
            id = "unordered-route",
            city = "上海",
            name = "站序不完整线路",
            directions = listOf(
                TransitRouteDirection(
                    directionId = "unordered-direction",
                    name = "方向不明",
                    stops = listOf(TransitRouteStop(stop, sequence = null)),
                ),
            ),
        )

        val results = TransitSearch.withinRadius(
            TransitSearchQuery(center, 1), emptyList(), listOf(route), true,
        )

        assertEquals(1, results.routes.size)
        assertFalse(results.routes.single().route.hasCompleteStopOrder)
    }

    @Test
    fun resultsSortStopsAndRoutesByNearestDistanceAndRetainCoverageFlag() {
        val closeStop = stop("close", "近站", GeoPoint(31.2304, 121.474))
        val farStop = stop("far", "稍远站", GeoPoint(31.2304, 121.48))
        val closeRoute = TransitRoute(
            id = "close-route",
            city = "上海",
            name = "近距离线路",
            directions = listOf(direction("close-dir", "去程", listOf(closeStop))),
        )
        val farRoute = TransitRoute(
            id = "far-route",
            city = "上海",
            name = "远距离线路",
            directions = listOf(direction("far-dir", "去程", listOf(farStop))),
        )

        val results = TransitSearch.withinRadius(
            TransitSearchQuery(center, 1),
            listOf(farStop, closeStop),
            listOf(farRoute, closeRoute),
            hasCompleteCoverage = false,
        )

        assertEquals(listOf("近站", "稍远站"), results.stops.map { it.stop.name })
        assertEquals(listOf("近距离线路", "远距离线路"), results.routes.map { it.route.name })
        assertFalse(results.hasCompleteCoverage)
    }

    @Test
    fun routeCompletenessRequiresNonemptyDirectionsAndUniqueSequences() {
        val stop = stop("s", "站", GeoPoint(31.2304, 121.48))
        assertFalse(TransitRoute("empty", "上海", "空线", emptyList()).hasCompleteStopOrder)
        assertFalse(
            TransitRoute(
                "duplicate-sequence",
                "上海",
                "重复站序",
                listOf(
                    TransitRouteDirection(
                        "d",
                        "去程",
                        listOf(TransitRouteStop(stop, 1), TransitRouteStop(stop, 1)),
                    ),
                ),
            ).hasCompleteStopOrder,
        )
        assertTrue(
            TransitRoute(
                "complete",
                "上海",
                "完整站序",
                listOf(direction("d", "去程", listOf(stop))),
            ).hasCompleteStopOrder,
        )
    }

    @Test
    fun duplicateRouteRecordsKeepDifferentStopsAtTheSameSequence() {
        val firstStop = stop("first", "甲站", GeoPoint(31.2304, 121.48))
        val secondStop = stop("second", "乙站", GeoPoint(31.2304, 121.48))
        val firstRoute = routeWithSequenceStop(firstStop)
        val secondRoute = routeWithSequenceStop(secondStop)

        val results = TransitSearch.withinRadius(
            TransitSearchQuery(center, 1), emptyList(), listOf(firstRoute, secondRoute), true,
        )

        assertEquals(1, results.routes.size)
        assertEquals(listOf("甲站", "乙站"), results.routes.single().inRangeStops.map { it.stop.name })
        assertFalse(results.routes.single().route.hasCompleteStopOrder)
    }

    @Test(expected = IllegalArgumentException::class)
    fun radiusAboveMaximumIsRejected() {
        TransitSearchQuery(center, 11)
    }

    @Test(expected = IllegalArgumentException::class)
    fun radiusBelowMinimumIsRejected() {
        TransitSearchQuery(center, 0)
    }

    private fun stop(id: String?, name: String, location: GeoPoint) =
        TransitStop(id = id, city = "上海", name = name, location = location)

    private fun direction(id: String, name: String, stops: List<TransitStop>) =
        TransitRouteDirection(
            directionId = id,
            name = name,
            stops = stops.mapIndexed { index, stop -> TransitRouteStop(stop, index + 1) },
        )

    private fun routeWithSequenceStop(stop: TransitStop) = TransitRoute(
        id = "shared-route",
        city = "上海",
        name = "重复线路记录",
        directions = listOf(
            TransitRouteDirection(
                directionId = "shared-direction",
                name = "去程",
                stops = listOf(TransitRouteStop(stop, sequence = 1)),
            ),
        ),
    )

    private fun fallbackRoute(stop: TransitStop, sequence: Int) = TransitRoute(
        id = null,
        city = "上海",
        name = "同名线路",
        directions = listOf(
            TransitRouteDirection(
                directionId = null,
                name = "去程",
                stops = listOf(TransitRouteStop(stop, sequence)),
            ),
        ),
    )
}
