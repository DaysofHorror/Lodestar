package uk.co.bedroomcodestudios.lodestar.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.co.bedroomcodestudios.lodestar.util.Photos

/** Shows a pin photo, loaded off the main thread. Draws nothing until it's ready. */
@Composable
fun PinPhoto(name: String, side: Int, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, name, side) {
        value = withContext(Dispatchers.IO) { Photos.load(ctx, name, side)?.asImageBitmap() }
    }
    bmp?.let { Image(it, null, modifier, contentScale = contentScale) }
}

/** Full-screen photo; tap anywhere to close. */
@Composable
fun PhotoViewer(name: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            PinPhoto(name, 2000, Modifier.fillMaxSize(), ContentScale.Fit)
            Text("Tap to close", color = Color.White.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}
