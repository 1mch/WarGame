package cdev.wargame.ui.screens

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
    onHome: () -> Unit,
    onRestart: () -> Unit,
    onTogglePause: () -> Unit,
    onNextMission: () -> Unit
) {
    val notchInsets = rememberSafeNotchInsets(minTop = 14.dp)

    Box(modifier = Modifier.fillMaxSize()) {
        // Top HUD: Full-width FactionPowerBar + single Pause button underneath
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = notchInsets.top + 6.dp,
                    start = notchInsets.start + 14.dp,
                    end = notchInsets.end + 14.dp
                )
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.End
        ) {
            FactionPowerBar(
                powerCounts = powerCounts,
                logicalScale = (engine.screenWidth.toFloat() / GameConfig.LOGICAL_WIDTH).coerceAtLeast(1f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GameConfig.POWER_BAR_HEIGHT_DP.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            HudIconButton(
                iconRes = R.drawable.ic_pause,
                onClick = onTogglePause
            )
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
            .sortedWith { a, b ->
                when {
                    a == 1 -> -1
                    b == 1 -> 1
                    a == 0 -> 1
                    b == 0 -> -1
                    else -> a.compareTo(b)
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
