package uk.co.bedroomcodestudios.lodestar.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.co.bedroomcodestudios.lodestar.data.Settings
import uk.co.bedroomcodestudios.lodestar.util.Geo

val Red = Color(0xFFE53935)
val Good = Color(0xFF43A047)
val Amber = Color(0xFFFFB300)

@Composable
fun LodestarTheme(s: Settings, content: @Composable () -> Unit) {
    val night = s.nightMode
    val bg = if (night || s.amoled) Color.Black else Color(0xFF121212)
    val surface = when {
        night -> Color(0xFF160505)
        s.amoled -> Color(0xFF0D0D0D)
        else -> Color(0xFF1E1E1E)
    }
    val surface2 = when {
        night -> Color(0xFF240808)
        s.amoled -> Color(0xFF1A1A1A)
        else -> Color(0xFF2A2A2A)
    }
    val text = if (night) Color(0xFFE04040) else Color(0xFFEDEDED)
    val dim = if (night) Color(0xFF9A2A2A) else Color(0xFFA0A0A0)
    val scheme = darkColorScheme(
        primary = Red,
        onPrimary = if (night) Color.Black else Color.White,
        secondary = Red,
        onSecondary = Color.White,
        tertiary = if (night) Red else Good,
        background = bg,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surface2,
        onSurfaceVariant = dim,
        surfaceContainer = surface,
        surfaceContainerLow = surface,
        surfaceContainerLowest = bg,
        surfaceContainerHigh = surface2,
        surfaceContainerHighest = surface2,
        outline = dim,
        outlineVariant = surface2,
        error = Color(0xFFFF6E6E)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

val PIN_ICONS: List<Pair<String, ImageVector>> = listOf(
    "pin" to Icons.Filled.Place,
    "car" to Icons.Filled.DirectionsCar,
    "hotel" to Icons.Filled.Hotel,
    "home" to Icons.Filled.Home,
    "food" to Icons.Filled.Restaurant,
    "cafe" to Icons.Filled.LocalCafe,
    "bar" to Icons.Filled.LocalBar,
    "shop" to Icons.Filled.ShoppingCart,
    "trail" to Icons.Filled.Hiking,
    "view" to Icons.Filled.Landscape,
    "beach" to Icons.Filled.BeachAccess,
    "terrain" to Icons.Filled.Terrain,
    "train" to Icons.Filled.Train,
    "plane" to Icons.Filled.Flight,
    "boat" to Icons.Filled.DirectionsBoat,
    "bus" to Icons.Filled.DirectionsBus,
    "parking" to Icons.Filled.LocalParking,
    "museum" to Icons.Filled.Museum,
    "photo" to Icons.Filled.CameraAlt,
    "atm" to Icons.Filled.LocalAtm,
    "hospital" to Icons.Filled.LocalHospital,
    "star" to Icons.Filled.Star,
    "flag" to Icons.Filled.Flag,
    "heart" to Icons.Filled.Favorite
)

fun pinIcon(key: String): ImageVector = PIN_ICONS.firstOrNull { it.first == key }?.second ?: Icons.Filled.Place

/** Bold chevron arrow pointing up, rotated by [angle] degrees clockwise. */
@Composable
fun DirectionArrow(angle: Float, modifier: Modifier, color: Color, stroke: Dp) {
    Canvas(modifier) {
        val c = center
        val l = size.minDimension * 0.38f
        val h = l * 0.55f
        rotate(angle, c) {
            val p = Path().apply {
                moveTo(c.x - h, c.y - l + h)
                lineTo(c.x, c.y - l)
                lineTo(c.x + h, c.y - l + h)
                moveTo(c.x, c.y - l)
                lineTo(c.x, c.y + l)
            }
            drawPath(p, color, style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The four-point star used as Lodestar's mark. */
@Composable
fun LodestarMark(modifier: Modifier, color: Color = Red) {
    Canvas(modifier) {
        val c = center
        val r = size.minDimension / 2
        val i = r * 0.22f
        val p = Path().apply {
            moveTo(c.x, c.y - r); lineTo(c.x + i, c.y - i); lineTo(c.x + r, c.y); lineTo(c.x + i, c.y + i)
            lineTo(c.x, c.y + r); lineTo(c.x - i, c.y + i); lineTo(c.x - r, c.y); lineTo(c.x - i, c.y - i); close()
        }
        drawPath(p, color)
    }
}

/** Animates an angle along the shortest way round, so 359° -> 1° doesn't spin backwards. */
@Composable
fun rememberSmoothAngle(target: Float): Float {
    val unwrapped = remember { mutableFloatStateOf(target) }
    LaunchedEffect(target) {
        val cur = unwrapped.floatValue
        unwrapped.floatValue = cur + Geo.wrap180(target - cur)
    }
    val a by animateFloatAsState(unwrapped.floatValue, spring(stiffness = Spring.StiffnessLow), label = "angle")
    return a
}

@Composable
fun Stat(label: String, value: String, unit: String = "", modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label.uppercase(), color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (unit.isNotEmpty()) Text(" $unit", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}

@Composable
fun GpsBadge(loc: Location?) {
    val now = System.currentTimeMillis()
    val (label, col) = when {
        loc == null -> "No GPS fix" to MaterialTheme.colorScheme.error
        now - loc.time > 30_000 -> "GPS: last fix ${(now - loc.time) / 60000} min ago" to Amber
        !loc.hasAccuracy() -> "GPS" to Good
        loc.accuracy <= 10 -> "GPS ±${loc.accuracy.toInt()} m" to Good
        loc.accuracy <= 30 -> "GPS ±${loc.accuracy.toInt()} m" to Amber
        else -> "GPS ±${loc.accuracy.toInt()} m" to MaterialTheme.colorScheme.error
    }
    Row(
        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(col))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.copyText(label: String, text: String) {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    toast("Copied")
}

fun Context.sharePlace(name: String, lat: Double, lon: Double) {
    val c = Geo.plainCoords(lat, lon)
    val text = "$name\n$c\nhttps://maps.google.com/?q=${c.replace(" ", "")}"
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share $name"))
}

fun Context.openInMaps(name: String, lat: Double, lon: Double) {
    val c = Geo.plainCoords(lat, lon).replace(" ", "")
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$c?q=$c(${Uri.encode(name)})")))
    } catch (_: Exception) {
        toast("No maps app found")
    }
}
