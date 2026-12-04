package cdev.wargame.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cdev.wargame.core.GameConfig
import cdev.wargame.ui.theme.WarGameColors
import java.util.Locale

/**
 * Reusable Modal Dialog component with full-screen transparent black backdrop (non-dismissible on outside click),
 * rounded corners, subtle shadow, no border, optional standard white uppercase title with bottom margin,
 * and a fade-in + scale-down (from slightly enlarged to 1.0x) animation.
 */
@Composable
fun WarGameModal(
    title: String? = null,
    width: Dp = 295.dp,
    cornerRadius: Dp = 10.dp,
    backgroundColor: Color = WarGameColors.ModalWindowBg,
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

