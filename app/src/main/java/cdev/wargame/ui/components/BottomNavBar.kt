package cdev.wargame.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cdev.wargame.R
import cdev.wargame.core.GameConfig
import cdev.wargame.ui.theme.WarGameColors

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
        R.drawable.ic_shopping_bag,
        R.drawable.ic_globe,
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

    val activeTextColor = Color(0xFF080808)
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

