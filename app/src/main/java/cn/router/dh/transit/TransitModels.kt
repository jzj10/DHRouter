package cn.router.dh.transit

/** Geographic coordinates stored in WGS-84 decimal degrees. */
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
) {
    init {
        require(latitude in -90.0..90.0) { "latitude must be between -90 and 90" }
        require(longitude in -180.0..180.0) { "longitude must be between -180 and 180" }
    }
}

data class TransitStop(
    val id: String?,
    val city: String,
    val name: String,
    val location: GeoPoint?,
    val direction: String? = null,
    val routeNames: List<String> = emptyList(),
)

data class TransitRouteStop(
    val stop: TransitStop,
    val sequence: Int?,
)

data class TransitRouteDirection(
    val directionId: String?,
    val name: String,
    val stops: List<TransitRouteStop>,
)

data class TransitRoute(
    val id: String?,
    val city: String,
    val name: String,
    val directions: List<TransitRouteDirection>,
) {
    val hasCompleteStopOrder: Boolean
        get() = directions.isNotEmpty() && directions.all { direction ->
            val sequences = direction.stops.mapNotNull(TransitRouteStop::sequence)
            direction.stops.isNotEmpty() &&
                sequences.size == direction.stops.size &&
                sequences.distinct().size == sequences.size
        }
}

data class SearchCenter(
    val label: String,
    val location: GeoPoint,
)

data class PlaceCandidate(
    val name: String,
    val address: String,
    val administrativeArea: String?,
    val location: GeoPoint,
) {
    val searchCenter: SearchCenter
        get() = SearchCenter(name, location)
}

sealed interface PlaceSearchOutcome {
    data class Success(val candidates: List<PlaceCandidate>) : PlaceSearchOutcome
    data object ServiceUnavailable : PlaceSearchOutcome
    data object NoResults : PlaceSearchOutcome
    data class Failure(val message: String) : PlaceSearchOutcome
}

sealed interface MapCenterPickOutcome {
    data class Selected(val center: SearchCenter) : MapCenterPickOutcome
    data object ServiceUnavailable : MapCenterPickOutcome
    data object Cancelled : MapCenterPickOutcome
    data class Failure(val message: String) : MapCenterPickOutcome
}

/** Provider boundary for POI search and in-app map picking. */
interface PlaceDiscoveryRepository {
    suspend fun search(query: String): PlaceSearchOutcome
    suspend fun pickMapCenter(): MapCenterPickOutcome
}

class UnavailablePlaceDiscoveryRepository : PlaceDiscoveryRepository {
    override suspend fun search(query: String): PlaceSearchOutcome =
        PlaceSearchOutcome.ServiceUnavailable

    override suspend fun pickMapCenter(): MapCenterPickOutcome =
        MapCenterPickOutcome.ServiceUnavailable
}

data class TransitSearchQuery(
    val center: SearchCenter,
    val radiusKm: Int,
) {
    init {
        require(radiusKm in MIN_RADIUS_KM..MAX_RADIUS_KM) {
            "radius must be between $MIN_RADIUS_KM and $MAX_RADIUS_KM km"
        }
    }

    companion object {
        const val MIN_RADIUS_KM = 1
        const val MAX_RADIUS_KM = 10
        const val DEFAULT_RADIUS_KM = 1
    }
}

enum class TransitFilter {
    ALL,
    STOPS,
    ROUTES,
}

data class NearbyStop(
    val stop: TransitStop,
    val distanceKm: Double,
)

data class NearbyRoute(
    val route: TransitRoute,
    val nearestStop: TransitStop,
    val distanceKm: Double,
    val inRangeStops: List<TransitRouteStop>,
)

data class TransitSearchResults(
    val query: TransitSearchQuery,
    val stops: List<NearbyStop>,
    val routes: List<NearbyRoute>,
    val hasCompleteCoverage: Boolean,
) {
    val isEmpty: Boolean
        get() = stops.isEmpty() && routes.isEmpty()
}

/** Payload passed to the future F002 navigation boundary. */
data class TransitStopSelection(
    val stop: TransitStop,
    val routeId: String? = null,
    val routeName: String? = null,
    val directionId: String? = null,
    val directionName: String? = null,
)

sealed interface TransitSearchOutcome {
    data class Success(val results: TransitSearchResults) : TransitSearchOutcome
    data class UnsupportedCoverage(val regionLabel: String?) : TransitSearchOutcome
    data class Failure(val message: String) : TransitSearchOutcome
    data object DataSourceUnavailable : TransitSearchOutcome
}

interface TransitDataRepository {
    val displayName: String
        get() = "公交数据"

    val isDevelopmentData: Boolean
        get() = false

    val demonstrationCenter: SearchCenter?
        get() = null

    /** Implementations doing disk or network access must switch off the main thread. */
    suspend fun search(query: TransitSearchQuery): TransitSearchOutcome
}
