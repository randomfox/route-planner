package app.routeplanner.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.routeplanner.geo.AddressGeocoder
import app.routeplanner.routing.FallbackMatrixProvider
import app.routeplanner.routing.OsrmMatrixProvider
import app.routeplanner.routing.Place
import app.routeplanner.routing.RouteOptimizer
import app.routeplanner.routing.StraightLineMatrixProvider
import app.routeplanner.routing.TravelMatrixProvider
import app.routeplanner.scan.AddressTextParser
import app.routeplanner.scan.TextScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Objective { TIME, DISTANCE }

data class StopInput(val id: Long, val text: String)

data class PlannedRoute(
    /** Start, stops in optimised order, end. */
    val places: List<Place>,
    val legSeconds: List<Double>,
    val legMeters: List<Double>,
    val totalSeconds: Double,
    val totalMeters: Double,
    /** Cost of the stops in the order they were entered, for comparison. */
    val enteredOrderSeconds: Double,
    val enteredOrderMeters: Double,
    val source: String,
)

data class UiState(
    val start: String = "",
    val end: String = "",
    val returnToStart: Boolean = true,
    val stops: List<StopInput> = listOf(StopInput(0, "")),
    val objective: Objective = Objective.TIME,
    val busy: Boolean = false,
    val progress: String? = null,
    val error: String? = null,
    val route: PlannedRoute? = null,
    /** True while OCR is running on a photo. */
    val scanning: Boolean = false,
    /** Addresses read from a photo, waiting for the user to check/edit them. One per line. */
    val scanReview: String? = null,
)

class RouteViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("route_planner", Context.MODE_PRIVATE)
    private val geocoder = AddressGeocoder(app)
    private val matrixProvider: TravelMatrixProvider =
        FallbackMatrixProvider(OsrmMatrixProvider(), StraightLineMatrixProvider())
    private val optimizer = RouteOptimizer()
    private val scanner = TextScanner(app)

    private var nextId = 1L
    private var job: Job? = null

    private val _state = MutableStateFlow(
        UiState(
            start = prefs.getString(KEY_START, "") ?: "",
            end = prefs.getString(KEY_END, "") ?: "",
            returnToStart = prefs.getBoolean(KEY_RETURN, true),
        )
    )
    val state: StateFlow<UiState> = _state

    fun setStart(v: String) { _state.update { it.copy(start = v) }; prefs.edit().putString(KEY_START, v).apply() }
    fun setEnd(v: String) { _state.update { it.copy(end = v) }; prefs.edit().putString(KEY_END, v).apply() }
    fun setReturnToStart(v: Boolean) { _state.update { it.copy(returnToStart = v) }; prefs.edit().putBoolean(KEY_RETURN, v).apply() }
    fun setObjective(o: Objective) = _state.update { it.copy(objective = o) }
    fun dismissError() = _state.update { it.copy(error = null) }

    fun addStop() = _state.update { it.copy(stops = it.stops + StopInput(nextId++, "")) }
    fun updateStop(id: Long, text: String) =
        _state.update { s -> s.copy(stops = s.stops.map { if (it.id == id) it.copy(text = text) else it }) }
    fun removeStop(id: Long) = _state.update { s ->
        val left = s.stops.filterNot { it.id == id }
        s.copy(stops = left.ifEmpty { listOf(StopInput(nextId++, "")) })
    }
    fun clearStops() = _state.update { it.copy(stops = listOf(StopInput(nextId++, "")), route = null) }

    /** Adds one stop per non-blank line (paste a list from a spreadsheet, email, etc.). */
    fun pasteStops(text: String) {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return
        _state.update { s ->
            val existing = s.stops.filter { it.text.isNotBlank() }
            s.copy(stops = existing + lines.map { StopInput(nextId++, it) })
        }
    }

    /** A fresh content:// Uri the camera app can write a photo to. */
    fun newPhotoUri(): Uri {
        val app = getApplication<Application>()
        val dir = File(app.cacheDir, "scans").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only ever need the latest photo
        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
    }

    fun scanImage(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(scanning = true, error = null) }
            try {
                val addresses = AddressTextParser.parse(scanner.readBlocks(uri))
                _state.update {
                    if (addresses.isEmpty()) it.copy(scanning = false, error = "No addresses found in that photo. Try a closer, well-lit shot with the list filling the frame.")
                    else it.copy(scanning = false, scanReview = addresses.joinToString("\n"))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(scanning = false, error = "Couldn't read the photo: ${e.message ?: e.javaClass.simpleName}") }
            }
        }
    }

    fun confirmScan(text: String) { pasteStops(text); dismissScan() }
    fun dismissScan() = _state.update { it.copy(scanReview = null) }

    fun optimize() {
        val s = _state.value
        val startText = s.start.trim()
        val endText = if (s.returnToStart) startText else s.end.trim()
        val stopTexts = s.stops.map { it.text.trim() }.filter { it.isNotEmpty() }

        when {
            startText.isEmpty() -> return fail("Enter a start address.")
            endText.isEmpty() -> return fail("Enter an end address or tick \"Return to start\".")
            stopTexts.isEmpty() -> return fail("Add at least one delivery address.")
            stopTexts.size > MAX_STOPS -> return fail("Up to $MAX_STOPS stops are supported (you have ${stopTexts.size}).")
            !geocoder.isAvailable -> return fail("This device has no geocoding service. Enter stops as \"lat, lng\".")
        }

        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, route = null) }
            try {
                val inputs = listOf(startText) + stopTexts + listOf(endText)
                val places = ArrayList<Place>(inputs.size)
                val failed = mutableListOf<String>()
                inputs.forEachIndexed { i, text ->
                    _state.update { it.copy(progress = "Finding address ${i + 1} of ${inputs.size}…") }
                    val p = geocoder.geocode(text)
                    if (p == null) failed += text else places += p
                }
                if (failed.isNotEmpty()) {
                    fail("Couldn't find:\n• " + failed.joinToString("\n• ") + "\nCheck the spelling or add city/postcode.")
                    return@launch
                }

                _state.update { it.copy(progress = "Getting travel times…") }
                val matrix = matrixProvider.matrix(places)
                val cost = if (s.objective == Objective.TIME) matrix.seconds else matrix.meters

                _state.update { it.copy(progress = "Optimising ${stopTexts.size} stops…") }
                val order = withContext(Dispatchers.Default) { optimizer.optimize(cost) }
                val entered = places.indices.toList()

                val legSec = order.zipWithNext { a, b -> matrix.seconds[a][b] }
                val legM = order.zipWithNext { a, b -> matrix.meters[a][b] }
                val route = PlannedRoute(
                    places = order.map { places[it] },
                    legSeconds = legSec,
                    legMeters = legM,
                    totalSeconds = legSec.sum(),
                    totalMeters = legM.sum(),
                    enteredOrderSeconds = RouteOptimizer.pathCost(matrix.seconds, entered),
                    enteredOrderMeters = RouteOptimizer.pathCost(matrix.meters, entered),
                    source = matrix.source,
                )
                _state.update { it.copy(busy = false, progress = null, route = route) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                fail("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun fail(msg: String) = _state.update { it.copy(busy = false, progress = null, error = msg) }

    companion object {
        const val MAX_STOPS = 98 // + start + end = 100, the public OSRM table limit
        private const val KEY_START = "start"
        private const val KEY_END = "end"
        private const val KEY_RETURN = "return_to_start"
    }
}
