package com.phonefuturist.labs.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

private data class Pattern(val name: String, val hint: String)

private val PATTERNS = listOf(
    Pattern("Black", "Look for bright dots: stuck pixels. Glow at the edges is backlight bleed."),
    Pattern("White", "Look for dark dots (dead pixels) and tinted patches."),
    Pattern("Red", "A dot that isn't red is a stuck or dead subpixel."),
    Pattern("Green", "A dot that isn't green is a stuck or dead subpixel."),
    Pattern("Blue", "A dot that isn't blue is a stuck or dead subpixel."),
    Pattern("Grey 50%", "Uniformity: look for darker corners, blotches or a colour tint."),
    Pattern("Grey 10%", "Dark uniformity: OLEDs can show a grainy or banded look here."),
    Pattern("Black crush", "Count the squares you can tell apart from black. Seeing step 1 or 2 is excellent."),
    Pattern("Gradients", "Smooth ramps should show no visible bands or steps."),
    Pattern("Motion", "Watch the bar edge: smearing or ghost trails mean slow pixel response."),
)

/** Full-screen display test patterns. Tap for the next one; back to leave. */
@Composable
fun DisplayTestScreen(onExit: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    var showHint by remember { mutableStateOf(true) }
    BackHandler(onBack = onExit)

    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()); view.keepScreenOn = false }
    }
    LaunchedEffect(index) { showHint = true; delay(3000); showHint = false }

    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
            if (index == PATTERNS.lastIndex) onExit() else index++
        },
    ) {
        when (PATTERNS[index].name) {
            "Black" -> Box(Modifier.fillMaxSize().background(Color.Black))
            "White" -> Box(Modifier.fillMaxSize().background(Color.White))
            "Red" -> Box(Modifier.fillMaxSize().background(Color(0xFFFF0000)))
            "Green" -> Box(Modifier.fillMaxSize().background(Color(0xFF00FF00)))
            "Blue" -> Box(Modifier.fillMaxSize().background(Color(0xFF0000FF)))
            "Grey 50%" -> Box(Modifier.fillMaxSize().background(Color(0xFF808080)))
            "Grey 10%" -> Box(Modifier.fillMaxSize().background(Color(0xFF1A1A1A)))
            "Black crush" -> BlackCrush()
            "Gradients" -> Gradients()
            "Motion" -> Motion()
        }
        if (showHint) {
            Column(
                Modifier.align(Alignment.BottomCenter).padding(24.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xCC0E1316)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("${index + 1} of ${PATTERNS.size} · ${PATTERNS[index].name}", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(PATTERNS[index].hint, color = Color(0xFFC4CED5), fontSize = 13.sp)
                Text("Tap for the next pattern · Back to leave", color = Color(0xFF8C9AA4), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun BlackCrush() {
    // 16 squares at RGB 0–15 on black; on a good panel the first few are just visible.
    Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp), verticalArrangement = Arrangement.Center) {
        for (row in 0 until 4) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (col in 0 until 4) {
                    val v = row * 4 + col
                    Box(Modifier.weight(1f).padding(2.dp).clip(RoundedCornerShape(8.dp)).background(Color(v, v, v)).padding(vertical = 34.dp), contentAlignment = Alignment.Center) {
                        Text("$v", color = Color(0xFF3A3A3A), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Gradients() {
    Column(Modifier.fillMaxSize()) {
        listOf(Color.White, Color.Red, Color.Green, Color.Blue).forEach { c ->
            Box(Modifier.fillMaxWidth().weight(1f).background(Brush.horizontalGradient(listOf(Color.Black, c))))
        }
    }
}

@Composable
private fun Motion() {
    var x by remember { mutableFloatStateOf(0f) }
    var fps by remember { mutableFloatStateOf(0f) }
    var last by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var frames = 0
        var windowStart = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) x = (x + (t - last) / 1e9f * 0.5f) % 1f
                last = t
                if (windowStart == 0L) windowStart = t
                frames++
                if (t - windowStart >= 1_000_000_000L) { fps = frames * 1e9f / (t - windowStart); frames = 0; windowStart = t }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF202020))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width * 0.12f
            drawRect(Color.White, topLeft = Offset(x * (size.width + w) - w, 0f), size = Size(w, size.height))
        }
        Text(String.format(java.util.Locale.US, "%.0f fps", fps), color = Color(0xFF8C9AA4), modifier = Modifier.align(Alignment.TopEnd).padding(24.dp), fontSize = 14.sp)
    }
}
