package uk.co.bedroomcodestudios.lodestar.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import uk.co.bedroomcodestudios.lodestar.Overlay
import uk.co.bedroomcodestudios.lodestar.TrailService
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.data.Trail
import uk.co.bedroomcodestudios.lodestar.util.Geo
import uk.co.bedroomcodestudios.lodestar.util.Gpx

private fun startRecording(ctx: Context) {
    Store.startRecording()
    ContextCompat.startForegroundService(ctx, Intent(ctx, TrailService::class.java))
}

@Composable
fun TrailsScreen(onNavigate: (Overlay) -> Unit) {
    val trails by Store.trails.collectAsState()
    val rec by Store.recording.collectAsState()
    val recStart by Store.recordingStart.collectAsState()
    val settings by Store.settings.collectAsState()
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var naming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Trail?>(null) }
    var deleting by remember { mutableStateOf<Trail?>(null) }
    var exporting by remember { mutableStateOf<Trail?>(null) }

    LaunchedEffect(rec != null) {
        while (rec != null) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startRecording(ctx) }
    val gpxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri ->
        val t = exporting
        if (uri != null && t != null) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(Gpx.write(t, emptyList()).toByteArray()) }
                ctx.toast("GPX saved")
            } catch (_: Exception) {
                ctx.toast("Couldn't save the file")
            }
        }
        exporting = null
    }

    fun begin() {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ctx.toast("Lodestar needs precise location to record a trail")
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else startRecording(ctx)
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Trails", fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        item {
            val pts = rec
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (pts == null) {
                        Text("Record a trail, then walk it back", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Lodestar drops breadcrumbs as you go — even with the screen off — so you can follow the way you actually came back.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { begin() }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.FiberManualRecord, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Start recording")
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                            Spacer(Modifier.width(8.dp))
                            Text("Recording", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            val (dv, du) = Geo.splitDistance(Geo.length(pts), settings.metric)
                            Stat("Distance", dv, du)
                            Stat("Time", Geo.formatDuration(((now - recStart) / 1000).toDouble()))
                            Stat("Points", pts.size.toString())
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { onNavigate(Overlay.TrailView("live")) }, modifier = Modifier.weight(1f)) { Text("View") }
                            Button(onClick = { naming = true }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Stop")
                            }
                        }
                    }
                }
            }
        }
        if (trails.isNotEmpty()) item {
            Text("Saved trails", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        items(trails, key = { it.id }) { t ->
            TrailRow(t, settings.metric,
                onOpen = { onNavigate(Overlay.TrailView(t.id)) },
                onRename = { renaming = t },
                onExport = {
                    exporting = t
                    gpxLauncher.launch(t.name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "trail" } + ".gpx")
                },
                onDelete = { deleting = t })
        }
    }

    if (naming) {
        var name by remember { mutableStateOf("Trail · " + Store.stamp(recStart)) }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Stop recording") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    naming = false
                    ctx.stopService(Intent(ctx, TrailService::class.java))
                    val saved = Store.finishRecording(name.trim().ifBlank { "Trail" })
                    ctx.toast(if (saved != null) "Trail saved" else "Too short to save")
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        naming = false
                        ctx.stopService(Intent(ctx, TrailService::class.java))
                        Store.finishRecording(null)
                    }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { naming = false }) { Text("Keep going") }
                }
            }
        )
    }
    renaming?.let { t ->
        var name by remember(t.id) { mutableStateOf(t.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename trail") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { Store.renameTrail(t.id, name.trim().ifBlank { t.name }); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
        )
    }
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${t.name}?") },
            text = { Text("This trail will be removed. This can't be undone.") },
            confirmButton = { TextButton(onClick = { Store.deleteTrail(t.id); deleting = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } }
        )
    }
}

@Composable
private fun TrailRow(t: Trail, metric: Boolean, onOpen: () -> Unit, onRename: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val (up, _) = remember(t.id, t.points.size) { Geo.climb(t.points) }
    val len = remember(t.id, t.points.size) { Geo.length(t.points) }
    Surface(onClick = onOpen, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Timeline, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${Geo.formatDistance(len, metric)} · ▲ ${Geo.formatAlt(up, metric)} · ${Geo.formatDuration(Geo.duration(t).toDouble())}",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Trail options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Export GPX") }, onClick = { menu = false; onExport() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}
