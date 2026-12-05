package app.routeplanner.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.routeplanner.nav.MapsLinks
import app.routeplanner.routing.Place

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutePlannerScreen(vm: RouteViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    var showPaste by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    // Camera: the system camera app writes the photo to a Uri we provide (no CAMERA permission needed).
    var pendingPhoto by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingPhoto
        if (saved && uri != null) vm.scanImage(uri)
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.scanImage(uri)
    }
    fun launchCamera() {
        val uri = vm.newPhotoUri()
        pendingPhoto = uri
        try {
            takePhoto.launch(uri)
        } catch (e: android.content.ActivityNotFoundException) {
            Toast.makeText(ctx, "No camera app found", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Delivery Route Planner") }) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionTitle("Start & end") }
            item {
                OutlinedTextField(
                    value = s.start, onValueChange = vm::setStart, singleLine = true,
                    label = { Text("Start (depot)") }, modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = s.returnToStart, onCheckedChange = vm::setReturnToStart)
                    Text("Return to start")
                }
            }
            if (!s.returnToStart) item {
                OutlinedTextField(
                    value = s.end, onValueChange = vm::setEnd, singleLine = true,
                    label = { Text("End") }, modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Deliveries (${s.stops.count { it.text.isNotBlank() }})", Modifier.weight(1f))
                    TextButton(onClick = vm::clearStops) { Text("Clear") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = ::launchCamera, enabled = !s.scanning) {
                        Icon(Icons.Default.Search, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Scan photo")
                    }
                    OutlinedButton(
                        onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = !s.scanning,
                    ) { Text("Gallery") }
                    OutlinedButton(onClick = { showPaste = true }, enabled = !s.scanning) { Text("Paste") }
                    if (s.scanning) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
            itemsIndexed(s.stops, key = { _, st -> st.id }) { i, stop ->
                OutlinedTextField(
                    value = stop.text, onValueChange = { vm.updateStop(stop.id, it) }, singleLine = true,
                    label = { Text("Stop ${i + 1}") }, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(onClick = { vm.removeStop(stop.id) }) {
                            Icon(Icons.Default.Close, contentDescription = "Remove stop")
                        }
                    },
                )
            }
            item {
                OutlinedButton(onClick = vm::addStop) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Add stop")
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Optimise for:")
                    FilterChip(selected = s.objective == Objective.TIME, onClick = { vm.setObjective(Objective.TIME) }, label = { Text("Time") })
                    FilterChip(selected = s.objective == Objective.DISTANCE, onClick = { vm.setObjective(Objective.DISTANCE) }, label = { Text("Distance") })
                }
            }
            item {
                Button(onClick = vm::optimize, enabled = !s.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    if (s.busy) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(s.progress ?: "Working…")
                    } else {
                        Text("Optimise route")
                    }
                }
            }

            s.route?.let { route -> routeResults(route) }
        }
    }

    if (showPaste) PasteDialog(onDismiss = { showPaste = false }, onAdd = { vm.pasteStops(it); showPaste = false })
    s.scanReview?.let { scanned ->
        PasteDialog(
            title = "Check scanned addresses",
            hint = "Fix any misread text. One address per line; delete lines you don't want.",
            initial = scanned,
            confirmLabel = "Add ${scanned.lines().count { it.isNotBlank() }} stops",
            onDismiss = vm::dismissScan,
            onAdd = vm::confirmScan,
        )
    }
    s.error?.let { msg ->
        AlertDialog(
            onDismissRequest = vm::dismissError,
            confirmButton = { TextButton(onClick = vm::dismissError) { Text("OK") } },
            title = { Text("Can't plan route") },
            text = { Text(msg) },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.routeResults(route: PlannedRoute) {
    item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
    item {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Optimised route", style = MaterialTheme.typography.titleMedium)
                Text("${formatDuration(route.totalSeconds)} · ${formatDistance(route.totalMeters)} · ${route.places.size - 2} stops")
                val saved = route.enteredOrderSeconds - route.totalSeconds
                if (saved > 30) {
                    Text(
                        "Saves ${formatDuration(saved)} and ${formatDistance(route.enteredOrderMeters - route.totalMeters)} vs. entered order",
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(route.source, style = MaterialTheme.typography.bodySmall)
                Text("Drive time excludes time spent at each stop.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    item { OpenInMapsButtons(route.places) }
    itemsIndexed(route.places) { i, place ->
        val label = when (i) {
            0 -> "S"
            route.places.lastIndex -> "E"
            else -> "$i"
        }
        StopRow(label, place, legSeconds = route.legSeconds.getOrNull(i - 1), legMeters = route.legMeters.getOrNull(i - 1), showNavigate = i > 0)
    }
}

@Composable
private fun OpenInMapsButtons(places: List<Place>) {
    val ctx = LocalContext.current
    val legs = remember(places) { MapsLinks.directionsLegs(places) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        legs.forEachIndexed { i, leg ->
            Button(onClick = { open(ctx, leg.url) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(
                    if (legs.size == 1) "Open full route in Google Maps"
                    else "Open in Maps — part ${i + 1}/${legs.size} (stops ${leg.fromIndex}–${leg.toIndex})"
                )
            }
        }
        if (legs.size > 1) {
            Text("Google Maps allows 9 waypoints per route, so it's split into parts.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StopRow(label: String, place: Place, legSeconds: Double?, legMeters: Double?, showNavigate: Boolean) {
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(32.dp)) {
            Box(contentAlignment = Alignment.Center) { Text(label, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(place.label)
            if (legSeconds != null && legMeters != null) {
                Text("+${formatDuration(legSeconds)} · ${formatDistance(legMeters)}", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (showNavigate) {
            TextButton(onClick = { open(ctx, MapsLinks.navigateUri(place), fallback = MapsLinks.destinationUrl(place)) }) {
                Text("Go")
            }
        }
    }
}

@Composable
private fun PasteDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    title: String = "Paste addresses",
    hint: String? = null,
    initial: String = "",
    confirmLabel: String = "Add",
) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    placeholder = { Text("One address per line") },
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(text) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier)
}

private fun open(ctx: Context, uri: String, fallback: String? = null) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        if (fallback != null) open(ctx, fallback)
        else Toast.makeText(ctx, "No maps app found", Toast.LENGTH_SHORT).show()
    }
}

private fun formatDuration(seconds: Double): String {
    val mins = Math.round(seconds / 60).toInt()
    return if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min"
}

private fun formatDistance(meters: Double): String =
    if (meters < 1000) "${meters.toInt()} m" else "%.1f km".format(meters / 1000)
