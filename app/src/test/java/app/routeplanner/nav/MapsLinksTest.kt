package app.routeplanner.nav

import app.routeplanner.geo.AddressGeocoder
import app.routeplanner.routing.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapsLinksTest {

    private fun places(n: Int) = List(n) { Place("p$it", 40.0 + it * 0.01, -74.0) }

    @Test
    fun shortRouteIsSingleLink() {
        val legs = MapsLinks.directionsLegs(places(5))
        assertEquals(1, legs.size)
        assertEquals(0, legs[0].fromIndex)
        assertEquals(4, legs[0].toIndex)
        assertTrue(legs[0].url.contains("waypoints=40.010000,-74.000000%7C40.020000"))
    }

    @Test
    fun longRouteIsSplitWithSharedEndpoints() {
        val route = places(25) // start + 23 stops + end
        val legs = MapsLinks.directionsLegs(route)
        assertEquals(0, legs.first().fromIndex)
        assertEquals(24, legs.last().toIndex)
        legs.zipWithNext().forEach { (a, b) -> assertEquals(a.toIndex, b.fromIndex) }
        legs.forEach { assertTrue(it.toIndex - it.fromIndex - 1 <= MapsLinks.MAX_WAYPOINTS) }
    }

    @Test
    fun noWaypointsParamWhenOnlyTwoPlaces() {
        val url = MapsLinks.directionsUrl(places(2))
        assertTrue(!url.contains("waypoints"))
    }

    @Test
    fun parsesLatLng() {
        val p = AddressGeocoder.parseLatLng(" 51.5007, -0.1246 ")
        assertNotNull(p)
        assertEquals(51.5007, p!!.lat, 1e-9)
        assertNull(AddressGeocoder.parseLatLng("123 Main St"))
        assertNull(AddressGeocoder.parseLatLng("95, 10"))
    }
}
