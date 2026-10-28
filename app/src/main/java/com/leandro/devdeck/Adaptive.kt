package com.leandro.devdeck

import android.app.Activity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/** A foldable's hinge, in dp from the window's top-left corner. */
sealed interface Posture {
    data object Flat : Posture

    /** Half-open with a horizontal hinge (flip phones): content above it, controls below. */
    data class Tabletop(val hingeTop: Dp, val hingeBottom: Dp) : Posture

    /** Vertical hinge, half-open or splitting the screen (book-style foldables): one pane on each side. */
    data class Book(val hingeStart: Dp, val hingeEnd: Dp) : Posture
}

/** The M3 layout decisions for the current window. */
/** [shortHeight]: landscape phones and flip cover screens, where every vertical dp counts. */
data class DeckLayout(val rail: Boolean, val twoPane: Boolean, val posture: Posture, val shortHeight: Boolean)

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun rememberDeckLayout(activity: Activity): DeckLayout {
    val size = calculateWindowSizeClass(activity)
    val density = LocalDensity.current
    val fold by produceState<FoldingFeature?>(null, activity) {
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
            value = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        }
    }
    val posture = with(density) {
        val f = fold
        when {
            f == null -> Posture.Flat
            f.state == FoldingFeature.State.HALF_OPENED && f.orientation == FoldingFeature.Orientation.HORIZONTAL ->
                Posture.Tabletop(f.bounds.top.toDp(), f.bounds.bottom.toDp())
            f.orientation == FoldingFeature.Orientation.VERTICAL &&
                (f.state == FoldingFeature.State.HALF_OPENED || f.isSeparating) ->
                Posture.Book(f.bounds.left.toDp(), f.bounds.right.toDp())
            else -> Posture.Flat
        }
    }
    return DeckLayout(
        // A bottom bar eats too much of a short window (landscape phone, flip cover screen); wide ones have room aside.
        rail = size.widthSizeClass != WindowWidthSizeClass.Compact || size.heightSizeClass == WindowHeightSizeClass.Compact,
        twoPane = size.widthSizeClass == WindowWidthSizeClass.Expanded || posture is Posture.Book,
        posture = posture,
        shortHeight = size.heightSizeClass == WindowHeightSizeClass.Compact,
    )
}

/** How a page with a hero (the proxy switch, the log list) and its controls splits the space it gets. */
sealed interface Panes {
    data object Stacked : Panes

    /** Hero beside the controls; [heroWidth] null splits in half, [gap] keeps both panes off a hinge. */
    data class SideBySide(val heroWidth: Dp?, val gap: Dp) : Panes

    /** Hero above a horizontal hinge, controls below it. [heroHeight] counts from the window top. */
    data class Tabletop(val heroHeight: Dp, val gap: Dp) : Panes
}

/** [contentLeft]: where the page starts in the window (after the rail), to put a book split right on the hinge. */
fun DeckLayout.panes(contentLeft: Dp): Panes = when (val p = posture) {
    is Posture.Tabletop -> Panes.Tabletop(p.hingeTop, p.hingeBottom - p.hingeTop)
    is Posture.Book -> Panes.SideBySide(p.hingeStart - contentLeft, p.hingeEnd - p.hingeStart)
    Posture.Flat -> if (twoPane) Panes.SideBySide(null, Dp(0f)) else Panes.Stacked
}
