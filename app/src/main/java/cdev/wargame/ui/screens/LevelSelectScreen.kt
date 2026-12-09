package cdev.wargame.ui.screens

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cdev.wargame.R
import cdev.wargame.core.CampaignManager
import cdev.wargame.core.GameConfig
import cdev.wargame.core.GameEngine
import cdev.wargame.levels.LevelLoader
import cdev.wargame.ui.components.SecondaryButton
import cdev.wargame.ui.theme.WarGameColors

@Composable
internal fun LevelSelectSection(
    res: Resources,
    engine: GameEngine,
    campaignManager: CampaignManager,
    contentPadding: PaddingValues,
    onSelectLevel: (Int) -> Unit,
    onBackToMenu: () -> Unit
) {
    val context = LocalContext.current
    val levelEntries = remember(context) {
        LevelLoader.getLevelSummaries(context)
    }
    val starPainter = painterResource(R.drawable.ic_star_filled)
    val shieldPainter = painterResource(R.drawable.ic_shield_filled)
    val clockPainter = painterResource(R.drawable.ic_clock)
    val pointerPainter = painterResource(R.drawable.ic_pointer)
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    val cardShape = remember { RoundedCornerShape(10.dp) }
    val dimBadgeColor = Color(0xFF282C33)
    val calloutEmptyBg = Color(GameConfig.COLOR_LEVEL_SELECT_CALLOUT_EMPTY_BG)
    val emptyCalloutText = Color(0xFF7C8492)
    val starSize = GameConfig.LEVEL_SELECT_STAR_ICON_SIZE_DP.dp
    val shieldSize = GameConfig.LEVEL_SELECT_SHIELD_ICON_SIZE_DP.dp
    val badgeSpacing = GameConfig.LEVEL_SELECT_BADGE_SPACING_DP.dp
    val badgeValueGap = GameConfig.LEVEL_SELECT_BADGE_VALUE_GAP_DP.dp
    val calloutCorner = GameConfig.LEVEL_SELECT_CALLOUT_CORNER_DP.dp
    val calloutArrowSize = GameConfig.LEVEL_SELECT_CALLOUT_ARROW_SIZE_DP.dp
    val rateBoxVPad = GameConfig.LEVEL_SELECT_RATE_BOX_VPAD_DP.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = res.getString(R.string.sectors_title),
            color = WarGameColors.Gold,
            fontSize = 20.sp,
            letterSpacing = 2.sp
        )
        Spacer(modifier = Modifier.height(14.dp))

        val columns = GameConfig.LEVEL_SELECT_COLUMNS.coerceAtLeast(1)
        val gap = GameConfig.LEVEL_SELECT_GRID_GAP_DP.dp
        val rows = levelEntries.chunked(columns)
        val cardBgColor = Color(GameConfig.COLOR_LEVEL_SELECT_CARD_BG)
        val glowAlpha = GameConfig.LEVEL_SELECT_WON_GLOW_ALPHA.coerceIn(0f, 1f)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            for (rowEntries in rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    for ((lvlIdx, lvlTitle) in rowEntries) {
                        val isCurrent = lvlIdx == engine.currentLevelIndex
                        val bestMs = campaignManager.getBestTimeMs(lvlIdx)
                        val bestMoves = campaignManager.getBestMoves(lvlIdx)
                        val plays = campaignManager.getLevelPlays(lvlIdx)
                        val stars = campaignManager.getLevelStars(lvlIdx)
                        val shields = campaignManager.getLevelShields(lvlIdx)
                        val isWon = campaignManager.getLevelWins(lvlIdx) > 0 || bestMs != null || stars > 0
                        val isMastered = stars >= 3 && shields >= 3
                        val winRate = campaignManager.getLevelWinRatePercent(lvlIdx)

                        val rateBoxBg = when {
                            winRate == null -> calloutEmptyBg
                            winRate >= 60 -> WarGameColors.Green
                            winRate >= 30 -> WarGameColors.Gold
                            else -> WarGameColors.Danger
                        }
                        val rateBoxFg = when {
                            winRate == null -> emptyCalloutText
                            winRate >= 30 -> WarGameColors.GoldDarkText
                            else -> Color.White
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(cardShape)
                                .background(cardBgColor)
                                .drawBehind {
                                    if (isMastered && glowAlpha > 0f) {
                                        val r = (size.width * 0.5f).coerceAtLeast(1f)
                                        drawRect(
                                            brush = Brush.radialGradient(
                                                colors = listOf(
                                                    WarGameColors.Gold.copy(alpha = glowAlpha),
                                                    Color.Transparent
                                                ),
                                                center = Offset(size.width * 0.5f, size.height),
                                                radius = r
                                            )
                                        )
                                    }
                                }
                                .clickable { onSelectLevel(lvlIdx) }
                                .padding(horizontal = 7.dp, vertical = 9.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "#$lvlIdx",
                                    color = if (isCurrent || isWon) WarGameColors.Gold else Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black,
                                    style = tnumStyle
                                )
                                Text(
                                    text = lvlTitle,
                                    color = WarGameColors.TextSecondary,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))

                                // Stars row (larger) + compact Time row with clock icon directly below
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(badgeSpacing),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    for (sIdx in 1..3) {
                                        Icon(
                                            painter = starPainter,
                                            contentDescription = null,
                                            tint = if (sIdx <= stars) WarGameColors.Gold else dimBadgeColor,
                                            modifier = Modifier.size(starSize)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(badgeValueGap))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        painter = clockPainter,
                                        contentDescription = null,
                                        tint = if (bestMs != null) WarGameColors.Gold else WarGameColors.TextMuted,
                                        modifier = Modifier.size(9.5.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = bestMs?.let { campaignManager.formatTimeMs(it) } ?: "--:--.-",
                                        color = if (bestMs != null) Color.White else WarGameColors.TextMuted,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = tnumStyle,
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.height(7.dp))

                                // Shields row (larger) + compact Moves row with pointer icon directly below
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(badgeSpacing),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    for (shIdx in 1..3) {
                                        Icon(
                                            painter = shieldPainter,
                                            contentDescription = null,
                                            tint = if (shIdx <= shields) WarGameColors.Gold else dimBadgeColor,
                                            modifier = Modifier.size(shieldSize)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(badgeValueGap))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        painter = pointerPainter,
                                        contentDescription = null,
                                        tint = if (bestMoves != null) WarGameColors.Gold else WarGameColors.TextMuted,
                                        modifier = Modifier.size(9.5.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = bestMoves?.let { "$it moves" } ?: "-- moves",
                                        color = if (bestMoves != null) Color.White else WarGameColors.TextMuted,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = tnumStyle,
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.height(7.dp))

                                // Plays count on the left + compact Win-rate percentage box with left arrow on the right
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "${plays}×",
                                        color = if (plays > 0) Color.White else WarGameColors.TextSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = tnumStyle,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    LeftArrowCalloutPill(
                                        text = winRate?.let { "$it%" } ?: "—",
                                        backgroundColor = rateBoxBg,
                                        textColor = rateBoxFg,
                                        cornerRadius = calloutCorner,
                                        arrowSize = calloutArrowSize,
                                        verticalPadding = rateBoxVPad,
                                        fontSize = 9.sp,
                                        textStyle = tnumStyle
                                    )
                                }
                            }
                        }
                    }
                    // Fill trailing empty slots in the last row to keep uniform box widths
                    val missing = columns - rowEntries.size
                    for (k in 0 until missing) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        SecondaryButton(
            text = res.getString(R.string.back_to_menu),
            textColor = WarGameColors.Gold,
            onClick = onBackToMenu,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LeftArrowCalloutPill(
    text: String,
    backgroundColor: Color,
    textColor: Color,
    cornerRadius: Dp,
    arrowSize: Dp,
    verticalPadding: Dp,
    fontSize: TextUnit,
    textStyle: TextStyle
) {
    val arrowPath = remember { Path() }
    Box(
        modifier = Modifier
            .drawBehind {
                val arrowPx = arrowSize.toPx()
                val rPx = cornerRadius.toPx()
                val rectLeft = arrowPx
                val rectW = (size.width - rectLeft).coerceAtLeast(0f)

                drawRoundRect(
                    color = backgroundColor,
                    topLeft = Offset(rectLeft, 0f),
                    size = Size(rectW, size.height),
                    cornerRadius = CornerRadius(rPx, rPx)
                )

                val cy = size.height * 0.5f
                arrowPath.reset()
                arrowPath.moveTo(0f, cy)
                arrowPath.lineTo(rectLeft + 0.75f, cy - arrowPx)
                arrowPath.lineTo(rectLeft + 0.75f, cy + arrowPx)
                arrowPath.close()
                drawPath(path = arrowPath, color = backgroundColor)
            }
            .padding(start = arrowSize)
            .padding(horizontal = 5.dp, vertical = verticalPadding),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = fontSize,
            fontWeight = FontWeight.Black,
            style = textStyle,
            maxLines = 1,
            softWrap = false
        )
    }
}
