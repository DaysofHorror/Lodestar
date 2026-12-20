package uk.co.bedroomcodestudios.lodestar.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.co.bedroomcodestudios.lodestar.Heading
import uk.co.bedroomcodestudios.lodestar.LocationTracker
import uk.co.bedroomcodestudios.lodestar.Overlay
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.util.Geo
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CompassScreen(onNavigate: (Overlay) -> Unit) {
    val heading by Heading.heading.collectAsState()
    val compassAcc by Heading.accuracy.collectAsState()
    val hasCompass by Heading.available.collectAsState()
    val loc by LocationTracker.location.collectAsState()
    val pins by Store.pins.collectAsState()
    val settings by Store.settings.collectAsState()
    val ctx = LocalContext.current
    var lock by rememberSaveable { mutableStateOf<Float?>(null) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val smooth = rememberSmoothAngle(heading)
    val here = loc
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val paint = remember { Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Compass", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            GpsBadge(here)
        }

        val selected = pins.firstOrNull { it.id == selectedId }
        Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
            if (selected != null && here != null) {
                val d = Geo.pinDistance(selected, here.latitude, here.longitude)
                val b = Geo.bearing(here.latitude, here.longitude, selected.lat, selected.lon)
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(pinIcon(selected.icon), null)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(selected.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${Geo.formatDistance(d, settings.metric)} · ${b.roundToInt()}°", fontSize = 13.sp, color = dim)
                        }
                        TextButton(onClick = { onNavigate(Overlay.Nav(selected.name, selected.lat, selected.lon, selected.alt, selected.icon, selected.photo)) }) { Text("Go") }
                    }
                }
            } else if (pins.isNotEmpty() && here != null) {
                Text("Your pins sit around the dial at their true bearing. Tap one.", fontSize = 13.sp, color = dim)
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val ringR = maxWidth / 2 - 22.dp
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val r = size.minDimension / 2 - 48.dp.toPx()
                fun pt(deg: Float, rad: Float): Offset {
                    val a = Math.toRadians((deg - smooth).toDouble())
                    return Offset(c.x + rad * sin(a).toFloat(), c.y - rad * cos(a).toFloat())
                }
                for (d in 0 until 360 step 2) {
                    val major = d % 30 == 0
                    val mid = d % 10 == 0
                    val len = when { major -> 16.dp.toPx(); mid -> 10.dp.toPx(); else -> 5.dp.toPx() }
                    val col = when { d == 0 -> primary; major -> onSurface; mid -> onSurface.copy(alpha = 0.7f); else -> dim.copy(alpha = 0.6f) }
                    drawLine(col, pt(d.toFloat(), r), pt(d.toFloat(), r - len), strokeWidth = if (major) 2.5.dp.toPx() else 1.2.dp.toPx(), cap = StrokeCap.Round)
                }
                // degree numbers & cardinal letters, kept upright
                val labels = mapOf(0 to "N", 90 to "E", 180 to "S", 270 to "W")
                for (d in 0 until 360 step 30) {
                    val lab = labels[d]
                    val p = pt(d.toFloat(), r - (if (lab != null) 36.dp.toPx() else 32.dp.toPx()))
                    paint.textSize = if (lab != null) 20.sp.toPx() else 13.sp.toPx()
                    paint.isFakeBoldText = lab != null
                    paint.color = (if (d == 0) primary else if (lab != null) onSurface else dim).toArgb()
                    drawContext.canvas.nativeCanvas.drawText(lab ?: d.toString(), p.x, p.y + paint.textSize / 3, paint)
                }
                // lubber line (where the phone points)
                val tri = Path().apply {
                    moveTo(c.x, c.y - r - 14.dp.toPx())
                    lineTo(c.x - 9.dp.toPx(), c.y - r - 30.dp.toPx())
                    lineTo(c.x + 9.dp.toPx(), c.y - r - 30.dp.toPx())
                    close()
                }
                drawPath(tri, primary)
                // bearing lock arc
                lock?.let { lk ->
                    val delta = Geo.wrap180(lk - smooth)
                    drawArc(
                        primary.copy(alpha = 0.55f), -90f, delta, false,
                        topLeft = Offset(c.x - r - 6.dp.toPx(), c.y - r - 6.dp.toPx()),
                        size = Size((r + 6.dp.toPx()) * 2, (r + 6.dp.toPx()) * 2),
                        style = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawCircle(primary, 6.dp.toPx(), pt(lk, r + 6.dp.toPx()))
                }
            }

            // pins around the ring
            if (here != null) {
                pins.forEach { p ->
                    val b = Geo.bearing(here.latitude, here.longitude, p.lat, p.lon)
                    val a = Math.toRadians(b - smooth)
                    val sel = p.id == selectedId
                    Box(
                        Modifier.align(Alignment.Center)
                            .offset(x = ringR * sin(a).toFloat(), y = -ringR * cos(a).toFloat())
                            .size(if (sel) 34.dp else 28.dp)
                            .clip(CircleShape)
                            .background(if (sel) primary else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { selectedId = if (sel) null else p.id },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(pinIcon(p.icon), p.name, Modifier.size(16.dp), tint = if (sel) MaterialTheme.colorScheme.onPrimary else onSurface)
                    }
                }
            }

            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                val lk = lock
                if (lk != null) {
                    val delta = Geo.wrap180(lk - heading)
                    Text("Δ ${abs(delta).roundToInt()}°", fontSize = 52.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when { abs(delta) < 3 -> "ON BEARING"; delta < 0 -> "TURN LEFT"; else -> "TURN RIGHT" },
                        letterSpacing = 2.sp, color = if (abs(delta) < 3) Good else dim, fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text("${heading.roundToInt() % 360}°", fontSize = 58.sp, fontWeight = FontWeight.Bold)
                    Text(Geo.cardinal(heading.toDouble()), letterSpacing = 2.sp, color = dim, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (!hasCompass) Text("This phone has no compass sensor — the arrow can't turn with you.", color = MaterialTheme.colorScheme.error)
        else if (compassAcc <= 1) Text("Compass needs calibrating — wave the phone in a figure-of-eight.", color = Amber, fontSize = 13.sp)

        Spacer(Modifier.height(6.dp))
        val lk = lock
        if (lk == null) {
            OutlinedButton(onClick = { lock = heading }) {
                Icon(Icons.Filled.LockOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Lock bearing")
            }
        } else {
            Button(onClick = { lock = null }, colors = ButtonDefaults.buttonColors(containerColor = primary)) {
                Icon(Icons.Filled.Lock, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("${lk.roundToInt()}° · Release")
            }
        }

        Spacer(Modifier.height(16.dp))
        if (here != null) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clickable { ctx.copyText("Coordinates", Geo.plainCoords(here.latitude, here.longitude)) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.MyLocation, null, tint = primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Geo.formatCoords(here.latitude, here.longitude), fontWeight = FontWeight.Medium)
                            val altText = if (here.hasAltitude()) "Elevation ${Geo.formatAlt(here.altitude, settings.metric)} · " else ""
                            Text("${altText}tap to copy", fontSize = 12.sp, color = dim)
                        }
                        Icon(Icons.Filled.ContentCopy, null, tint = dim, modifier = Modifier.size(18.dp))
                    }
                    SunRow(here.latitude, here.longitude)
                }
            }
        }
    }
}

@Composable
private fun SunRow(lat: Double, lon: Double) {
    val zone = ZoneId.systemDefault()
    val sun = remember((lat * 10).roundToInt(), (lon * 10).roundToInt(), LocalDate.now()) {
        Geo.sunTimes(lat, lon, LocalDate.now(zone), zone)
    }
    val fmt = DateTimeFormatter.ofPattern("HH:mm")
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.WbSunny, null, tint = Amber, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        if (sun.note != null) {
            Text(sun.note)
        } else {
            val rise = sun.rise!!
            val set = sun.set!!
            Column(Modifier.weight(1f)) {
                Text("Sunrise ${rise.format(fmt)}  ·  Sunset ${set.format(fmt)}", fontWeight = FontWeight.Medium)
                val now = ZonedDateTime.now(zone)
                val left = when {
                    now.isBefore(rise) -> "Sun up in " + Geo.formatDuration(Duration.between(now, rise).seconds.toDouble())
                    now.isBefore(set) -> Geo.formatDuration(Duration.between(now, set).seconds.toDouble()) + " of daylight left"
                    else -> "Sun has set"
                }
                Text(left, fontSize = 12.sp, color = dim)
            }
        }
    }
}
