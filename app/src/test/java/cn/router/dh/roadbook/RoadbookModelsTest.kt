package cn.router.dh.roadbook

import cn.router.dh.transit.GeoPoint
import cn.router.dh.transit.TransitStop
import cn.router.dh.transit.TransitStopSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadbookModelsTest {
    private val destination = RoadbookDestination("终点", GeoPoint(31.24, 121.48))
    private val origin = TransitStopSelection(
        TransitStop("stop-1", "样例城市", "起点站", GeoPoint(31.23, 121.47)),
    )

    @Test
    fun onlyValidPlansWithTheSharedDestinationCanBeConfirmed() {
        val draft = draft()
        val confirmed = draft.appendConfirmedPlan("confirmed-1", plan("plan-1"), nowEpochMillis = 2)

        assertEquals(1, confirmed.confirmedPlans.size)
        assertEquals(0, confirmed.confirmedPlans.single().order)
        assertEquals(2, confirmed.updatedAtEpochMillis)
        assertThrows(IllegalArgumentException::class.java) {
            draft.appendConfirmedPlan("confirmed-invalid", plan("invalid", steps = emptyList()), 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            draft.appendConfirmedPlan("confirmed-other-destination", plan("other", destination = RoadbookDestination("别处", destination.location)), 2)
        }
    }

    @Test
    fun buildingPlansCanBeReorderedAndRemovedWithoutChangingTheirContents() {
        val first = plan("plan-1")
        val second = plan("plan-2")
        val draft = draft()
            .appendConfirmedPlan("confirmed-1", first, 2)
            .appendConfirmedPlan("confirmed-2", second, 3)

        val reordered = draft.reorderPlans(listOf("confirmed-2", "confirmed-1"), 4)
        assertEquals(listOf("confirmed-2", "confirmed-1"), reordered.confirmedPlans.map { it.id })
        assertEquals(listOf(0, 1), reordered.confirmedPlans.map { it.order })
        assertEquals(second, reordered.confirmedPlans.first().plan)

        val removed = reordered.removePlan("confirmed-2", 5)
        assertEquals(listOf("confirmed-1"), removed.confirmedPlans.map { it.id })
        assertEquals(0, removed.confirmedPlans.single().order)
    }

    @Test
    fun onlyNonemptyBuildingRoadbooksCanBeCompleted() {
        assertThrows(IllegalArgumentException::class.java) { draft().complete(2) }

        val completed = draft()
            .appendConfirmedPlan("confirmed-1", plan("plan-1"), 2)
            .complete(3)
        assertEquals(RoadbookStatus.COMPLETED, completed.status)
        assertFalse(completed.confirmedPlans.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            completed.removePlan("confirmed-1", 4)
        }
    }

    @Test
    fun invalidProviderCandidatesCannotBeConfirmed() {
        assertFalse(plan("", steps = listOf(RoutePlanStep(RouteStepKind.WALK, "步行"))).isValid)
        assertTrue(plan("valid").isValid)
    }

    @Test
    fun rejectsMissingCoordinatesSameLocationAndNegativeServiceFields() {
        val valid = plan("valid")
        assertFalse(valid.copy(origin = origin.copy(stop = origin.stop.copy(location = null))).isValid)
        assertFalse(valid.copy(destination = RoadbookDestination("起点", requireNotNull(origin.stop.location))).isValid)
        assertFalse(valid.copy(walkingDistanceMeters = -1).isValid)
        assertFalse(valid.copy(transferCount = -1).isValid)
        assertFalse(valid.copy(fareMinorUnits = -1).isValid)
        assertFalse(valid.copy(dataUpdatedAtEpochMillis = -1).isValid)
        assertFalse(valid.copy(steps = listOf(RoutePlanStep(RouteStepKind.WALK, "步行", durationSeconds = -1))).isValid)
    }

    @Test
    fun clockMovingBackwardsDoesNotInvalidatePersistedRoadbooks() {
        val book = draft().appendConfirmedPlan("confirmed-1", plan("plan-1"), 100)
        val changed = book.rename("新名称", 2).complete(3)
        assertEquals(100L, changed.updatedAtEpochMillis)
        assertEquals(changed, RoadbookBinaryCodec.decode(RoadbookBinaryCodec.encode(changed)))
    }

    @Test
    fun invalidReorderAndCompletedContentChangesAreRejected() {
        val book = draft().appendConfirmedPlan("confirmed-1", plan("plan-1"), 2)
        assertThrows(IllegalArgumentException::class.java) { book.reorderPlans(listOf("wrong-id"), 3) }
        assertThrows(IllegalArgumentException::class.java) { book.removePlan("missing-id", 3) }
        val completed = book.complete(3)
        assertThrows(IllegalArgumentException::class.java) {
            completed.appendConfirmedPlan("another-id", plan("another-plan"), 4)
        }
        assertThrows(IllegalArgumentException::class.java) {
            completed.reorderPlans(listOf("confirmed-1"), 4)
        }
    }

    @Test
    fun routePlanningRequestAcceptsOnlyValidCandidatesForItsExactEndpoints() {
        val request = RoutePlanningRequest(origin, destination)
        assertTrue(request.accepts(plan("matching")))
        assertFalse(request.accepts(plan("wrong-origin").copy(origin = origin.copy(
            stop = origin.stop.copy(name = "另一站"),
        ))))
        assertFalse(request.accepts(plan("wrong-destination").copy(
            destination = RoadbookDestination("其他终点", destination.location),
        )))
        assertFalse(request.accepts(plan("same-point").copy(
            destination = RoadbookDestination("同位置", requireNotNull(origin.stop.location)),
        )))
    }

    private fun draft() = Roadbook.newDraft(
        id = "roadbook-1",
        name = null,
        destination = destination,
        nowEpochMillis = 1,
    )

    private fun plan(
        id: String,
        destination: RoadbookDestination = this.destination,
        steps: List<RoutePlanStep> = listOf(RoutePlanStep(RouteStepKind.RIDE, "乘坐样例线路")),
    ) = RoutePlan(
        id = id,
        origin = origin,
        destination = destination,
        totalDurationSeconds = 600,
        steps = steps,
    )
}
