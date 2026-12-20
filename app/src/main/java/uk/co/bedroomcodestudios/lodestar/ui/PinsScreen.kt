package uk.co.bedroomcodestudios.lodestar.ui

import android.location.Location
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.co.bedroomcodestudios.lodestar.Heading
import uk.co.bedroomcodestudios.lodestar.LocationTracker
import uk.co.bedroomcodestudios.lodestar.Overlay
import uk.co.bedroomcodestudios.lodestar.ProximityService
import uk.co.bedroomcodestudios.lodestar.data.Pin
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.util.Geo
import uk.co.bedroomcodestudios.lodestar.util.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun PinsScreen(onNavigate: (Overlay) -> Unit) {
    val pins by Store.pins.collectAsState()
    val settings by Store.settings.collectAsState()
    val loc by LocationTracker.location.collectAsState()
    val heading by Heading.heading.collectAsState()
    val incoming by Store.incoming.collectAsState()
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<Pin?>(null) }
    var showCoords by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    val groups = remember(pins) { pins.map { it.group }.filter { it.isNotBlank() }.distinct().sorted() }

    LaunchedEffect(incoming) {
        val text = incoming ?: return@LaunchedEffect
        Store.incoming.value = null
        val c = Geo.parseCoords(text)
        if (c == null) ctx.toast("No coordinates found in what was shared")
        else editing = Store.newPin(c.first, c.second, null, null, Geo.parseLabel(text) ?: "Shared place")
    }

    val here = loc
    val filtered = pins.filter { query.isBlank() || it.name.contains(query, true) || it.group.contains(query, true) || it.note.contains(query, true) }
    val grouped = filtered.groupBy { it.group.ifBlank { "Ungrouped" } }
        .toSortedMap(compareBy<String> { it == "Ungrouped" }.thenBy { it.lowercase() })

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                    LodestarMark(Modifier.size(26.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Lodestar", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    GpsBadge(here)
                }
            }
            if (pins.size > 5) item {
                OutlinedTextField(
                    query, { query = it }, singleLine = true,
                    placeholder = { Text("Search pins") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (pins.isEmpty()) item { EmptyPins() }
            grouped.forEach { (g, list) ->
                val open = g !in collapsed
                if (grouped.size > 1 || g != "Ungrouped") item(key = "group:$g") {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { collapsed = if (open) collapsed + g else collapsed - g }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(8.dp))
                        Text(g, fontWeight = FontWeight.SemiBold)
                        Text("  ·  ${list.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Icon(
                            if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (open) {
                    val sorted = list.sortedWith(
                        compareByDescending<Pin> { it.favorite }
                            .thenBy { p -> if (here == null) 0.0 else Geo.pinDistance(p, here.latitude, here.longitude) }
                    )
                    items(sorted, key = { it.id }) { p ->
                        PinRow(p, here, heading, settings.metric,
                            onClick = { onNavigate(Overlay.Nav(p.name, p.lat, p.lon, p.alt, p.icon, p.photo)) },
                            onMore = { editing = p })
                    }
                }
            }
        }

        Column(
            Modifier.align(Alignment.BottomEnd).padding(20.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { showCoords = true },
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) { Icon(Icons.Filled.EditLocation, "Add by coordinates") }
            FloatingActionButton(
                onClick = {
                    val l = here
                    if (l == null) ctx.toast("Waiting for a GPS fix…")
                    else editing = Store.newPin(
                        l.latitude, l.longitude,
                        if (l.hasAltitude()) l.altitude else null,
                        if (l.hasAccuracy()) l.accuracy else null,
                        "Pin ${pins.size + 1}"
                    )
                },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(72.dp)
            ) { Icon(Icons.Filled.AddLocation, "Drop a pin here", Modifier.size(34.dp)) }
        }
    }

    editing?.let { p ->
        PinEditDialog(
            pin = p,
            isNew = pins.none { it.id == p.id },
            groups = groups,
            onDismiss = { editing = null },
            onSave = {
                Store.upsertPin(it); editing = null
                if (Store.settings.value.alertsOn) ProximityService.start(ctx)
            },
            onDelete = { Photos.delete(ctx, p.photo); Store.deletePin(p.id); editing = null; ctx.toast("Pin deleted") }
        )
    }
    if (showCoords) CoordsDialog(
        onDismiss = { showCoords = false },
        onFound = { lat, lon, label ->
            showCoords = false
            editing = Store.newPin(lat, lon, null, null, label ?: "Pin ${pins.size + 1}")
        }
    )
}

@Composable
private fun EmptyPins() {
    Column(
        Modifier.fillMaxWidth().padding(top = 60.dp, start = 20.dp, end = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LodestarMark(Modifier.size(64.dp))
        Spacer(Modifier.height(18.dp))
        Text("Drop your first pin", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Tap the red button to save where you're standing — your hotel, the car, the beach. " +
                "Lodestar points you back with no signal, no data and no roaming charges.",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Tip: in Google Maps, long-press a place and copy its coordinates, then use the small button above to add it.",
            textAlign = TextAlign.Center, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun PinRow(p: Pin, here: Location?, heading: Float, metric: Boolean, onClick: () -> Unit, onMore: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(pinIcon(p.icon), null, tint = MaterialTheme.colorScheme.onSurface)
                if (p.photo.isNotBlank()) PinPhoto(p.photo, 160, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (p.alert) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.NotificationsActive, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                    }
                    if (p.favorite) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.Star, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    }
                }
                val sub = buildList {
                    p.alt?.let { add(Geo.formatAlt(it, metric)) }
                    if (p.note.isNotBlank()) add(p.note)
                }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (here != null) {
                val d = Geo.pinDistance(p, here.latitude, here.longitude)
                val b = Geo.bearing(here.latitude, here.longitude, p.lat, p.lon)
                DirectionArrow((b - heading).toFloat(), Modifier.size(22.dp), MaterialTheme.colorScheme.primary, 2.5.dp)
                Spacer(Modifier.width(4.dp))
                Text(Geo.formatDistance(d, metric), fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = onMore) { Icon(Icons.Filled.MoreVert, "Edit ${p.name}") }
        }
    }
}

@Composable
fun PinEditDialog(pin: Pin, isNew: Boolean, groups: List<String>, onDismiss: () -> Unit, onSave: (Pin) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(pin.name) }
    var group by remember { mutableStateOf(pin.group) }
    var icon by remember { mutableStateOf(pin.icon) }
    var fav by remember { mutableStateOf(pin.favorite) }
    var note by remember { mutableStateOf(pin.note) }
    var photo by remember { mutableStateOf(pin.photo) }
    var alert by remember { mutableStateOf(pin.alert) }
    var created by remember { mutableStateOf(listOf<String>()) }
    var shotUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Store.settings.collectAsState()

    fun take(src: Uri) {
        busy = true
        scope.launch {
            val name = withContext(Dispatchers.IO) { Photos.save(ctx, src, pin.id) }
            busy = false
            if (name == null) ctx.toast("That picture couldn't be saved")
            else { created = created + name; photo = name }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = shotUri
        if (ok && u != null) take(u)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) take(uri)
    }
    // Photos taken in this dialog but not kept are tidied away.
    val cancel = {
        created.filter { it != pin.photo }.forEach { Photos.delete(ctx, it) }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(if (isNew) "Save pin" else "Edit pin") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (photo.isNotBlank()) {
                    Box(
                        Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant).clickable { viewing = true }
                    ) { PinPhoto(photo, 900, Modifier.fillMaxSize()) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = !busy, onClick = {
                        try {
                            val u = Photos.cameraTarget(ctx)
                            shotUri = u
                            camera.launch(u)
                        } catch (_: Exception) {
                            ctx.toast("Couldn't open the camera")
                        }
                    }) { Icon(Icons.Filled.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(if (photo.isBlank()) "Take photo" else "Retake") }
                    TextButton(enabled = !busy, onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Gallery") }
                    if (photo.isNotBlank()) TextButton(enabled = !busy, onClick = { photo = "" }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(group, { group = it }, label = { Text("Group (e.g. Barcelona trip)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (groups.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groups.forEach { g ->
                            FilterChip(selected = group == g, onClick = { group = if (group == g) "" else g }, label = { Text(g) })
                        }
                    }
                }
                Text("Icon", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PIN_ICONS.chunked(6).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { (k, v) ->
                            val sel = k == icon
                            Box(
                                Modifier.size(38.dp).clip(CircleShape)
                                    .background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { icon = k },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(v, k, tint = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(fav, { fav = it })
                    Text("Favourite — show at the top")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(alert, { alert = it })
                    Column {
                        Text("Alert me when I'm near")
                        Text(
                            if (settings.alertsOn) "Buzzes within ${Geo.formatDistance(settings.alertRadius.toDouble(), settings.metric)}"
                            else "Turn on Proximity alerts in Settings",
                            fontSize = 12.sp, color = if (settings.alertsOn) MaterialTheme.colorScheme.onSurfaceVariant else Amber
                        )
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Note (room number, parking level…)") }, modifier = Modifier.fillMaxWidth())
                Text(Geo.formatCoords(pin.lat, pin.lon), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                pin.accuracy?.let {
                    Text("Saved with GPS accuracy ±${it.roundToInt()} m", fontSize = 13.sp, color = if (it <= 15) Good else Amber)
                }
                if (!isNew) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { ctx.sharePlace(name, pin.lat, pin.lon) }) {
                            Icon(Icons.Filled.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Share")
                        }
                        TextButton(onClick = { ctx.openInMaps(name, pin.lat, pin.lon) }) {
                            Icon(Icons.Filled.Map, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Maps")
                        }
                        TextButton(onClick = { ctx.copyText(name, Geo.plainCoords(pin.lat, pin.lon)) }) {
                            Icon(Icons.Filled.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Copy")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                (created + pin.photo).filter { it.isNotBlank() && it != photo }.distinct().forEach { Photos.delete(ctx, it) }
                onSave(pin.copy(name = name.trim().ifBlank { "Pin" }, group = group.trim(), icon = icon, favorite = fav, note = note.trim(), photo = photo, alert = alert))
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = cancel) { Text("Cancel") }
            }
        }
    )
    if (viewing && photo.isNotBlank()) PhotoViewer(photo) { viewing = false }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${pin.name}?") },
            text = { Text("This pin will be removed. This can't be undone.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; created.forEach { Photos.delete(ctx, it) }; onDelete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } }
        )
    }
}

@Composable
fun CoordsDialog(onDismiss: () -> Unit, onFound: (Double, Double, String?) -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a place") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paste coordinates or a maps link with coordinates in it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    text, { text = it; error = false },
                    placeholder = { Text("41.40338, 2.17403") },
                    isError = error, modifier = Modifier.fillMaxWidth()
                )
                if (error) Text("Couldn't find coordinates in that.", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val c = Geo.parseCoords(text)
                if (c == null) error = true else onFound(c.first, c.second, Geo.parseLabel(text))
            }) { Text("Next") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
