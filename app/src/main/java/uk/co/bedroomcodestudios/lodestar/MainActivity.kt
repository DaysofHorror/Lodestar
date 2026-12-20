package uk.co.bedroomcodestudios.lodestar

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import uk.co.bedroomcodestudios.lodestar.data.Store
import uk.co.bedroomcodestudios.lodestar.ui.*

sealed interface Overlay {
    data class Nav(val name: String, val lat: Double, val lon: Double, val alt: Double?, val icon: String, val photo: String = "") : Overlay
    data class TrailView(val id: String) : Overlay
    data object Game : Overlay
}

class MainActivity : ComponentActivity() {
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        LocationTracker.restart(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        enableEdgeToEdge()
        if (!hasLocation()) {
            permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val settings by Store.settings.collectAsState()
            LodestarTheme(settings) { LodestarApp() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val text = when (i?.action) {
            Intent.ACTION_SEND -> listOfNotNull(i.getStringExtra(Intent.EXTRA_SUBJECT), i.getStringExtra(Intent.EXTRA_TEXT)).joinToString("\n")
            Intent.ACTION_VIEW -> i.dataString
            else -> null
        }
        if (!text.isNullOrBlank()) Store.incoming.value = text
    }

    private fun hasLocation() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onStart() {
        super.onStart()
        LocationTracker.start(this)
        Heading.start(this)
        if (Store.settings.value.alertsOn && hasLocation()) ProximityService.start(this)
    }

    override fun onStop() {
        LocationTracker.stop()
        Heading.stop()
        Store.saveRecording()
        super.onStop()
    }
}

@Composable
fun LodestarApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val incoming by Store.incoming.collectAsState()
    LaunchedEffect(incoming) {
        if (incoming != null) {
            overlay = null
            tab = 0
        }
    }
    BackHandler(enabled = overlay != null) { overlay = null }
    val nav: (Overlay) -> Unit = { overlay = it }

    when (val o = overlay) {
        is Overlay.Nav -> NavigateScreen(o) { overlay = null }
        is Overlay.TrailView -> TrailViewScreen(o.id, onClose = { overlay = null }, onNavigate = nav)
        Overlay.Game -> GameScreen { overlay = null }
        null -> Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    val items = listOf(
                        Triple("Pins", Icons.Filled.Place, 0),
                        Triple("Compass", Icons.Filled.Explore, 1),
                        Triple("Trails", Icons.Filled.Timeline, 2),
                        Triple("Settings", Icons.Filled.Settings, 3)
                    )
                    items.forEach { (label, icon, i) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Icon(icon, label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                indicatorColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad)) {
                when (tab) {
                    0 -> PinsScreen(onNavigate = nav)
                    1 -> CompassScreen(onNavigate = nav)
                    2 -> TrailsScreen(onNavigate = nav)
                    else -> SettingsScreen(onGame = { overlay = Overlay.Game })
                }
            }
        }
    }
}
