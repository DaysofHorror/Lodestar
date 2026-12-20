package uk.co.bedroomcodestudios.lodestar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.co.bedroomcodestudios.lodestar.Heading
import uk.co.bedroomcodestudios.lodestar.LocationTracker
import uk.co.bedroomcodestudios.lodestar.Overlay
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.util.Geo
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun NavigateScreen(t: Overlay.Nav, onClose: () -> Unit) {
    val loc by LocationTracker.location.collectAsState()
    val heading by Heading.heading.collectAsState()
    val compassAcc by Heading.accuracy.collectAsState()
    val settings by Store.settings.collectAsState()
    val ctx = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    DisposableEffect(settings.keepScreenOn) {
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    val here = loc
    var speed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(here) {
        if (here != null && here.hasSpeed()) speed = speed * 0.7f + here.speed * 0.3f
    }

    val dist = here?.let { Geo.distance(it.latitude, it.longitude, t.lat, t.lon) }
    val bearing = here?.let { Geo.bearing(it.latitude, it.longitude, t.lat, t.lon) }
    val rel = bearing?.let { Geo.wrap180(it - heading).toFloat() } ?: 0f
    val shown = rememberSmoothAngle(rel)
    val acc = here?.accuracy ?: 999f
    val arrived = dist != null && dist <= max(12.0, acc.toDouble())
    val aligned = bearing != null && abs(rel) < 10f && !arrived

    LaunchedEffect(aligned) { if (aligned && settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    var viewing by remember { mutableStateOf(false) }
    if (viewing && t.photo.isNotBlank()) PhotoViewer(t.photo) { viewing = false }
    LaunchedEffect(arrived) { if (arrived && settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (t.photo.isNotBlank()) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { viewing = true }) {
                    PinPhoto(t.photo, 200, Modifier.fillMaxSize())
                }
            } else Icon(pinIcon(t.icon), null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(t.name, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Stop navigating") }
        }

        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val moving = speed > 0.4f && dist != null && !arrived
            val secs = if (moving) dist!! / speed else 0.0
            Stat("ETA", if (moving) Geo.formatDuration(secs) else "—")
            Stat("Arrive", if (moving) LocalTime.now().plusSeconds(secs.toLong()).format(DateTimeFormatter.ofPattern("HH:mm")) else "—")
            val (sv, su) = Geo.formatSpeed(speed, settings.metric)
            Stat("Speed", if (speed > 0.2f) sv else "0", su)
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                here == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(14.dp))
                    Text("Finding your position…")
                    Text("Step outside or near a window for the quickest fix.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                arrived -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (t.photo.isNotBlank()) {
                        Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(18.dp)).clickable { viewing = true }) {
                            PinPhoto(t.photo, 1000, Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.height(14.dp))
                    } else Icon(Icons.Filled.Flag, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(110.dp))
                    Text("You're here", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("Within GPS accuracy of ${t.name}", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                else -> DirectionArrow(
                    shown, Modifier.fillMaxSize(0.9f),
                    if (aligned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    26.dp
                )
            }
        }

        if (dist != null && !arrived) {
            val (num, unit) = Geo.splitDistance(dist, settings.metric)
            Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom) {
                Text(num, fontSize = 64.sp, fontWeight = FontWeight.Bold)
                Text(" $unit", fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
            }
            Text(
                when {
                    abs(rel) < 10 -> "straight ahead"
                    rel < 0 -> "turn left ${abs(rel).roundToInt()}°"
                    else -> "turn right ${rel.roundToInt()}°"
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 17.sp
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            GpsBadge(here)
            if (bearing != null) Text("Bearing ${bearing.roundToInt()}° ${Geo.cardinal(bearing)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (t.alt != null && here != null && here.hasAltitude()) {
                val diff = t.alt - here.altitude
                Text(
                    (if (diff >= 0) "▲ " else "▼ ") + Geo.formatAlt(abs(diff), settings.metric),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (compassAcc <= 1) {
            Text(
                "Compass needs calibrating — wave the phone in a figure-of-eight.",
                color = Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { ctx.openInMaps(t.name, t.lat, t.lon) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Map, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Open in Maps")
            }
            OutlinedButton(onClick = { ctx.sharePlace(t.name, t.lat, t.lon) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Share")
            }
        }
    }
}
