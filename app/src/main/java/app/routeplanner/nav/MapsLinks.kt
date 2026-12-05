package app.routeplanner.nav

import app.routeplanner.routing.Place

/**
 * Builds Google Maps directions links (https://developers.google.com/maps/documentation/urls).
 * Maps accepts at most 9 intermediate waypoints per link, so long routes are split into
 * consecutive legs where each leg's destination is the next leg's origin.
 */
object MapsLinks {
    const val MAX_WAYPOINTS = 9

    data class Leg(val fromIndex: Int, val toIndex: Int, val url: String)

    fun directionsLegs(route: List<Place>, maxWaypoints: Int = MAX_WAYPOINTS): List<Leg> {
        require(route.size >= 2) { "Route needs at least 2 places" }
        val legs = mutableListOf<Leg>()
        var i = 0
        val last = route.lastIndex
        while (i < last) {
            val j = minOf(i + maxWaypoints + 1, last)
            legs += Leg(i, j, directionsUrl(route.subList(i, j + 1)))
            i = j
        }
        return legs
    }

    fun directionsUrl(places: List<Place>): String {
        val origin = places.first()
        val dest = places.last()
        val waypoints = places.subList(1, places.size - 1)
        val sb = StringBuilder("https://www.google.com/maps/dir/?api=1")
            .append("&origin=").append(coord(origin))
            .append("&destination=").append(coord(dest))
            .append("&travelmode=driving")
        if (waypoints.isNotEmpty()) {
            sb.append("&waypoints=").append(waypoints.joinToString("%7C") { coord(it) })
        }
        return sb.toString()
    }

    /** Turn-by-turn navigation straight to one place (Google Maps app). */
    fun navigateUri(place: Place): String = "google.navigation:q=${coord(place)}&mode=d"

    /** Browser/any-app fallback for [navigateUri]: directions from current location to [place]. */
    fun destinationUrl(place: Place): String =
        "https://www.google.com/maps/dir/?api=1&destination=${coord(place)}&travelmode=driving"

    private fun coord(p: Place) = "%.6f,%.6f".format(java.util.Locale.US, p.lat, p.lon)
}
