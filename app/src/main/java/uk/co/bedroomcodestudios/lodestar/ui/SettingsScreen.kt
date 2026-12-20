package uk.co.bedroomcodestudios.lodestar.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.util.Gpx

@Composable
fun SettingsScreen(onGame: () -> Unit) {
    val s by Store.settings.collectAsState()
    val ctx = LocalContext.current

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(Store.toJson().toString(2).toByteArray()) }
            ctx.toast("Backup saved")
        } catch (_: Exception) {
            ctx.toast("Couldn't save the backup")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (text.trimStart().startsWith("{")) {
                val (p, t) = Store.applyJson(JSONObject(text), replace = false)
                ctx.toast("Restored $p pins and $t trails (duplicates skipped)")
            } else {
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "import.gpx"
                val (p, t) = Gpx.read(text, name)
                Store.addImported(p, t)
                ctx.toast("Imported ${p.size} pins and ${t.size} trails")
            }
        } catch (_: Exception) {
            ctx.toast("That file couldn't be read")
        }
    }
    val gpxAllLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(Gpx.write(null, Store.pins.value).toByteArray()) }
            ctx.toast("Pins exported")
        } catch (_: Exception) {
            ctx.toast("Couldn't save the file")
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", fontSize = 26.sp, fontWeight = FontWeight.Bold)

        Section("Display")
        ToggleRow(Icons.Filled.Straighten, "Metric units", if (s.metric) "Metres and kilometres" else "Feet and miles", s.metric) { v -> Store.updateSettings { it.copy(metric = v) } }
        ToggleRow(Icons.Filled.DarkMode, "Night Mode", "All-red display that keeps your night vision", s.nightMode) { v -> Store.updateSettings { it.copy(nightMode = v) } }
        ToggleRow(Icons.Filled.Contrast, "AMOLED black", "Pure black background · saves battery", s.amoled) { v -> Store.updateSettings { it.copy(amoled = v) } }
        ToggleRow(Icons.Filled.LightMode, "Keep screen on", "While navigating or following a trail", s.keepScreenOn) { v -> Store.updateSettings { it.copy(keepScreenOn = v) } }
        ToggleRow(Icons.Filled.Vibration, "Haptics", "Buzz when you face the right way and when you arrive", s.haptics) { v -> Store.updateSettings { it.copy(haptics = v) } }

        Section("Play")
        ActionRow(Icons.Filled.SportsEsports, "Game Mode", "Guess a pin's direction and get scored · best ${s.gameBest}", onGame)

        Section("Your data")
        ActionRow(Icons.Filled.Upload, "Back up everything", "Save pins and trails to a file (e.g. Google Drive)") { exportLauncher.launch("lodestar-backup.json") }
        ActionRow(Icons.Filled.Download, "Restore or import", "A Lodestar backup, or a GPX file from another app or GPS device") { importLauncher.launch(arrayOf("*/*")) }
        ActionRow(Icons.Filled.IosShare, "Export pins as GPX", "Open them in other mapping apps") { gpxAllLauncher.launch("lodestar-pins.gpx") }

        Section("About")
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                LodestarMark(Modifier.size(36.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Lodestar 1.0", fontWeight = FontWeight.SemiBold)
                    Text("Bedroom Code Studios", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    Text(
                        "Runs on your phone's GPS and compass only. No account, no ads, no trackers, and nothing leaves your phone unless you share or back it up.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Surface(onClick = { onChange(!value) }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = value, onCheckedChange = onChange,
                colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
