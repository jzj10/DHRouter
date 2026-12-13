package cn.router.dh.transit

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure search operations shared by every transit data adapter. */
object TransitSearch {
    private const val EARTH_RADIUS_KM = 6371.0088

    fun distanceKm(first: GeoPoint, second: GeoPoint): Double {
        val latitudeDelta = Math.toRadians(second.latitude - first.latitude)
        val longitudeDelta = Math.toRadians(second.longitude - first.longitude)
        val firstLatitude = Math.toRadians(first.latitude)
        val secondLatitude = Math.toRadians(second.latitude)

        val haversine = sin(latitudeDelta / 2).let { it * it } +
            cos(firstLatitude) * cos(secondLatitude) *
            sin(longitudeDelta / 2).let { it * it }
        return 2 * EARTH_RADIUS_KM * atan2(sqrt(haversine), sqrt(1 - haversine))
    }

    fun withinRadius(
        query: TransitSearchQuery,
        stops: Iterable<TransitStop>,
        routes: Iterable<TransitRoute>,
        hasCompleteCoverage: Boolean,
    ): TransitSearchResults {
        val center = query.center.location
        val radius = query.radiusKm.toDouble()

        val nearbyStops = mergeStops(stops.toList()).asSequence()
            .mapNotNull { stop ->
                val location = stop.location ?: return@mapNotNull null
                val distance = distanceKm(center, location)
                if (distance <= radius) NearbyStop(stop, distance) else null
            }
            .distinctBy { stopIdentity(it.stop) }
            .sortedBy(NearbyStop::distanceKm)
            .toList()

        val nearbyRoutes = mergeRoutes(routes.toList()).asSequence()
            .mapNotNull { route ->
                val inRange = route.directions.flatMap { direction ->
                    direction.stops
                        .sortedWith(compareBy { it.sequence ?: Int.MAX_VALUE })
                        .filter { routeStop ->
                            routeStop.stop.location?.let { distanceKm(center, it) <= radius } == true
                        }
                }
                if (inRange.isEmpty()) return@mapNotNull null

                val nearest = inRange.minBy { routeStop ->
                    distanceKm(center, requireNotNull(routeStop.stop.location))
                }
                NearbyRoute(
                    route = route,
                    nearestStop = nearest.stop,
                    distanceKm = distanceKm(center, requireNotNull(nearest.stop.location)),
                    inRangeStops = inRange,
                )
            }
            .sortedBy(NearbyRoute::distanceKm)
            .toList()

        return TransitSearchResults(
            query = query,
            stops = nearbyStops,
            routes = nearbyRoutes,
            hasCompleteCoverage = hasCompleteCoverage,
        )
    }

    fun stopIdentity(stop: TransitStop): String = stop.id?.let { "id:$it" }
        ?: listOf(
            stop.city.trim().lowercase(),
            stop.name.trim().lowercase(),
            stop.location?.let { "${it.latitude}|${it.longitude}" }
                ?: "unlocated:${System.identityHashCode(stop)}",
        ).joinToString("|")

    private fun mergeStops(stops: List<TransitStop>): List<TransitStop> =
        stops.groupBy(::stopIdentity).values.map { duplicates ->
            val first = duplicates.first()
            first.copy(
                city = duplicates.firstOrNull { it.city.isNotBlank() }?.city ?: first.city,
                name = duplicates.firstOrNull { it.name.isNotBlank() }?.name ?: first.name,
                location = duplicates.firstNotNullOfOrNull(TransitStop::location),
                direction = duplicates.mapNotNull(TransitStop::direction)
                    .filter(String::isNotBlank)
                    .distinct()
                    .joinToString("、")
                    .ifBlank { null },
                routeNames = duplicates.flatMap(TransitStop::routeNames)
                    .filter(String::isNotBlank)
                    .distinct(),
            )
        }

    private fun mergeRoutes(routes: List<TransitRoute>): List<TransitRoute> =
        routes.groupBy(::routeIdentity).values.map { duplicates ->
            val first = duplicates.first()
            val directions = duplicates.flatMap(TransitRoute::directions)
                .groupBy { direction ->
                    direction.directionId?.let { "id:$it" }
                        ?: buildString {
                            append("signature:")
                            append(direction.name.trim().lowercase())
                            direction.stops.forEach { routeStop ->
                                append('|')
                                append(routeStop.sequence ?: "?")
                                append(':')
                                append(stopIdentity(routeStop.stop))
                            }
                        }
                }
                .values
                .map { duplicateDirections ->
                    val firstDirection = duplicateDirections.first()
                    val stopsBySequence = duplicateDirections.flatMap(TransitRouteDirection::stops)
                        .groupBy { routeStop ->
                            routeStop.sequence?.let { sequence ->
                                "sequence:$sequence:${stopIdentity(routeStop.stop)}"
                            }
                                ?: "unordered:${stopIdentity(routeStop.stop)}"
                        }
                    val mergedStops = stopsBySequence.values.map { duplicateStops ->
                        val firstStop = duplicateStops.first()
                        firstStop.copy(
                            stop = mergeStops(duplicateStops.map(TransitRouteStop::stop)).first(),
                        )
                    }.sortedWith(compareBy { it.sequence ?: Int.MAX_VALUE })
                    firstDirection.copy(stops = mergedStops)
                }
            first.copy(
                city = duplicates.firstOrNull { it.city.isNotBlank() }?.city ?: first.city,
                name = duplicates.firstOrNull { it.name.isNotBlank() }?.name ?: first.name,
                directions = directions,
            )
        }

    fun routeIdentity(route: TransitRoute): String = route.id?.let { "id:$it" }
        ?: buildString {
            append(route.city.trim().lowercase())
            append('|')
            append(route.name.trim().lowercase())
            route.directions.sortedBy { it.name }.forEach { direction ->
                append('|')
                append(direction.name.trim().lowercase())
                direction.stops.sortedBy(TransitRouteStop::sequence).forEach { routeStop ->
                    append('|')
                    append(routeStop.sequence ?: "?")
                    append(':')
                    append(stopIdentity(routeStop.stop))
                }
            }
        }
}
