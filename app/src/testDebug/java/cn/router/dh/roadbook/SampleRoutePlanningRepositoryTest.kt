package cn.router.dh.roadbook

import cn.router.dh.transit.GeoPoint
import cn.router.dh.transit.TransitStop
import cn.router.dh.transit.TransitStopSelection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleRoutePlanningRepositoryTest {
    @Test
    fun returnsClearlyMarkedCandidatesForFlowTesting() = runBlocking {
        val repository = SampleRoutePlanningRepository()
        val request = RoutePlanningRequest(
            origin = TransitStopSelection(
                TransitStop("sample-stop", "样例城市", "演示起点", GeoPoint(31.23, 121.47)),
            ),
            destination = RoadbookDestination("演示终点", GeoPoint(31.24, 121.49)),
        )

        val outcome = repository.plan(request)

        assertTrue(repository.isDevelopmentData)
        assertTrue(outcome is RoutePlanningOutcome.Success)
        val plans = (outcome as RoutePlanningOutcome.Success).plans
        assertEquals(2, plans.size)
        assertTrue(plans.all { it.isValid && it.isDevelopmentData })
        assertEquals(2, plans.map { it.id }.distinct().size)
    }
}
