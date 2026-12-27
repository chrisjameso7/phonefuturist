package com.phonefuturist.labs.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.map

/** A fold crossing the window. [start] to [end] is where it lies: from the left if [vertical], else from the top. */
data class Fold(val vertical: Boolean, val start: Dp, val end: Dp, val halfOpen: Boolean)

/** The window PF Labs is in: any phone, a foldable open or shut, a tablet, or part of a split screen. */
data class WindowShape(val width: Dp, val height: Dp, val fold: Fold? = null) {
    /** Room for a list and the page it opens, side by side: open foldables (square or wide), tablets, phones on their side. */
    val twoPane: Boolean get() = width >= 600.dp

    /** Half open and standing on a table: picture above the fold, controls below. */
    val tabletop: Boolean get() = fold != null && !fold.vertical && fold.halfOpen

    /** The list side ends exactly at an upright fold near the middle, so nothing sits across it. */
    fun listWidth(rtl: Boolean): Dp {
        val f = fold
        if (f != null && f.vertical && f.start > width * 0.35f && f.end < width * 0.65f) return if (rtl) width - f.end else f.start
        return (width * 0.4f).coerceIn(300.dp, 400.dp)
    }
}

val LocalWindowShape = compositionLocalOf { WindowShape(400.dp, 800.dp) }

/** The page open beside the list, so the list can mark it. Null when there is only one pane. */
val LocalOpenPage = compositionLocalOf<Screen?> { null }

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
fun rememberWindowShape(): WindowShape {
    val context = LocalContext.current
    val density = LocalDensity.current
    val size = LocalWindowInfo.current.containerSize
    val folds = remember(context) {
        val activity = context.activity() ?: return@remember kotlinx.coroutines.flow.flowOf<FoldingFeature?>(null)
        WindowInfoTracker.getOrCreate(context).windowLayoutInfo(activity).map { info -> info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull() }
    }
    val fold by folds.collectAsState(initial = null)
    return remember(size, fold, density) {
        with(density) {
            WindowShape(size.width.toDp(), size.height.toDp(), fold?.let { f ->
                val upright = f.orientation == FoldingFeature.Orientation.VERTICAL
                Fold(
                    upright, (if (upright) f.bounds.left else f.bounds.top).toDp(), (if (upright) f.bounds.right else f.bounds.bottom).toDp(),
                    f.state == FoldingFeature.State.HALF_OPENED,
                )
            })
        }
    }
}
