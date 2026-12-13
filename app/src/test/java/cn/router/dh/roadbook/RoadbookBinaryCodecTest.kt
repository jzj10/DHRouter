package cn.router.dh.roadbook

import cn.router.dh.transit.GeoPoint
import cn.router.dh.transit.TransitStop
import cn.router.dh.transit.TransitStopSelection
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RoadbookBinaryCodecTest {
    @Test
    fun roundTripPreservesAllAvailableRouteAndRoadbookFields() {
        val destination = RoadbookDestination("外滩", GeoPoint(31.24, 121.49))
        val origin = TransitStopSelection(
            stop = TransitStop(
                id = "stop-id",
                city = "上海",
                name = "人民广场",
                location = GeoPoint(31.23, 121.47),
                direction = "北侧",
                routeNames = listOf("演示线路 1"),
            ),
            routeId = "route-id",
            routeName = "演示线路 1",
            directionId = "direction-id",
            directionName = "去程",
        )
        val plan = RoutePlan(
            id = "provider-plan-id",
            origin = origin,
            destination = destination,
            totalDurationSeconds = 900,
            steps = listOf(
                RoutePlanStep(RouteStepKind.WALK, "步行至站点", distanceMeters = 120),
                RoutePlanStep(RouteStepKind.RIDE, "乘坐线路", lineName = "演示线路 1"),
                RoutePlanStep(RouteStepKind.ALIGHT, "人民广场站下车", toStop = "外滩"),
            ),
            walkingDistanceMeters = 360,
            transferCount = 0,
            fareMinorUnits = 200,
            dataUpdatedAtEpochMillis = 1_800_000_000_000,
            dataSourceLabel = "样例路线服务",
            isDevelopmentData = true,
        )
        val roadbook = Roadbook.newDraft(
            id = "roadbook-id",
            name = "城市漫游",
            destination = destination,
            nowEpochMillis = 1_700_000_000_000,
        ).appendConfirmedPlan("confirmed-id", plan, 1_700_000_000_100)
            .complete(1_700_000_000_200)

        val bytes = RoadbookBinaryCodec.encode(roadbook)
        val decoded = RoadbookBinaryCodec.decode(bytes)

        assertEquals(roadbook, decoded)
        assertArrayEquals(bytes, RoadbookBinaryCodec.encode(decoded))
    }

    @Test
    fun rejectsUnsupportedVersionsAndCorruptBytes() {
        val valid = RoadbookBinaryCodec.encode(emptyDraft())
        val unsupportedVersion = valid.copyOf().apply {
            // The version immediately follows the four-byte magic number.
            this[7] = 2
        }

        assertThrows(UnsupportedRoadbookVersionException::class.java) {
            RoadbookBinaryCodec.decode(unsupportedVersion)
        }
        assertThrows(Exception::class.java) {
            RoadbookBinaryCodec.decode(byteArrayOf(1, 2, 3))
        }
    }

    @Test
    fun rejectsTrailingTruncatedAndInvalidLengthData() {
        val valid = RoadbookBinaryCodec.encode(emptyDraft())
        assertThrows(java.io.IOException::class.java) {
            RoadbookBinaryCodec.decode(valid + byteArrayOf(0))
        }
        assertThrows(java.io.IOException::class.java) {
            RoadbookBinaryCodec.decode(valid.copyOf(valid.size - 1))
        }
        val corruptedChecksum = valid.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        assertThrows(java.io.IOException::class.java) {
            RoadbookBinaryCodec.decode(corruptedChecksum)
        }
        val invalidLength = valid.copyOf().apply {
            for (index in 8..11) this[index] = 0x7f
        }
        assertThrows(java.io.IOException::class.java) { RoadbookBinaryCodec.decode(invalidLength) }
    }

    private fun emptyDraft() = Roadbook.newDraft(
        id = "empty-building-draft",
        name = null,
        destination = RoadbookDestination("终点", GeoPoint(0.0, 0.0)),
        nowEpochMillis = 1,
    )
}
