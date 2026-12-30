package com.phonefuturist.labs.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

// Picture tiles, the Camera card and the solid blue score cards. Flat shapes in one blue; no gradients.

private val PfBlue = Color(0xFF128FFF)
private val PfBlueDim = Color(0xFF0D78DA)
private val PfBlueDeep = Color(0xFF0A3D73)
private val OnBlue = Color(0xFF0A0A0B)
val TileShape = RoundedCornerShape(18.dp)
private val CardShape = RoundedCornerShape(22.dp)

/** The shades a picture is made of. Pale shades turn deep on the light theme so they still show. */
internal enum class Shade { Main, Pale, Mid, Deep, Hole }
internal class Part(val d: String, val shade: Shade, val stroke: Float = 0f)

private fun box(x: Float, y: Float, w: Float, h: Float, r: Float) =
    "M${x + r} ${y}H${x + w - r}A$r $r 0 0 1 ${x + w} ${y + r}V${y + h - r}A$r $r 0 0 1 ${x + w - r} ${y + h}H${x + r}A$r $r 0 0 1 $x ${y + h - r}V${y + r}A$r $r 0 0 1 ${x + r} ${y}Z"
private fun dot(x: Float, y: Float, r: Float) = "M${x - r} ${y}A$r $r 0 1 0 ${x + r} ${y}A$r $r 0 1 0 ${x - r} ${y}Z"

private const val BOLT = "M25.5 17L19.5 25H23.5L22.5 31L28.5 23H24.5Z"

/** Draws [path] at its real size. Scaling the canvas instead leaves rough edges on some phones. */
private fun Path.sized(u: Float): Path = Path().also { it.addPath(this); it.transform(Matrix().apply { scale(u, u) }) }

/** One drawing per kind of test, on a 48 by 48 grid. */
enum class Picture(internal val parts: List<Part>) {
    Speed(listOf(
        Part("M16 5V12M24 5V12M32 5V12M16 36V43M24 36V43M32 36V43M5 16H12M5 24H12M5 32H12M36 16H43M36 24H43M36 32H43", Shade.Mid, 3f),
        Part(box(10f, 10f, 28f, 28f, 7f), Shade.Main), Part(box(15f, 15f, 18f, 18f, 4f), Shade.Hole), Part(BOLT, Shade.Pale),
    )),
    Graphics(listOf(
        Part("M24 5L41 14.5L24 24L7 14.5Z", Shade.Pale), Part("M7 14.5L24 24V43L7 33.5Z", Shade.Main), Part("M41 14.5L24 24V43L41 33.5Z", Shade.Deep),
    )),
    Heat(listOf(
        Part("M17 10A7 7 0 0 1 31 10V27A11 11 0 1 1 17 27Z", Shade.Pale, 3f), Part(dot(24f, 35f, 6.5f), Shade.Main), Part("M24 34V16", Shade.Main, 5f),
        Part("M36 11H41M36 18H41M36 25H41", Shade.Mid, 3f),
    )),
    Battery(listOf(
        Part(box(19f, 4f, 10f, 7f, 2f), Shade.Pale), Part(box(13.5f, 9.5f, 21f, 33f, 6f), Shade.Pale, 3f),
        Part(box(18f, 21f, 12f, 17f, 2.5f), Shade.Main),
    )),
    Display(listOf(
        Part(box(13.5f, 5.5f, 21f, 37f, 5f), Shade.Pale, 3f), Part("M17 11H31V20H17Z", Shade.Mid), Part("M17 20H31V29H17Z", Shade.Main), Part("M17 29H31V38H17Z", Shade.Deep),
    )),
    Network(listOf(
        Part("M7 19A25 25 0 0 1 41 19", Shade.Pale, 5f), Part("M13 27A16 16 0 0 1 35 27", Shade.Mid, 5f), Part("M19 34.5A8 8 0 0 1 29 34.5", Shade.Main, 5f), Part(dot(24f, 41f, 3f), Shade.Main),
    )),
    Passport(listOf(
        Part(box(13f, 5f, 26f, 36f, 5f), Shade.Deep), Part(box(9f, 7f, 26f, 36f, 5f), Shade.Main), Part(dot(22f, 22f, 8f), Shade.Hole),
        Part("M18.5 22.2L21 24.7L25.7 19.7", Shade.Pale, 2.6f), Part("M16 36H28", Shade.Hole, 3f),
    )),
    All(listOf(Part(dot(13f, 13f, 7f), Shade.Main), Part(dot(35f, 13f, 7f), Shade.Pale), Part(dot(13f, 35f, 7f), Shade.Mid), Part(dot(35f, 35f, 7f), Shade.Deep))),
}

private fun DrawScope.shape(path: Path, color: Color, stroke: Float) =
    if (stroke > 0f) drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)) else drawPath(path, color)

@Composable
fun PictureIcon(picture: Picture, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val hole = MaterialTheme.colorScheme.surfaceContainer
    val paths = remember(picture) { picture.parts.map { it to PathParser().parsePathString(it.d).toPath() } }
    Spacer(modifier.drawWithCache {
        val u = size.width / 48f
        val ready = paths.map { (p, path) -> p to path.sized(u) }
        onDrawBehind {
            ready.forEach { (p, path) ->
                shape(path, when (p.shade) {
                    Shade.Main -> PfBlue
                    Shade.Mid -> if (dark) Color(0xFF5CB3FF) else Color(0xFF3FA3FF)
                    Shade.Pale -> if (dark) Color(0xFFA8D4FF) else PfBlueDeep
                    Shade.Deep -> Color(0xFF0B5CAB)
                    Shade.Hole -> hole
                }, p.stroke * u)
            }
        }
    })
}

class TestTile(val name: String, val picture: Picture, val onClick: () -> Unit)

/** Tests as pictures, four to a row. */
@Composable
fun TileGrid(tiles: List<TestTile>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(4).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { t ->
                    Column(
                        Modifier.weight(1f).clip(TileShape).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = t.onClick)
                            .heightIn(min = 92.dp).padding(horizontal = 4.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                    ) {
                        PictureIcon(t.picture, Modifier.size(42.dp))
                        Text(t.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** Camera Lab leads Home. Shows the score once there is one. */
@Composable
fun CameraCard(score: Int?, onOpen: () -> Unit) {
    val ground = MaterialTheme.colorScheme.surfaceContainer
    val flip = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxWidth().clip(CardShape).background(ground).clickable(onClick = onOpen)) {
        Canvas(Modifier.matchParentSize()) {
            val r = 86.dp.toPx()
            val c = Offset(if (flip) r * 0.62f else size.width - r * 0.62f, size.height / 2)
            drawCircle(PfBlueDeep, r, c); drawCircle(PfBlue, r * 0.82f, c); drawCircle(OnBlue, r * 0.64f, c)
            drawCircle(PfBlueDeep, r * 0.48f, c); drawCircle(OnBlue, r * 0.30f, c)
            drawArc(Color(0xFFA8D4FF), 195f, 62f, false, c - Offset(r * 0.42f, r * 0.42f), androidx.compose.ui.geometry.Size(r * 0.84f, r * 0.84f), style = Stroke(r * 0.075f, cap = StrokeCap.Round))
            drawCircle(Color(0xFF5CB3FF), r * 0.075f, c + Offset(r * 0.15f, r * 0.15f))
        }
        Column(Modifier.fillMaxWidth(0.62f).heightIn(min = 148.dp).padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
            if (score == null) Text("How good is this camera, really?", style = MaterialTheme.typography.headlineSmall)
            else Column {
                Text("Camera score", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Num("%,d".format(score), size = 38, align = TextAlign.Start)
            }
            Spacer(Modifier.height(14.dp))
            PillButton(if (score == null) "Measure" else "See score", Modifier.height(44.dp)) { onOpen() }
        }
    }
}

/** A result on Home: solid blue once measured, quiet until then. */
@Composable
fun RowScope.ResultCard(name: String, value: String?, detail: String, onClick: () -> Unit) {
    val on = value != null
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(TileShape).background(if (on) PfBlue else MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick).padding(16.dp),
    ) {
        val ink = if (on) OnBlue else MaterialTheme.colorScheme.onSurface
        Text(name, style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 1)
        if (value != null) Num(value, size = 30, color = ink, align = TextAlign.Start)
        else Text("Not tested", Modifier.padding(vertical = 9.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(if (on) detail else "Measure", style = MaterialTheme.typography.labelMedium, color = if (on) ink else MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The top of a PF Bench result: both scores on solid blue. [progress] counts them up. */
@Composable
fun ScoreHero(multi: Int, multiNote: String, single: Int, singleNote: String, progress: Float) {
    val flip = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxWidth().clip(CardShape).background(PfBlue)) {
        Spacer(Modifier.matchParentSize().drawWithCache {
            // A chip, half off the edge.
            val s = 176.dp.toPx(); val u = s / 48f
            val pins = chipPins.sized(u); val body = chipBody.sized(u); val core = chipCore.sized(u); val bolt = chipBolt.sized(u)
            onDrawBehind {
                translate(if (flip) -s * 0.38f else size.width - s * 0.62f, (size.height - s) / 2) {
                    shape(pins, PfBlueDim, 3f * u); shape(body, PfBlueDim, 0f); shape(core, PfBlueDeep, 0f); shape(bolt, Color.White, 0f)
                }
            }
        })
        Column(Modifier.fillMaxWidth(0.66f).padding(20.dp)) {
            Text("Multi-core", style = MaterialTheme.typography.titleSmall, color = OnBlue)
            Num("%,d".format((multi * progress).toInt()), size = 44, color = OnBlue, align = TextAlign.Start)
            Text(multiNote, style = MaterialTheme.typography.bodySmall, color = OnBlue)
            Spacer(Modifier.height(16.dp))
            Text("Single-core", style = MaterialTheme.typography.titleSmall, color = OnBlue)
            Num("%,d".format((single * progress).toInt()), size = 28, color = OnBlue, align = TextAlign.Start)
            Text(singleNote, style = MaterialTheme.typography.bodySmall, color = OnBlue)
        }
    }
}

private val chipPins by lazy { PathParser().parsePathString("M16 5V12M24 5V12M32 5V12M16 36V43M24 36V43M32 36V43M5 16H12M5 24H12M5 32H12").toPath() }
private val chipBody by lazy { PathParser().parsePathString(box(10f, 10f, 28f, 28f, 6f)).toPath() }
private val chipCore by lazy { PathParser().parsePathString(box(15f, 15f, 18f, 18f, 4f)).toPath() }
private val chipBolt by lazy { PathParser().parsePathString(BOLT).toPath() }

/** The leader of a board, above everyone else. */
@Composable
fun LeaderCard(device: String, score: String, scoreName: String, onClick: (() -> Unit)?) {
    val flip = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxWidth().clip(CardShape).background(PfBlue).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        Canvas(Modifier.matchParentSize()) {
            // The back of a phone, standing behind the card's bottom edge. No particular model.
            val w = 98.dp.toPx(); val top = 18.dp.toPx(); val inset = 5.dp.toPx(); val x = if (flip) 14.dp.toPx() else size.width - w - 14.dp.toPx()
            fun round(v: Float) = androidx.compose.ui.geometry.CornerRadius(v, v)
            drawRoundRect(PfBlueDeep, Offset(x, top), androidx.compose.ui.geometry.Size(w, size.height), round(18.dp.toPx()))
            drawRoundRect(PfBlueDim, Offset(x + inset, top + inset), androidx.compose.ui.geometry.Size(w - 2 * inset, size.height), round(14.dp.toPx()))
            listOf(0f, 1f).forEach { i ->
                val c = Offset(x + 32.dp.toPx(), top + 32.dp.toPx() + i * 40.dp.toPx())
                drawCircle(OnBlue, 15.dp.toPx(), c); drawCircle(Color(0xFF5CB3FF), 6.dp.toPx(), c)
            }
            drawCircle(Color.White, 5.dp.toPx(), Offset(x + 66.dp.toPx(), top + 32.dp.toPx()))
        }
        Column(Modifier.fillMaxWidth(0.66f).padding(start = 18.dp, top = 18.dp, bottom = 18.dp, end = 12.dp)) {
            Text("In first place", style = MaterialTheme.typography.labelMedium, color = OnBlue)
            Text(device, style = MaterialTheme.typography.titleLarge, color = OnBlue, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Num(score, Modifier.padding(top = 6.dp), size = 34, color = OnBlue, align = TextAlign.Start)
            Text(scoreName, style = MaterialTheme.typography.labelMedium, color = OnBlue)
        }
    }
}

/** "Samsung" goes without saying on a Galaxy, and the room is worth more. */
fun shortName(device: String) = if (device.startsWith("Samsung Galaxy")) device.removePrefix("Samsung ") else device

/** One phone in a short comparison: name, score, and a bar measured against [best]. */
@Composable
fun CompareBar(name: String, score: Int, best: Int, mine: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = if (mine) FontWeight.SemiBold else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Num("%,d".format(score))
        }
        ThinBar(score.toFloat() / best.coerceAtLeast(1), highlighted = mine, height = 8.dp)
    }
}
