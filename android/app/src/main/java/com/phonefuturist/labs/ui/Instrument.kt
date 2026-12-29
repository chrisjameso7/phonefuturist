package com.phonefuturist.labs.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.device.SystemInfo
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.share.ShareCard
import com.phonefuturist.labs.share.ShareSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The instrument look, shared with the Windows app: readings first, tight rows, hairlines, no decoration.

val PanelShape: Shape = RoundedCornerShape(14.dp)

/** The one surface every group of readings sits on. */
@Composable
fun Modifier.panelSurface(): Modifier = this.clip(PanelShape)
    .background(MaterialTheme.colorScheme.surfaceContainer)
    .border(1.dp, MaterialTheme.colorScheme.outline, PanelShape)

/** A heading above a panel, with an optional quiet note on the right. */
@Composable
fun SectionTitle(title: String, note: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionLabel(title, Modifier.weight(1f))
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** A panel of rows with hairlines between them. */
@Composable
fun RowsPanel(rows: List<@Composable () -> Unit>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().panelSurface()) {
        rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline)
            row()
        }
    }
}

/** Marks a lambda as one row, so lists of them keep their composable type. */
fun row(content: @Composable () -> Unit): @Composable () -> Unit = content

/** One row: a name (with a quiet detail), then whatever [end] holds. Tappable when [onClick] is set. */
@Composable
fun ReadoutRow(name: String, detail: String? = null, onClick: (() -> Unit)? = null, strong: Boolean = false, end: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (strong) FontWeight.SemiBold else null)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

/** A mono number. Never translated or wrapped. */
@Composable
fun Num(value: String, modifier: Modifier = Modifier, size: Int = 15, color: Color = MaterialTheme.colorScheme.onSurface, align: TextAlign = TextAlign.End) =
    androidx.compose.material3.Text(value, modifier, style = Mono.copy(fontSize = size.sp, fontWeight = FontWeight.Normal), color = color, textAlign = align, maxLines = 1, softWrap = false)

/** The blue word at the end of a row that hasn't been measured yet. */
@Composable
fun RowAction(text: String) = Text(text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = MaterialTheme.colorScheme.primary, maxLines = 1)

/** How [now] compares with [before], in percent. Blue when it went up. */
@Composable
fun ChangeText(now: Int, before: Int, modifier: Modifier = Modifier) {
    val pct = if (before > 0) Math.round((now - before) * 100.0 / before).toInt() else 0
    Num(if (pct > 0) "+$pct%" else if (pct < 0) "−${-pct}%" else "0%", modifier, size = 13, color = if (pct > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}

class ScoreCell(val label: String, val value: String, val note: String, val good: Boolean = false)

/** Two headline numbers side by side. */
@Composable
fun ScorePair(a: ScoreCell, b: ScoreCell) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).panelSurface()) {
        listOf(a, b).forEachIndexed { i, c ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
            Column(
                Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 13.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "${I18n.t(c.label)} ${c.value}" },
            ) {
                Text(c.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Num(c.value, size = 36, align = TextAlign.Start)
                if (c.note.isNotEmpty()) Text(c.note, style = MaterialTheme.typography.bodySmall, color = if (c.good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

/** Run again, Share, Save and Delete, in one quiet row at the top of a result. */
@Composable
fun ResultActions(onRunAgain: () -> Unit, spec: ((SystemInfo) -> ShareSpec)?, onDelete: (() -> Unit)? = null) {
    val context = LocalContext.current
    val info = rememberSystemInfo()
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<Boolean?>(null) }
    var asking by remember { mutableStateOf(false) }
    val save: () -> Unit = {
        scope.launch { saved = withContext(Dispatchers.IO) { ShareCard.save(context, spec!!(info)) } }
    }
    // Android 8 and 9 need the storage permission to save into the gallery.
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) save() else saved = false }
    Column {
        // Longer languages scroll sideways instead of squeezing.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceBetween) {
            ActionItem(Icons.Rounded.PlayArrow, "Run again", onRunAgain)
            if (spec != null) {
                ActionItem(Icons.Rounded.Share, "Share") { ShareCard.share(context, spec(info)) }
                ActionItem(Icons.Rounded.Download, "Save") {
                    if (android.os.Build.VERSION.SDK_INT < 29) permission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) else save()
                }
            }
            if (onDelete != null) ActionItem(Icons.Rounded.Delete, "Delete") { asking = true }
        }
        saved?.let {
            Text(if (it) "Saved to your gallery in Pictures/PF Labs." else "Couldn't save the image.",
                Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (asking && onDelete != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text("Delete this result?") },
        text = { Text("It's removed from this phone. A result already on the leaderboard stays there.") },
        confirmButton = { TextButton(onClick = { asking = false; onDelete() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancel") } },
    )
}

@Composable
private fun ActionItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).height(44.dp).padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), maxLines = 1)
    }
}

/** Material's button in the app's own colours, so every main action looks the same. */
@Composable
fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.Button(
        onClick, modifier, enabled,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface),
        content = content,
    )

/** Text tabs with a blue line under the open one. */
@Composable
fun LineTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                Column(Modifier.weight(1f).clickable(role = androidx.compose.ui.semantics.Role.Tab) { onSelect(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), maxLines = 1,
                            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent))
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    }
}

/** A thin bar for comparing one number with the best one. */
@Composable
fun ThinBar(fraction: Float, highlighted: Boolean, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    val shape = RoundedCornerShape(height / 2)
    Box(modifier.fillMaxWidth().height(height).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(shape)
            .background(if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant))
    }
}

/** One bar per recorded frame, as tall as the time it took. Late frames are blue; the dashes mark the ideal. */
@Composable
fun FrameBars(gapsMs: List<Double>, idealMs: Double, describe: String, modifier: Modifier = Modifier) {
    val fine = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val late = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = describe }) {
        if (gapsMs.isEmpty()) return@Canvas
        val top = maxOf(gapsMs.max(), idealMs * 2.2)
        val step = size.width / gapsMs.size
        gapsMs.forEachIndexed { i, ms ->
            val h = (ms / top * size.height).toFloat()
            drawRect(if (ms > idealMs * 1.5) late else fine, Offset(i * step, size.height - h), Size((step * 0.78f).coerceAtLeast(1f), h))
        }
        val y = size.height - (idealMs / top * size.height).toFloat()
        var x = 0f
        while (x < size.width) { drawLine(line, Offset(x, y), Offset(minOf(x + 3.dp.toPx(), size.width), y), 1.dp.toPx()); x += 7.dp.toPx() }
    }
}

@Composable
fun LegendKey(color: Color, label: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(color))
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

val ScreenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)
