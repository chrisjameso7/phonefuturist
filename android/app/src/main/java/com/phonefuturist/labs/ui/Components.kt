package com.phonefuturist.labs.ui

import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.Download

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.Share
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.shared.Reading
import com.phonefuturist.labs.shared.Source

val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.4.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    // Tappable cards squeeze slightly under the finger and spring back.
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && onClick != null) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "card")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (onClick != null) Modifier.clickable(interactionSource = press, indication = ripple(), onClick = onClick) else Modifier)
            .animateContentSize(spring(dampingRatio = 0.9f, stiffness = 400f))
            .padding(20.dp),
    ) { content() }
}

@Composable
fun StatChip(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, style = Mono.copy(fontSize = 17.sp), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun IconTile(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(
        modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp)) }
}

/** A label and a reading; hidden readings say why instead of showing a blank. */
@Composable
fun <T> ReadingRow(label: String, reading: Reading<T>, format: (T) -> String = { it.toString() }, divider: Boolean = true) {
    Column {
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            when (reading) {
                is Reading.Available -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(format(reading.value), style = Mono.copy(fontSize = 15.sp), color = MaterialTheme.colorScheme.onSurface)
                    if (reading.source == Source.Estimated) Tag("EST")
                }
                is Reading.Unavailable -> Text(reading.reason.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                is Reading.NeedsPermission -> Text("Needs permission", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

@Composable
fun Tag(text: String) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = Mono.copy(fontSize = 10.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Share and Save buttons for a result card (see share/ShareCard.kt). */
@Composable
fun ShareButton(spec: (com.phonefuturist.labs.device.SystemInfo) -> com.phonefuturist.labs.share.ShareSpec) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val info = rememberSystemInfo()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var saved by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Boolean?>(null) }
    val save: () -> Unit = {
        scope.launch {
            saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.phonefuturist.labs.share.ShareCard.save(context, spec(info)) }
        }
    }
    // Android 8 and 9 need the storage permission to save into the gallery.
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) save() else saved = false }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.material3.FilledTonalButton(
                onClick = { com.phonefuturist.labs.share.ShareCard.share(context, spec(info)) },
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Icon(androidx.compose.material.icons.Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Share result", Modifier.padding(start = 8.dp), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    if (android.os.Build.VERSION.SDK_INT < 29) permission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) else save()
                },
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Icon(androidx.compose.material.icons.Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Save image", Modifier.padding(start = 8.dp), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        saved?.let {
            Text(if (it) "Saved to your gallery in Pictures/PF Labs." else "Couldn't save the image.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
