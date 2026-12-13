package cn.router.dh.roadbook

import cn.router.dh.transit.GeoPoint
import cn.router.dh.transit.TransitStopSelection

data class RoadbookDestination(
    val name: String,
    val location: GeoPoint,
) {
    init {
        require(name.isNotBlank()) { "Destination name must not be blank" }
    }
}

enum class RoadbookStatus {
    BUILDING,
    COMPLETED,
}

enum class RouteStepKind {
    WALK,
    BOARD,
    RIDE,
    TRANSFER,
    ALIGHT,
    ARRIVE,
}

/** Fields are limited to values returned by the route service; absent values stay null. */
data class RoutePlanStep(
    val kind: RouteStepKind,
    val title: String,
    val detail: String? = null,
    val lineName: String? = null,
    val fromStop: String? = null,
    val toStop: String? = null,
    val distanceMeters: Int? = null,
    val durationSeconds: Int? = null,
)

data class RoutePlan(
    val id: String,
    val origin: TransitStopSelection,
    val destination: RoadbookDestination,
    val totalDurationSeconds: Int,
    val steps: List<RoutePlanStep>,
    val walkingDistanceMeters: Int? = null,
    val transferCount: Int? = null,
    val fareMinorUnits: Int? = null,
    val dataUpdatedAtEpochMillis: Long? = null,
    val dataSourceLabel: String? = null,
    val isDevelopmentData: Boolean = false,
) {
    val isValid: Boolean
        get() = id.isNotBlank() &&
            origin.stop.name.isNotBlank() &&
            origin.stop.location != null &&
            destination.name.isNotBlank() &&
            origin.stop.location != destination.location &&
            totalDurationSeconds > 0 &&
            (walkingDistanceMeters == null || walkingDistanceMeters >= 0) &&
            (transferCount == null || transferCount >= 0) &&
            (fareMinorUnits == null || fareMinorUnits >= 0) &&
            (dataUpdatedAtEpochMillis == null || dataUpdatedAtEpochMillis >= 0) &&
            steps.isNotEmpty() &&
            steps.all {
                it.title.isNotBlank() &&
                    (it.distanceMeters == null || it.distanceMeters >= 0) &&
                    (it.durationSeconds == null || it.durationSeconds >= 0)
            }
}

data class ConfirmedRoutePlan(
    val id: String,
    val order: Int,
    val plan: RoutePlan,
)

data class Roadbook(
    val id: String,
    val name: String?,
    val destination: RoadbookDestination,
    val status: RoadbookStatus,
    val confirmedPlans: List<ConfirmedRoutePlan>,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
) {
    fun appendConfirmedPlan(
        confirmedPlanId: String,
        plan: RoutePlan,
        nowEpochMillis: Long,
    ): Roadbook {
        require(status == RoadbookStatus.BUILDING) { "Completed roadbooks are read-only" }
        require(plan.isValid) { "Only a complete route plan can be confirmed" }
        require(plan.destination == destination) { "The route plan must use this roadbook destination" }
        require(confirmedPlanId.isNotBlank())
        return copy(
            confirmedPlans = confirmedPlans + ConfirmedRoutePlan(
                id = confirmedPlanId,
                order = confirmedPlans.size,
                plan = plan,
            ),
            updatedAtEpochMillis = nowEpochMillis.coerceAtLeast(updatedAtEpochMillis),
        )
    }

    fun reorderPlans(orderedIds: List<String>, nowEpochMillis: Long): Roadbook {
        require(status == RoadbookStatus.BUILDING) { "Completed roadbooks are read-only" }
        require(orderedIds.size == confirmedPlans.size)
        require(orderedIds.toSet().size == orderedIds.size)
        require(orderedIds.toSet() == confirmedPlans.map { it.id }.toSet())
        val plansById = confirmedPlans.associateBy { it.id }
        return copy(
            confirmedPlans = orderedIds.mapIndexed { index, planId ->
                requireNotNull(plansById[planId]).copy(order = index)
            },
            updatedAtEpochMillis = nowEpochMillis.coerceAtLeast(updatedAtEpochMillis),
        )
    }

    fun removePlan(planId: String, nowEpochMillis: Long): Roadbook {
        require(status == RoadbookStatus.BUILDING) { "Completed roadbooks are read-only" }
        val remaining = confirmedPlans.filterNot { it.id == planId }
        require(remaining.size != confirmedPlans.size) { "Route plan not found" }
        return copy(
            confirmedPlans = remaining.mapIndexed { index, plan -> plan.copy(order = index) },
            updatedAtEpochMillis = nowEpochMillis.coerceAtLeast(updatedAtEpochMillis),
        )
    }

    fun complete(nowEpochMillis: Long): Roadbook {
        require(status == RoadbookStatus.BUILDING) { "Roadbook is already completed" }
        require(confirmedPlans.isNotEmpty()) { "An empty roadbook cannot be completed" }
        return copy(
            status = RoadbookStatus.COMPLETED,
            updatedAtEpochMillis = nowEpochMillis.coerceAtLeast(updatedAtEpochMillis),
        )
    }

    fun rename(newName: String?, nowEpochMillis: Long): Roadbook = copy(
        name = newName?.trim()?.takeIf(String::isNotEmpty),
        updatedAtEpochMillis = nowEpochMillis.coerceAtLeast(updatedAtEpochMillis),
    )

    companion object {
        fun newDraft(
            id: String,
            name: String?,
            destination: RoadbookDestination,
            nowEpochMillis: Long,
        ): Roadbook {
            require(id.isNotBlank())
            require(destination.name.isNotBlank())
            return Roadbook(
                id = id,
                name = name?.trim()?.takeIf(String::isNotEmpty),
                destination = destination,
                status = RoadbookStatus.BUILDING,
                confirmedPlans = emptyList(),
                createdAtEpochMillis = nowEpochMillis,
                updatedAtEpochMillis = nowEpochMillis,
            )
        }
    }
}

sealed interface RoutePlanningOutcome {
    data class Success(val plans: List<RoutePlan>) : RoutePlanningOutcome
    data object UnsupportedCoverage : RoutePlanningOutcome
    data object NoRouteFound : RoutePlanningOutcome
    data class Failure(val message: String) : RoutePlanningOutcome
    data object ServiceUnavailable : RoutePlanningOutcome
}

data class RoutePlanningRequest(
    val origin: TransitStopSelection,
    val destination: RoadbookDestination,
) {
    fun accepts(plan: RoutePlan): Boolean =
        plan.isValid && plan.origin == origin && plan.destination == destination
}

/** External routing providers will be added behind this boundary after API research. */
interface RoutePlanningRepository {
    val isDevelopmentData: Boolean
        get() = false

    suspend fun plan(request: RoutePlanningRequest): RoutePlanningOutcome
}

class UnavailableRoutePlanningRepository : RoutePlanningRepository {
    override suspend fun plan(request: RoutePlanningRequest): RoutePlanningOutcome =
        RoutePlanningOutcome.ServiceUnavailable
}

interface DraftRoadbookRepository {
    suspend fun load(): Roadbook?
    suspend fun save(roadbook: Roadbook)
    suspend fun clear()
}
