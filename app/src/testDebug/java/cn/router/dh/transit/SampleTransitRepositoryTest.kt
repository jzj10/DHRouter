package cn.router.dh.transit

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleTransitRepositoryTest {
    @Test
    fun sampleRepositoryUsesSearchRulesAndNeverClaimsCompleteCoverage() = runBlocking {
        val repository = SampleTransitRepository()
        val outcome = repository.search(
            TransitSearchQuery(requireNotNull(repository.demonstrationCenter), radiusKm = 1),
        )

        assertTrue(repository.isDevelopmentData)
        assertTrue(outcome is TransitSearchOutcome.Success)
        val results = (outcome as TransitSearchOutcome.Success).results
        assertFalse(results.hasCompleteCoverage)
        assertTrue(results.stops.isNotEmpty())
        assertTrue(results.routes.isNotEmpty())
        assertTrue(results.stops.all { it.stop.name.startsWith("演示站点") })
        assertTrue(results.routes.all { it.route.name.startsWith("演示线路") })
    }
}
