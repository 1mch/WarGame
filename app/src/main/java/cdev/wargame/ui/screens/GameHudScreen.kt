package cdev.wargame.ui.screens

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cdev.wargame.R
import cdev.wargame.core.CampaignManager
import cdev.wargame.core.GameConfig
import cdev.wargame.core.GameEngine
import cdev.wargame.core.GameStatus
import cdev.wargame.ui.components.HudIconButton
import cdev.wargame.ui.components.ModalPillButton
import cdev.wargame.ui.components.PrimaryGlowPillButton
import cdev.wargame.ui.components.SecondaryButton
import cdev.wargame.ui.components.WarGameModal
import cdev.wargame.ui.components.rememberSafeNotchInsets
import cdev.wargame.ui.theme.WarGameColors
import kotlinx.coroutines.delay

@Composable
fun GameHudScreen(
    res: Resources,
    engine: GameEngine,
    campaignManager: CampaignManager,
    gameStatus: GameStatus,
    isPaused: Boolean,
    powerCounts: Map<Int, Int>,
    levelElapsedMs: Long,
    levelMovesCount: Int,
    onHome: () -> Unit,
    onRestart: () -> Unit,
    onTogglePause: () -> Unit,
    onNextMission: () -> Unit
) {
    val notchInsets = rememberSafeNotchInsets(minTop = 14.dp)
    val bestTimeMs = campaignManager.getBestTimeMs(engine.currentLevelIndex)

    Box(modifier = Modifier.fillMaxSize()) {
        // Top HUD: Full-width FactionPowerBar + Timer on left & Pause button on right underneath
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = notchInsets.top + 6.dp,
                    start = notchInsets.start + 14.dp,
                    end = notchInsets.end + 14.dp
                )
                .align(Alignment.TopCenter)
        ) {
            FactionPowerBar(
                powerCounts = powerCounts,
                logicalScale = (engine.screenWidth.toFloat() / GameConfig.LOGICAL_WIDTH).coerceAtLeast(1f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GameConfig.POWER_BAR_HEIGHT_DP.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                LevelTimerBadge(
                    elapsedText = campaignManager.formatTimeMs(levelElapsedMs),
                    movesCount = levelMovesCount
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudIconButton(
                        iconRes = R.drawable.ic_rotate_ccw,
                        onClick = onRestart
                    )
                    HudIconButton(
                        iconRes = R.drawable.ic_pause,
                        onClick = onTogglePause
                    )
                }
            }
        }

        // Pause Modal (Restart Level / End Level / Resume)
        if (isPaused && gameStatus == GameStatus.RUNNING) {
            WarGameModal(
                title = res.getString(R.string.pause_title)
            ) {
                ModalPillButton(
                    text = res.getString(R.string.resume_mission),
                    iconRes = R.drawable.ic_play,
                    onClick = onTogglePause,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))

                ModalPillButton(
                    text = res.getString(R.string.restart_level),
                    iconRes = R.drawable.ic_rotate_ccw,
                    onClick = onRestart,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))

                ModalPillButton(
                    text = res.getString(R.string.change_level),
                    iconRes = R.drawable.ic_globe,
                    onClick = onNextMission,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))

                ModalPillButton(
                    text = res.getString(R.string.end_level),
                    iconRes = R.drawable.ic_home,
                    onClick = onHome,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Victory / Defeat Modal (shown after END_LEVEL_MODAL_DELAY_MS)
        var showEndModal by remember(gameStatus) { mutableStateOf(false) }
        LaunchedEffect(gameStatus) {
            if (gameStatus != GameStatus.RUNNING) {
                delay(GameConfig.END_LEVEL_MODAL_DELAY_MS)
                showEndModal = true
            } else {
                showEndModal = false
            }
        }

        if (gameStatus != GameStatus.RUNNING && showEndModal) {
            val isWin = gameStatus == GameStatus.VICTORY
            val accent = if (isWin) WarGameColors.Gold else WarGameColors.Danger

            WarGameModal {
                Text(
                    text = res.getString(if (isWin) R.string.victory_title else R.string.defeat_title),
                    color = accent,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isWin) {
                        res.getString(R.string.victory_subtitle_format, campaignManager.lastCreditsReward, campaignManager.lastGemsReward)
                    } else {
                        res.getString(R.string.defeat_subtitle)
                    },
                    color = WarGameColors.TextSecondary,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center
                )
                if (isWin) {
                    val earnedStars = engine.lastEarnedStars.coerceIn(1, 3)
                    val earnedShields = engine.lastEarnedShields.coerceIn(0, 3)
                    val dimIconColor = Color(0xFF343840)

                    Spacer(modifier = Modifier.height(12.dp))

                    // Stars (time rating) + Time readout
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (i in 1..3) {
                            Icon(
                                painter = painterResource(R.drawable.ic_star_filled),
                                contentDescription = null,
                                tint = if (i <= earnedStars) WarGameColors.Gold else dimIconColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val timeStr = campaignManager.formatTimeMs(levelElapsedMs)
                    val isRecord = engine.lastRunWasNewRecord
                    Text(
                        text = if (isRecord) "$timeStr  •  NEW RECORD" else timeStr,
                        color = if (isRecord) WarGameColors.Gold else Color.White,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    if (!isRecord && bestTimeMs != null) {
                        Text(
                            text = "BEST ${campaignManager.formatTimeMs(bestTimeMs)}",
                            color = WarGameColors.Gold.copy(alpha = 0.85f),
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Shields (moves rating) + Moves readout
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (i in 1..3) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shield_filled),
                                contentDescription = null,
                                tint = if (i <= earnedShields) WarGameColors.Gold else dimIconColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val moves = engine.levelMovesCount
                    val isMovesRecord = engine.lastRunWasMovesRecord
                    val bestMoves = campaignManager.getBestMoves(engine.currentLevelIndex)
                    Text(
                        text = if (isMovesRecord) "$moves MOVES  •  NEW RECORD" else "$moves MOVES",
                        color = if (isMovesRecord) WarGameColors.Gold else Color.White,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    if (!isMovesRecord && bestMoves != null) {
                        Text(
                            text = "BEST $bestMoves MOVES",
                            color = WarGameColors.Gold.copy(alpha = 0.85f),
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))

                if (isWin) {
                    PrimaryGlowPillButton(
                        text = res.getString(R.string.next_mission),
                        iconRes = R.drawable.ic_play,
                        onClick = onNextMission,
                        modifier = Modifier.fillMaxWidth(),
                        height = 46.dp,
                        fontSize = 14.sp,
                        iconSize = 14.dp,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SecondaryButton(
                        text = res.getString(R.string.restart_level),
                        iconRes = R.drawable.ic_rotate_ccw,
                        onClick = onRestart,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    SecondaryButton(
                        text = res.getString(R.string.retry_mission),
                        iconRes = R.drawable.ic_rotate_ccw,
                        textColor = Color.White,
                        backgroundColor = Color(0xFFE11D48),
                        borderColor = WarGameColors.Danger,
                        onClick = onRestart,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                SecondaryButton(
                    text = res.getString(R.string.main_menu_btn),
                    iconRes = R.drawable.ic_home,
                    onClick = onHome,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun LevelTimerBadge(
    elapsedText: String,
    movesCount: Int,
    modifier: Modifier = Modifier
) {
    // No pointerInput / clickable modifiers so all touch events pass straight through to the game surface
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF000000).copy(alpha = GameConfig.HUD_TIMER_BG_ALPHA))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_clock),
                contentDescription = null,
                tint = WarGameColors.Gold,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = elapsedText,
                color = Color.White,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                fontSize = GameConfig.HUD_TIMER_FONT_SIZE_SP.sp,
                fontWeight = FontWeight.Black,
                lineHeight = 1.em,
                letterSpacing = 0.4.sp
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF000000).copy(alpha = GameConfig.HUD_TIMER_BG_ALPHA))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_pointer),
                contentDescription = null,
                tint = WarGameColors.Gold,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "$movesCount",
                color = Color.White,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                fontSize = GameConfig.HUD_TIMER_FONT_SIZE_SP.sp,
                fontWeight = FontWeight.Black,
                lineHeight = 1.em,
                letterSpacing = 0.4.sp
            )
        }
    }
}

@Composable
private fun FactionPowerBar(
    powerCounts: Map<Int, Int>,
    logicalScale: Float,
    modifier: Modifier = Modifier
) {
    val innerClipPath = remember { Path() }

    Canvas(
        modifier = modifier.clip(CircleShape)
    ) {
        val borderPx = (GameConfig.POWER_BAR_BORDER_WIDTH_LOGICAL * logicalScale)
            .coerceAtMost(size.height * 0.4f)
        val gapPx = GameConfig.POWER_BAR_SEGMENT_GAP_LOGICAL * logicalScale

        // Outer pill (forms both the 2*s border and the 2*s gaps between segments)
        drawRoundRect(
            color = Color(GameConfig.COLOR_POWER_BAR_BORDER),
            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
        )

        val innerLeft = borderPx
        val innerTop = borderPx
        val innerW = (size.width - borderPx * 2f).coerceAtLeast(0f)
        val innerH = (size.height - borderPx * 2f).coerceAtLeast(0f)
        if (innerW <= 0f || innerH <= 0f) return@Canvas

        val innerRadius = innerH / 2f
        innerClipPath.reset()
        innerClipPath.addRoundRect(
            RoundRect(
                rect = Rect(innerLeft, innerTop, innerLeft + innerW, innerTop + innerH),
                cornerRadius = CornerRadius(innerRadius, innerRadius)
            )
        )

        val sortedActiveFactions = powerCounts.keys
            .filter { (powerCounts[it] ?: 0) > 0 }
            .sortedBy { factionId ->
                when (factionId) {
                    1 -> 0             // Player first
                    0 -> 1             // Neutral second
                    else -> 2 + factionId // Other factions after
                }
            }

        clipPath(innerClipPath) {
            if (sortedActiveFactions.isEmpty()) {
                drawRect(
                    color = Color(0xFF1A1A1A),
                    topLeft = Offset(innerLeft, innerTop),
                    size = Size(innerW, innerH)
                )
                return@clipPath
            }

            val totalUnits = sortedActiveFactions.sumOf { powerCounts[it] ?: 0 }.coerceAtLeast(1)
            val totalGapW = gapPx * (sortedActiveFactions.size - 1).coerceAtLeast(0)
            val usableW = (innerW - totalGapW).coerceAtLeast(0f)

            var currentX = innerLeft
            sortedActiveFactions.forEachIndexed { idx, factionId ->
                val count = powerCounts[factionId] ?: 0
                val segW = if (idx == sortedActiveFactions.lastIndex) {
                    (innerLeft + innerW - currentX).coerceAtLeast(0f)
                } else {
                    (count.toFloat() / totalUnits.toFloat()) * usableW
                }
                drawRect(
                    color = Color(GameConfig.getFaction(factionId).primaryColor),
                    topLeft = Offset(currentX, innerTop),
                    size = Size(segW, innerH)
                )
                currentX += segW + gapPx
            }
        }
    }
}
