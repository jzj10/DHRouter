package cn.router.dh.transit

/**
 * Fictional data used only through the debug dependency injection path.
 * These records do not describe real stations or routes.
 */
class SampleTransitRepository : TransitDataRepository {
    override val displayName: String = "开发样例数据"
    override val isDevelopmentData: Boolean = true
    override val demonstrationCenter: SearchCenter = SearchCenter(
        label = "演示搜索中心",
        location = GeoPoint(31.2304, 121.4737),
    )

    override suspend fun search(query: TransitSearchQuery): TransitSearchOutcome =
        TransitSearchOutcome.Success(
            TransitSearch.withinRadius(
                query = query,
                stops = SAMPLE_STOPS,
                routes = SAMPLE_ROUTES,
                hasCompleteCoverage = false,
            ),
        )

    companion object {
        private val stopA = TransitStop(
            id = "sample-stop-a",
            city = "样例城市",
            name = "演示站点甲",
            location = GeoPoint(31.2320, 121.4740),
            direction = "东侧站台",
            routeNames = listOf("演示线路 1", "演示线路 2"),
        )
        private val stopB = TransitStop(
            id = "sample-stop-b",
            city = "样例城市",
            name = "演示站点乙",
            location = GeoPoint(31.2268, 121.4762),
            direction = "南侧站台",
            routeNames = listOf("演示线路 1"),
        )
        private val stopC = TransitStop(
            id = "sample-stop-c",
            city = "样例城市",
            name = "演示站点丙",
            location = GeoPoint(31.2380, 121.4700),
            routeNames = listOf("演示线路 2"),
        )
        private val stopD = TransitStop(
            id = "sample-stop-d",
            city = "样例城市",
            name = "演示站点丁",
            location = GeoPoint(31.2500, 121.4900),
            routeNames = listOf("演示线路 1"),
        )

        private val SAMPLE_STOPS = listOf(stopA, stopB, stopC, stopD)

        private val SAMPLE_ROUTES = listOf(
            TransitRoute(
                id = "sample-route-1",
                city = "样例城市",
                name = "演示线路 1",
                directions = listOf(
                    direction("sample-route-1-out", "去程", listOf(stopA, stopB, stopD)),
                    direction("sample-route-1-return", "返程", listOf(stopD, stopB, stopA)),
                ),
            ),
            TransitRoute(
                id = "sample-route-2",
                city = "样例城市",
                name = "演示线路 2",
                directions = listOf(
                    direction("sample-route-2-out", "去程", listOf(stopC, stopA)),
                ),
            ),
        )

        private fun direction(
            id: String,
            name: String,
            stops: List<TransitStop>,
        ) = TransitRouteDirection(
            directionId = id,
            name = name,
            stops = stops.mapIndexed { index, stop -> TransitRouteStop(stop, index + 1) },
        )
    }
}
