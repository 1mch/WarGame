package cdev.wargame.ui.components

import android.graphics.Paint as NativePaint
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cdev.wargame.R
import cdev.wargame.core.GameConfig
import cdev.wargame.ui.theme.WarGameColors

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
 * In-Game HUD action button (Pause): circular, borderless, black with 0.7 alpha, scales to 0.9 on press.
 */
@Composable
fun HudIconButton(
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = GameConfig.HUD_PAUSE_BUTTON_SIZE_DP.dp,
    iconSize: Dp = GameConfig.HUD_PAUSE_BUTTON_ICON_SIZE_DP.dp,
    backgroundColor: Color = Color.Black.copy(alpha = GameConfig.HUD_PAUSE_BUTTON_BG_ALPHA),
    tint: Color = Color.White
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) GameConfig.HUD_PAUSE_BUTTON_TAP_SCALE else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 700f),
        label = "hudPauseScale"
    )

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(CircleShape)
                .background(backgroundColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

