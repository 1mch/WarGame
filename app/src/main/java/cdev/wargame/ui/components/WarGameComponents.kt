package cdev.wargame.ui.components

import android.graphics.Paint as NativePaint
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import cdev.wargame.R
import cdev.wargame.core.GameConfig
import cdev.wargame.ui.theme.WarGameColors
import java.util.Locale

/**
 * Primary pill-shaped CTA button with pulsing neon-gold outer glow and breathing scale animation.
 */
@Composable
fun PrimaryGlowPillButton(
    text: String,
    @DrawableRes iconRes: Int = R.drawable.ic_play,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 68.dp,
    fontSize: TextUnit = 26.sp,
    iconSize: Dp = 26.dp,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pillPulse")
    val pulseFraction by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseFraction"
    )

    val scale = 1.0f + 0.05f * pulseFraction

    Box(
        modifier = modifier
            .scale(scale)
            .height(height)
            .drawBehind {
                val radius = size.height / 2f
                val blurPx = (16.dp + (12.dp * pulseFraction)).toPx()
                val glowAlpha = (145 + (75 * pulseFraction).toInt()).coerceIn(0, 255)
                val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                    style = NativePaint.Style.FILL
                    color = WarGameColors.Gold.toArgb()
                    setShadowLayer(
                        blurPx,
                        0f,
                        0f,
                        android.graphics.Color.argb(glowAlpha, 255, 198, 41)
                    )
                }
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRoundRect(
                        0f,
                        0f,
                        size.width,
                        size.height,
                        radius,
                        radius,
                        paint
                    )
                }
            }
            .clip(CircleShape)
            .background(WarGameColors.Gold, CircleShape)
            //.border(1.5.dp, WarGameColors.GoldHighlight, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = WarGameColors.GoldDarkText,
                modifier = Modifier.size(iconSize)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                color = WarGameColors.GoldDarkText,
                fontSize = fontSize,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.8.sp
            )
        }
    }
}

/**
 * Secondary dark tactical button with optional monochrome Lucide icon.
 */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    textColor: Color = WarGameColors.TextPrimary,
    backgroundColor: Color = WarGameColors.ButtonSecondaryBg,
    borderColor: Color = WarGameColors.ButtonSecondaryBorder,
    height: Dp = 42.dp
) {
    Surface(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
        }
    }
}

/**
 * Pill-shaped button for modal dialogs (e.g. Pause modal).
 * Default background: Black with 0.7 alpha; default text/icon color: White.
 * Both text color, background color, and optional icon can be customized.
 */
@Composable
fun ModalPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    textColor: Color = Color.White,
    backgroundColor: Color = Color.Black.copy(alpha = GameConfig.MODAL_BUTTON_BG_ALPHA),
    height: Dp = GameConfig.MODAL_BUTTON_HEIGHT_DP.dp,
    fontSize: TextUnit = GameConfig.MODAL_BUTTON_FONT_SIZE_SP.sp,
    iconSize: Dp = GameConfig.MODAL_BUTTON_ICON_SIZE_DP.dp
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(CircleShape)
            .background(backgroundColor, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(iconSize)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = textColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )
        }
    }
}

/**
 * Circular icon button used in Top HUD (e.g. Settings).
 */
@Composable
fun IconCircleButton(
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tint: Color = Color(0xFFCCCCCC)
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(WarGameColors.PillBg, CircleShape)
            .border(1.dp, WarGameColors.CardBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * In-Game HUD action button (Home, Restart, Pause).
 */
@Composable
fun HudIconButton(
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x8C1E293B), RoundedCornerShape(8.dp))
            .border(1.2.dp, Color(0xB4475569), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Standard Dark Cyber Card template.
 */
@Composable
fun WarGameCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = WarGameColors.CardBg,
    borderColor: Color = WarGameColors.CardBorder,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp = 10.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Surface(
        modifier = modifier
            .clip(shape)
            .then(clickMod),
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

/**
 * Reusable Modal Dialog component with full-screen transparent black backdrop (non-dismissible on outside click),
 * rounded corners, subtle shadow, no border, optional standard white uppercase title with bottom margin,
 * and a 0.5s fade-in + scale-down (from slightly enlarged to 1.0x) animation.
 */
@Composable
fun WarGameModal(
    title: String? = null,
    width: Dp = 295.dp,
    cornerRadius: Dp = 10.dp,
    backgroundColor: Color = WarGameColors.CardBg,
    contentPadding: PaddingValues = PaddingValues(24.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = GameConfig.MODAL_ANIM_DURATION_MS,
                easing = FastOutSlowInEasing
            )
        )
    }

    val p = progress.value
    val currentScale = 1f + (GameConfig.MODAL_INITIAL_SCALE - 1f) * (1f - p)
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = GameConfig.MODAL_BACKDROP_ALPHA * p))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {} // Clicking outside does not close the modal
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .width(width)
                .graphicsLayer {
                    scaleX = currentScale
                    scaleY = currentScale
                    alpha = p
                }
                .shadow(
                    elevation = 22.dp,
                    shape = shape,
                    ambientColor = Color.Black,
                    spotColor = Color.Black
                )
                .clip(shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = shape,
            color = backgroundColor
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!title.isNullOrBlank()) {
                    Text(
                        text = title.uppercase(Locale.getDefault()),
                        color = Color.White,
                        fontSize = GameConfig.MODAL_TITLE_FONT_SIZE_SP.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(GameConfig.MODAL_TITLE_BOTTOM_MARGIN_DP.dp))
                }
                content()
            }
        }
    }
}

/**
 * Top HUD Currency Pill displaying Credits and Gems with Lucide icons.
 */
@Composable
fun CurrencyPill(
    creditsText: String,
    gemsText: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(WarGameColors.PillBg, CircleShape)
            .border(1.dp, WarGameColors.CardBorder, CircleShape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_coins),
            contentDescription = null,
            tint = WarGameColors.Gold,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = creditsText,
            color = WarGameColors.Gold,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(14.dp)
                .background(Color(0xFF333333))
        )
        Spacer(modifier = Modifier.width(10.dp))

        Icon(
            painter = painterResource(R.drawable.ic_gem),
            contentDescription = null,
            tint = WarGameColors.Cyan,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = gemsText,
            color = WarGameColors.Cyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Pulsing Rank Badge pill for the Main Menu header.
 */
@Composable
fun PulsingRankBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "rankBadgeDot")
    val dotPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotPulse"
    )

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color(0xFF11161F), CircleShape)
            .border(1.dp, Color(0xFF1E293B), CircleShape)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .scale(1.0f + 0.25f * dotPulse)
                .background(WarGameColors.Cyan.copy(alpha = 0.6f + 0.4f * dotPulse), CircleShape)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            color = WarGameColors.Cyan,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
    }
}

/**
 * Bottom Navigation Tabs Bar (TECH | SHOP | HOME | PROFILE | ARMORY).
 * Replicates the HTML Framer Motion behavior at sub-pixel 120fps precision:
 * - Single sub-pixel Float spring (stiffness = 500, dampingRatio = 0.67, visibilityThreshold = 0.0005f)
 * - Zero layout re-measurement during animation (all movement & scaling runs on GPU via graphicsLayer & drawBehind)
 * - Active tab grows from 84dp to 94dp (+10dp upward protrusion) with 10dp top corner radius
 * - Content is anchored with paddingTop = 16dp from the top of the tab so it naturally rises by 10dp when active
 * - whileTap: y = +2dp, scale = 0.95
 */
@Composable
fun BottomNavBar(
    activeTab: Int,
    titles: List<String>,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val icons = listOf(
        R.drawable.ic_zap,
        R.drawable.ic_shopping_bag,
        R.drawable.ic_home,
        R.drawable.ic_user,
        R.drawable.ic_shield
    )

    val barHeight = GameConfig.BOTTOM_TAB_BAR_HEIGHT_DP.dp
    val protrude = GameConfig.BOTTOM_TAB_ACTIVE_PROTRUDE_DP.dp
    val totalHeight = barHeight + protrude
    val topRadius = GameConfig.BOTTOM_TAB_ACTIVE_CORNER_RADIUS_DP.dp
    val paddingTop = GameConfig.BOTTOM_TAB_PADDING_TOP_DP.dp
    val iconTextGap = GameConfig.BOTTOM_TAB_ICON_TEXT_GAP_DP.dp

    val activeTextColor = Color(0xFF0A0401)
    val inactiveTextColor = Color(0xFF666666)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
    ) {
        // Base bar background (84dp at the bottom)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .background(WarGameColors.BottomBarBg)
                .align(Alignment.BottomCenter)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeight)
                .align(Alignment.BottomCenter),
            verticalAlignment = Alignment.Bottom
        ) {
            for (i in icons.indices) {
                val isActive = activeTab == i
                val interactionSource = remember(i) { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()

                // Sub-pixel spring progress (0f = inactive, 1f = active)
                val activeProgress by animateFloatAsState(
                    targetValue = if (isActive) 1f else 0f,
                    animationSpec = spring(
                        dampingRatio = GameConfig.BOTTOM_TAB_SPRING_DAMPING_RATIO,
                        stiffness = GameConfig.BOTTOM_TAB_SPRING_STIFFNESS,
                        visibilityThreshold = 0.0005f
                    ),
                    label = "activeProgress_$i"
                )

                // Sub-pixel spring progress for whileTap (0f = released, 1f = pressed)
                val tapProgress by animateFloatAsState(
                    targetValue = if (isPressed) 1f else 0f,
                    animationSpec = spring(
                        dampingRatio = 0.75f,
                        stiffness = 600f,
                        visibilityThreshold = 0.0005f
                    ),
                    label = "tapProgress_$i"
                )

                val pClamped = activeProgress.coerceIn(0f, 1f)
                val contentTint = lerp(inactiveTextColor, activeTextColor, pClamped)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(totalHeight)
                        .graphicsLayer {
                            val tapScale = 1f - tapProgress * (1f - GameConfig.BOTTOM_TAB_TAP_SCALE)
                            scaleX = tapScale
                            scaleY = tapScale
                            translationY = tapProgress * GameConfig.BOTTOM_TAB_TAP_OFFSET_Y_DP.dp.toPx()
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        }
                        .drawBehind {
                            if (pClamped > 0.001f) {
                                val protrudePx = protrude.toPx()
                                // Top of the tab interpolates at sub-pixel precision from protrudePx (84dp) to 0f (94dp)
                                val topY = (1f - activeProgress) * protrudePx
                                val rPx = topRadius.toPx()

                                // 1. Soft golden glow ('0 4px 15px rgba(255, 198, 41, 0.3)') rendered on GPU
                                drawRoundRect(
                                    color = WarGameColors.Gold.copy(alpha = 0.26f * pClamped),
                                    topLeft = Offset(-2.dp.toPx(), topY - 3.dp.toPx()),
                                    size = Size(size.width + 4.dp.toPx(), size.height - topY + rPx + 6.dp.toPx()),
                                    cornerRadius = CornerRadius(rPx + 4.dp.toPx(), rPx + 4.dp.toPx())
                                )

                                // 2. Crisp rising tab background with rounded top corners (10dp) and flat bottom
                                drawRoundRect(
                                    color = WarGameColors.Gold.copy(alpha = pClamped),
                                    topLeft = Offset(0f, topY),
                                    size = Size(size.width, size.height - topY + rPx),
                                    cornerRadius = CornerRadius(rPx, rPx)
                                )
                            }
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onTabSelected(i) }
                        ),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .padding(top = paddingTop)
                            .graphicsLayer {
                                // Moves smoothly with the top edge of the tab (+10dp lift when active)
                                translationY = (1f - activeProgress) * protrude.toPx()
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            painter = painterResource(icons[i]),
                            contentDescription = titles.getOrElse(i) { "" },
                            tint = contentTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(iconTextGap))
                        Text(
                            text = titles.getOrElse(i) { "" },
                            color = contentTint,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }
        }
    }
}

data class SafeNotchInsets(
    val top: Dp,
    val bottom: Dp,
    val start: Dp,
    val end: Dp
)

/**
 * Calculates safe insets that account for the camera notch / displayCutout and status bar
 * even when systemBars are hidden in immersive mode.
 */
@Composable
fun rememberSafeNotchInsets(minTop: Dp = 14.dp): SafeNotchInsets {
    val view = LocalView.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    val composePadding = WindowInsets.safeDrawing
        .union(WindowInsets.displayCutout)
        .asPaddingValues()

    val rootInsets = ViewCompat.getRootWindowInsets(view)
    val cutoutAndStatus = rootInsets?.getInsetsIgnoringVisibility(
        WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.statusBars()
    )
    val cutoutOnly = rootInsets?.getInsetsIgnoringVisibility(
        WindowInsetsCompat.Type.displayCutout()
    )

    val nativeTopDp = with(density) { (cutoutAndStatus?.top ?: 0).toDp() }
    val nativeBottomDp = with(density) { (cutoutOnly?.bottom ?: 0).toDp() }
    val nativeLeftDp = with(density) { (cutoutAndStatus?.left ?: 0).toDp() }
    val nativeRightDp = with(density) { (cutoutAndStatus?.right ?: 0).toDp() }

    val nativeStartDp = if (layoutDirection == LayoutDirection.Ltr) nativeLeftDp else nativeRightDp
    val nativeEndDp = if (layoutDirection == LayoutDirection.Ltr) nativeRightDp else nativeLeftDp

    return SafeNotchInsets(
        top = maxOf(composePadding.calculateTopPadding(), nativeTopDp, minTop),
        bottom = maxOf(composePadding.calculateBottomPadding(), nativeBottomDp),
        start = maxOf(composePadding.calculateStartPadding(layoutDirection), nativeStartDp),
        end = maxOf(composePadding.calculateEndPadding(layoutDirection), nativeEndDp)
    )
}


