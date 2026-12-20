package uk.co.bedroomcodestudios.lodestar.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.co.bedroomcodestudios.lodestar.Heading
import uk.co.bedroomcodestudios.lodestar.LocationTracker
import uk.co.bedroomcodestudios.lodestar.Overlay
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.data.TrackPoint
import uk.co.bedroomcodestudios.lodestar.util.Geo
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

private val Blue = Color(0xFF29B6F6)

/** Where to walk next when following a recorded trail. */
private data class Guide(val target: TrackPoint, val remaining: Double, val offTrail: Double)

private fun guide(pts: List<TrackPoint>, lat: Double, lon: Double, toStart: Boolean): Guide? {
    if (pts.size < 2) return null
    var best = 0
    var bestD = Double.MAX_VALUE
    pts.forEachIndexed { i, p ->
        val d = Geo.distance(lat, lon, p.lat, p.lon)
        if (d < bestD) { bestD = d; best = i }
    }
    val dir = if (toStart) -1 else 1
    var j = best
    var ahead = 0.0
    while (j + dir in pts.indices && ahead < 25.0) {
        ahead += Geo.distance(pts[j], pts[j + dir]); j += dir
    }
    var rem = bestD
    var k = best
    while (k + dir in pts.indices) {
        rem += Geo.distance(pts[k], pts[k + dir]); k += dir
    }
    return Guide(pts[j], rem, bestD)
}

@Composable
fun TrailViewScreen(id: String, onClose: () -> Unit, onNavigate: (Overlay) -> Unit) {
    val trails by Store.trails.collectAsState()
    val rec by Store.recording.collectAsState()
    val loc by LocationTracker.location.collectAsState()
    val heading by Heading.heading.collectAsState()
    val pins by Store.pins.collectAsState()
    val settings by Store.settings.collectAsState()
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = settings.keepScreenOn; onDispose { view.keepScreenOn = false } }

    val trail = trails.firstOrNull { it.id == id }
    val pts: List<TrackPoint> = if (id == "live") rec ?: emptyList() else trail?.points ?: emptyList()
    val name = if (id == "live") "Live trail" else trail?.name ?: "Trail"
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var toStart by remember { mutableStateOf(true) }
    val here = loc
    val primary = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val paint = remember { Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
        }
        val len = Geo.length(pts)
        val (up, down) = Geo.climb(pts)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val (dv, du) = Geo.splitDistance(len, settings.metric)
            Stat("Distance", dv, du)
            Stat("Climb", Geo.formatAlt(up, settings.metric))
            Stat("Descent", Geo.formatAlt(down, settings.metric))
            if (pts.size >= 2) Stat("Time", Geo.formatDuration((pts.last().time - pts.first().time) / 1000.0))
        }
        ElevationChart(pts, settings.metric)

        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            if (pts.isEmpty()) {
                Text("Waiting for the first breadcrumb…", Modifier.align(Alignment.Center), color = dim)
            } else {
                val lat0 = pts.sumOf { it.lat } / pts.size
                val kx = cos(Math.toRadians(lat0)) * 111320.0
                val ky = 110540.0
                val xs = pts.map { it.lon * kx }
                val ys = pts.map { it.lat * ky }
                val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
                val cx = (minX + maxX) / 2; val cy = (minY + maxY) / 2
                val span = max(max(maxX - minX, maxY - minY), 60.0)

                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTransformGestures { _, p, z, _ ->
                            scale = (scale * z).coerceIn(0.2f, 60f)
                            pan += p
                        }
                    }
                ) {
                    val fit = (size.minDimension * 0.82f / span).toFloat() * scale
                    fun proj(lat: Double, lon: Double) = Offset(
                        size.width / 2 + ((lon * kx - cx) * fit).toFloat() + pan.x,
                        size.height / 2 - ((lat * ky - cy) * fit).toFloat() + pan.y
                    )
                    // pins near the trail
                    paint.textSize = 12.sp.toPx()
                    paint.color = dim.toArgb()
                    pins.forEach { p ->
                        val o = proj(p.lat, p.lon)
                        if (o.x in -50f..size.width + 50f && o.y in -50f..size.height + 50f) {
                            drawCircle(dim, 5.dp.toPx(), o)
                            drawContext.canvas.nativeCanvas.drawText(p.name, o.x, o.y - 9.dp.toPx(), paint)
                        }
                    }
                    val path = Path()
                    pts.forEachIndexed { i, p ->
                        val o = proj(p.lat, p.lon)
                        if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                    }
                    drawPath(path, primary, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(Good, 8.dp.toPx(), proj(pts.first().lat, pts.first().lon))
                    drawCircle(Color.White, 8.dp.toPx(), proj(pts.last().lat, pts.last().lon))
                    drawCircle(primary, 5.dp.toPx(), proj(pts.last().lat, pts.last().lon))
                    if (here != null) {
                        val o = proj(here.latitude, here.longitude)
                        val cone = 40.dp.toPx()
                        drawArc(
                            Blue.copy(alpha = 0.35f), heading - 90f - 25f, 50f, true,
                            topLeft = Offset(o.x - cone, o.y - cone), size = Size(cone * 2, cone * 2)
                        )
                        drawCircle(Color.White, 9.dp.toPx(), o)
                        drawCircle(Blue, 6.5.dp.toPx(), o)
                    }
                    // scale bar
                    val target = 90.dp.toPx() / fit // metres in 90dp
                    val nice = listOf(5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0)
                        .lastOrNull { it <= target } ?: 5.0
                    val w = (nice * fit).toFloat()
                    val y0 = size.height - 18.dp.toPx()
                    val x0 = 16.dp.toPx()
                    drawLine(onSurface, Offset(x0, y0), Offset(x0 + w, y0), 2.dp.toPx())
                    drawLine(onSurface, Offset(x0, y0 - 5.dp.toPx()), Offset(x0, y0), 2.dp.toPx())
                    drawLine(onSurface, Offset(x0 + w, y0 - 5.dp.toPx()), Offset(x0 + w, y0), 2.dp.toPx())
                    paint.color = onSurface.toArgb()
                    paint.textAlign = Paint.Align.LEFT
                    drawContext.canvas.nativeCanvas.drawText(Geo.formatDistance(nice, settings.metric), x0, y0 - 9.dp.toPx(), paint)
                    paint.textAlign = Paint.Align.CENTER
                }
                Column(Modifier.align(Alignment.BottomEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallFloatingActionButton(onClick = { scale = (scale * 1.6f).coerceAtMost(60f) }, containerColor = MaterialTheme.colorScheme.surfaceVariant) { Icon(Icons.Filled.ZoomIn, "Zoom in") }
                    SmallFloatingActionButton(onClick = { scale = (scale / 1.6f).coerceAtLeast(0.2f) }, containerColor = MaterialTheme.colorScheme.surfaceVariant) { Icon(Icons.Filled.ZoomOut, "Zoom out") }
                    SmallFloatingActionButton(onClick = { scale = 1f; pan = Offset.Zero }, containerColor = MaterialTheme.colorScheme.surfaceVariant) { Icon(Icons.Filled.CenterFocusStrong, "Fit trail") }
                }
            }
        }

        // follow-the-trail panel
        if (here != null && pts.size >= 2) {
            val g = guide(pts, here.latitude, here.longitude, toStart)
            if (g != null) {
                val b = Geo.bearing(here.latitude, here.longitude, g.target.lat, g.target.lon)
                val rel = Geo.wrap180(b - heading).toFloat()
                val shown = rememberSmoothAngle(rel)
                val nextD = Geo.distance(here.latitude, here.longitude, g.target.lat, g.target.lon)
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DirectionArrow(shown, Modifier.size(64.dp), primary, 7.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (g.remaining < 15) (if (toStart) "Back at the start" else "At the end")
                                    else "${Geo.formatDistance(g.remaining, settings.metric)} to ${if (toStart) "start" else "end"} along the trail",
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    if (g.offTrail > 40) "You're ${Geo.formatDistance(g.offTrail, settings.metric)} off the trail — follow the arrow back to it"
                                    else "Next breadcrumb ${Geo.formatDistance(nextD, settings.metric)} · ${if (abs(rel) < 12) "ahead" else if (rel < 0) "bear left" else "bear right"}",
                                    fontSize = 13.sp, color = if (g.offTrail > 40) Amber else dim
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { toStart = !toStart }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.SwapVert, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                                Text(if (toStart) "To end instead" else "To start instead")
                            }
                            val end = if (toStart) pts.first() else pts.last()
                            OutlinedButton(onClick = {
                                onNavigate(Overlay.Nav(if (toStart) "Start of $name" else "End of $name", end.lat, end.lon, end.alt, "flag"))
                            }, modifier = Modifier.weight(1f)) { Text("Straight line") }
                        }
                    }
                }
            }
        }
    }
}

@Suppress("unused")
private fun Double.sq() = this.pow(2)

/** Height along the trail: distance across, altitude up. Smoothed so GPS jitter doesn't look like hills. */
@Composable
private fun ElevationChart(pts: List<TrackPoint>, metric: Boolean) {
    val series = remember(pts.size, pts.lastOrNull()) {
        val raw = ArrayList<Pair<Double, Double>>()
        var d = 0.0
        for (i in pts.indices) {
            if (i > 0) d += Geo.distance(pts[i - 1], pts[i])
            pts[i].alt?.let { raw += d to it }
        }
        // 5-point moving average
        raw.mapIndexed { i, (x, _) ->
            val from = (i - 2).coerceAtLeast(0)
            val to = (i + 2).coerceAtMost(raw.size - 1)
            var sum = 0.0
            for (k in from..to) sum += raw[k].second
            x to sum / (to - from + 1)
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val paint = remember { Paint().apply { isAntiAlias = true } }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(118.dp)
    ) {
        if (series.size < 2 || series.last().first < 1.0) {
            Box(contentAlignment = Alignment.Center) {
                Text("Elevation chart appears once there's height data", fontSize = 13.sp, color = dim)
            }
            return@Surface
        }
        val minA = series.minOf { it.second }
        val maxA = series.maxOf { it.second }
        val total = series.last().first
        Canvas(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
            val labelW = 52.dp.toPx()
            val left = labelW
            val w = size.width - left
            val top = 4.dp.toPx()
            val bottom = size.height - 14.dp.toPx()
            val h = bottom - top
            // keep flat walks looking flat: at least 20 m of vertical range
            val range = max(maxA - minA, 20.0)
            val base = minA - (range - (maxA - minA)) / 2
            fun x(d: Double) = left + (d / total * w).toFloat()
            fun y(a: Double) = bottom - ((a - base) / range * h).toFloat()

            val line = Path()
            val fill = Path()
            series.forEachIndexed { i, (d, a) ->
                if (i == 0) { line.moveTo(x(d), y(a)); fill.moveTo(x(d), bottom); fill.lineTo(x(d), y(a)) }
                else { line.lineTo(x(d), y(a)); fill.lineTo(x(d), y(a)) }
            }
            fill.lineTo(x(series.last().first), bottom)
            fill.close()
            drawPath(fill, primary.copy(alpha = 0.22f))
            drawPath(line, primary, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(dim.copy(alpha = 0.4f), Offset(left, bottom), Offset(size.width, bottom), 1.dp.toPx())

            paint.textSize = 11.sp.toPx()
            paint.color = dim.toArgb()
            paint.textAlign = Paint.Align.LEFT
            val nc = drawContext.canvas.nativeCanvas
            nc.drawText(Geo.formatAlt(maxA, metric), 0f, y(maxA) + 4.dp.toPx(), paint)
            nc.drawText(Geo.formatAlt(minA, metric), 0f, y(minA), paint)
            nc.drawText("0", left, size.height, paint)
            paint.textAlign = Paint.Align.RIGHT
            nc.drawText(Geo.formatDistance(total, metric), size.width, size.height, paint)
        }
    }
}
