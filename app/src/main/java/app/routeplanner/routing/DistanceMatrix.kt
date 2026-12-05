package app.routeplanner.routing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Place(val label: String, val lat: Double, val lon: Double)

/** Directed travel costs between places: [seconds][i][j] and [meters][i][j]. */
class TravelMatrix(
    val seconds: Array<DoubleArray>,
    val meters: Array<DoubleArray>,
    /** Human-readable note about where the numbers came from. */
    val source: String,
)

interface TravelMatrixProvider {
    suspend fun matrix(places: List<Place>): TravelMatrix
}

/**
 * Real road-network drive times/distances from an OSRM server's `table` service.
 *
 * The default is the free public demo server, which is fine for trying the app but has a
 * fair-use policy and a ~100 coordinate limit. For real deployments, run your own OSRM
 * (or swap in a Google/Mapbox/GraphHopper matrix provider behind this same interface).
 */
class OsrmMatrixProvider(
    private val baseUrl: String = "https://router.project-osrm.org",
    private val profile: String = "driving",
) : TravelMatrixProvider {

    override suspend fun matrix(places: List<Place>): TravelMatrix = withContext(Dispatchers.IO) {
        val coords = places.joinToString(";") { "${it.lon},${it.lat}" }
        val url = URL("$baseUrl/table/v1/$profile/$coords?annotations=duration,distance")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "RoutePlanner-Android/1.0")
        }
        try {
            if (conn.responseCode != 200) error("OSRM HTTP ${conn.responseCode}")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (json.optString("code") != "Ok") error("OSRM: ${json.optString("message", json.optString("code"))}")
            TravelMatrix(
                seconds = readTable(json, "durations", places.size),
                meters = readTable(json, "distances", places.size),
                source = "Road network (OSRM)",
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun readTable(json: JSONObject, key: String, n: Int): Array<DoubleArray> {
        val rows = json.getJSONArray(key)
        return Array(n) { i ->
            val row = rows.getJSONArray(i)
            // null = no route found between the two points; make it effectively forbidden.
            DoubleArray(n) { j -> if (row.isNull(j)) UNREACHABLE else row.getDouble(j) }
        }
    }

    companion object {
        const val UNREACHABLE = 1e9
    }
}

/** Offline fallback: great-circle distance with a detour factor and an assumed average speed. */
class StraightLineMatrixProvider(
    private val detourFactor: Double = 1.3,
    private val avgSpeedMetersPerSec: Double = 40_000.0 / 3600.0, // 40 km/h
) : TravelMatrixProvider {
    override suspend fun matrix(places: List<Place>): TravelMatrix {
        val n = places.size
        val meters = Array(n) { i -> DoubleArray(n) { j -> haversineMeters(places[i], places[j]) * detourFactor } }
        val seconds = Array(n) { i -> DoubleArray(n) { j -> meters[i][j] / avgSpeedMetersPerSec } }
        return TravelMatrix(seconds, meters, "Straight-line estimate (offline)")
    }
}

/** Tries [primary]; if it fails (no network, server down, too many points) uses [fallback]. */
class FallbackMatrixProvider(
    private val primary: TravelMatrixProvider,
    private val fallback: TravelMatrixProvider,
) : TravelMatrixProvider {
    override suspend fun matrix(places: List<Place>): TravelMatrix =
        try {
            primary.matrix(places)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val m = fallback.matrix(places)
            TravelMatrix(m.seconds, m.meters, "${m.source} — road data unavailable: ${e.message}")
        }
}

fun haversineMeters(a: Place, b: Place): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(h))
}
