package app.routeplanner.geo

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import app.routeplanner.routing.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Turns free-text addresses into coordinates using the device's built-in geocoder
 * (backed by Google Play services on most phones; no API key needed).
 * Also accepts raw "lat, lng" input.
 */
class AddressGeocoder(context: Context) {

    private val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
    private val cache = HashMap<String, Place>()

    val isAvailable: Boolean get() = Geocoder.isPresent()

    /** Returns null if the address could not be resolved. */
    suspend fun geocode(query: String): Place? {
        val key = query.trim()
        cache[key.lowercase()]?.let { return it.copy(label = key) }
        parseLatLng(key)?.let { return it }

        val address: Address? = if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocationName(key, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) = cont.resume(addresses.firstOrNull())
                    override fun onError(errorMessage: String?) = cont.resume(null)
                })
            }
        } else {
            withContext(Dispatchers.IO) {
                try {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(key, 1)?.firstOrNull()
                } catch (e: IOException) {
                    null
                }
            }
        }
        return address?.let { Place(key, it.latitude, it.longitude) }?.also { cache[key.lowercase()] = it }
    }

    companion object {
        private val LAT_LNG = Regex("""^\s*(-?\d{1,2}(?:\.\d+)?)\s*,\s*(-?\d{1,3}(?:\.\d+)?)\s*$""")

        fun parseLatLng(text: String): Place? {
            val m = LAT_LNG.matchEntire(text) ?: return null
            val lat = m.groupValues[1].toDouble()
            val lng = m.groupValues[2].toDouble()
            if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
            return Place(text.trim(), lat, lng)
        }
    }
}
