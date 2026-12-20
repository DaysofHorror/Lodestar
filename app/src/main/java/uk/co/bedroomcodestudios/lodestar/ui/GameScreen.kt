package uk.co.bedroomcodestudios.lodestar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.co.bedroomcodestudios.lodestar.Heading
import uk.co.bedroomcodestudios.lodestar.LocationTracker
import uk.co.bedroomcodestudios.lodestar.data.Pin
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.util.Geo
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private const val ROUNDS = 5

/** Game Mode: face where you think a pin is, lock in, get scored on how close you were. */
@Composable
fun GameScreen(onClose: () -> Unit) {
    val pins by Store.pins.collectAsState()
    val loc by LocationTracker.location.collectAsState()
    val heading by Heading.heading.collectAsState()
    val settings by Store.settings.collectAsState()
    var round by remember { mutableIntStateOf(1) }
    var total by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<Pin?>(null) }
    var reveal by remember { mutableStateOf<Triple<Double, Float, Int>?>(null) } // true bearing, guess, score
    var finished by remember { mutableStateOf(false) }
    val here = loc

    fun pick() {
        val far = if (here == null) pins else pins.filter { Geo.pinDistance(it, here.latitude, here.longitude) > 40 }
        target = (far.ifEmpty { pins }).filter { it.id != target?.id || pins.size == 1 }.randomOrNull()
    }
    LaunchedEffect(pins.size) { if (target == null) pick() }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Game Mode", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
        }
        Spacer(Modifier.weight(1f))
        val t = target
        when {
            pins.isEmpty() -> Text("Save a few pins first — then come back and test your sense of direction.", textAlign = TextAlign.Center)
            here == null -> Text("Waiting for a GPS fix…")
            finished -> {
                Text("Final score", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("$total / ${ROUNDS * 100}", fontSize = 56.sp, fontWeight = FontWeight.Bold)
                Text("Best: ${settings.gameBest}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(20.dp))
                Button(onClick = { round = 1; total = 0; finished = false; reveal = null; pick() }) { Text("Play again") }
            }
            t != null -> {
                Text("Round $round of $ROUNDS", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("Turn to face", fontSize = 18.sp)
                Icon(pinIcon(t.icon), null, Modifier.size(56.dp).padding(top = 8.dp), tint = MaterialTheme.colorScheme.primary)
                Text(t.name, fontSize = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(Geo.formatDistance(Geo.pinDistance(t, here.latitude, here.longitude), settings.metric) + " away", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(30.dp))
                val r = reveal
                if (r == null) {
                    Button(onClick = {
                        val b = Geo.bearing(here.latitude, here.longitude, t.lat, t.lon)
                        val err = abs(Geo.wrap180(b - heading))
                        val score = max(0.0, 100.0 - err * 100.0 / 90.0).roundToInt()
                        total += score
                        reveal = Triple(b, heading, score)
                    }, modifier = Modifier.fillMaxWidth().height(64.dp)) { Text("Lock in", fontSize = 20.sp) }
                } else {
                    val err = abs(Geo.wrap180(r.first - r.second)).roundToInt()
                    Text("+${r.third}", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = if (r.third >= 80) Good else MaterialTheme.colorScheme.primary)
                    Text("It was ${r.first.roundToInt()}° ${Geo.cardinal(r.first)} — you faced ${r.second.roundToInt()}°, off by $err°")
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = {
                        reveal = null
                        if (round >= ROUNDS) {
                            finished = true
                            if (total > settings.gameBest) Store.updateSettings { it.copy(gameBest = total) }
                        } else {
                            round++; pick()
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (round >= ROUNDS) "See score" else "Next") }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text("Score so far: $total", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
