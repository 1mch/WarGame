package cdev.wargame.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

data class SafeNotchInsets(
    val top: Dp,
    val bottom: Dp,
    val start: Dp,
    val end: Dp
)

/**
 * Calculates stable safe insets for immersive fullscreen mode.
 * Accounts for the camera notch (displayCutout) and top status-bar zone while ignoring
 * transient show/hide of system navigation/status bars so UI never jumps on swipe.
 */
@Composable
fun rememberSafeNotchInsets(minTop: Dp = 14.dp): SafeNotchInsets {
    val view = LocalView.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    // Use displayCutout only (not safeDrawing) so transient nav/status bars don't cause layout jumps
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()

    val rootInsets = ViewCompat.getRootWindowInsets(view)
    val cutoutAndStatus = rootInsets?.getInsetsIgnoringVisibility(
        WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.statusBars()
    )
    val cutoutOnly = rootInsets?.getInsetsIgnoringVisibility(
        WindowInsetsCompat.Type.displayCutout()
    )

    val nativeTopDp = with(density) { (cutoutAndStatus?.top ?: 0).toDp() }
    val nativeBottomDp = with(density) { (cutoutOnly?.bottom ?: 0).toDp() }
    val nativeLeftDp = with(density) { (cutoutOnly?.left ?: 0).toDp() }
    val nativeRightDp = with(density) { (cutoutOnly?.right ?: 0).toDp() }

    val nativeStartDp = if (layoutDirection == LayoutDirection.Ltr) nativeLeftDp else nativeRightDp
    val nativeEndDp = if (layoutDirection == LayoutDirection.Ltr) nativeRightDp else nativeLeftDp

    return SafeNotchInsets(
        top = maxOf(cutoutPadding.calculateTopPadding(), nativeTopDp, minTop),
        bottom = maxOf(cutoutPadding.calculateBottomPadding(), nativeBottomDp),
        start = maxOf(cutoutPadding.calculateStartPadding(layoutDirection), nativeStartDp),
        end = maxOf(cutoutPadding.calculateEndPadding(layoutDirection), nativeEndDp)
    )
}

