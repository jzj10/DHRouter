package cn.router.dh.roadbook

import java.nio.charset.StandardCharsets
import java.util.UUID

/** Fictional route candidates used only to exercise the debug F002–F005 flow. */
class SampleRoutePlanningRepository : RoutePlanningRepository {
    override val isDevelopmentData: Boolean = true

    override suspend fun plan(request: RoutePlanningRequest): RoutePlanningOutcome {
        val seed = listOf(
            request.origin.stop.id,
            request.origin.stop.name,
            request.destination.name,
            request.destination.location.latitude,
            request.destination.location.longitude,
        ).joinToString("|")
        return RoutePlanningOutcome.Success(
            listOf(
                RoutePlan(
                    id = stableId("$seed|direct"),
                    origin = request.origin,
                    destination = request.destination,
                    totalDurationSeconds = 1_800,
                    steps = listOf(
                        RoutePlanStep(
                            kind = RouteStepKind.WALK,
                            title = "步行至${request.origin.stop.name}站台",
                            distanceMeters = 120,
                            durationSeconds = 180,
                        ),
                        RoutePlanStep(
                            kind = RouteStepKind.BOARD,
                            title = "在${request.origin.stop.name}上车",
                            lineName = "演示线路 1",
                        ),
                        RoutePlanStep(
                            kind = RouteStepKind.RIDE,
                            title = "乘坐演示线路 1",
                            lineName = "演示线路 1",
                            fromStop = request.origin.stop.name,
                            toStop = "演示换乘站",
                            durationSeconds = 1_200,
                        ),
                        RoutePlanStep(
                            kind = RouteStepKind.ALIGHT,
                            title = "在演示换乘站下车",
                            toStop = "演示换乘站",
                        ),
                        RoutePlanStep(
                            kind = RouteStepKind.WALK,
                            title = "步行至${request.destination.name}",
                            distanceMeters = 240,
                            durationSeconds = 420,
                        ),
                    ),
                    walkingDistanceMeters = 360,
                    transferCount = 0,
                    fareMinorUnits = 200,
                    dataSourceLabel = displayName,
                    isDevelopmentData = true,
                ),
                RoutePlan(
                    id = stableId("$seed|transfer"),
                    origin = request.origin,
                    destination = request.destination,
                    totalDurationSeconds = 2_700,
                    steps = listOf(
                        RoutePlanStep(RouteStepKind.WALK, "步行至${request.origin.stop.name}站台", distanceMeters = 180),
                        RoutePlanStep(RouteStepKind.BOARD, "在${request.origin.stop.name}上车", lineName = "演示线路 2"),
                        RoutePlanStep(RouteStepKind.RIDE, "乘坐演示线路 2 至演示换乘站", lineName = "演示线路 2"),
                        RoutePlanStep(RouteStepKind.TRANSFER, "在演示换乘站换乘"),
                        RoutePlanStep(RouteStepKind.BOARD, "换乘演示线路 3", lineName = "演示线路 3"),
                        RoutePlanStep(RouteStepKind.RIDE, "乘坐演示线路 3 至终点附近", lineName = "演示线路 3"),
                        RoutePlanStep(RouteStepKind.ALIGHT, "在演示终点站下车"),
                        RoutePlanStep(RouteStepKind.WALK, "步行至${request.destination.name}", distanceMeters = 320),
                    ),
                    walkingDistanceMeters = 500,
                    transferCount = 1,
                    fareMinorUnits = 300,
                    dataSourceLabel = displayName,
                    isDevelopmentData = true,
                ),
            ),
        )
    }

    private fun stableId(value: String): String =
        UUID.nameUUIDFromBytes(value.toByteArray(StandardCharsets.UTF_8)).toString()

    private companion object {
        const val displayName = "开发样例路线"
    }
}
