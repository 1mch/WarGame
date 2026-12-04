package cdev.wargame.ui.screens

import android.content.res.Resources
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cdev.wargame.R
import cdev.wargame.core.CampaignManager
import cdev.wargame.core.GameConfig
import cdev.wargame.core.GameEngine
import cdev.wargame.core.ScreenState
import cdev.wargame.levels.LevelLoader
import cdev.wargame.ui.components.BottomNavBar
import cdev.wargame.ui.components.CurrencyPill
import cdev.wargame.ui.components.IconCircleButton
import cdev.wargame.ui.components.PrimaryGlowPillButton
import cdev.wargame.ui.components.PulsingRankBadge
import cdev.wargame.ui.components.SecondaryButton
import cdev.wargame.ui.components.WarGameCard
import cdev.wargame.ui.components.WarGameModal
import cdev.wargame.ui.components.rememberSafeNotchInsets
import cdev.wargame.ui.theme.WarGameColors
import java.util.Locale

@Composable
fun MainMenuScreen(
    res: Resources,
    engine: GameEngine,
    campaignManager: CampaignManager,
    screenState: ScreenState,
    activeTab: Int,
    isSettingsOpen: Boolean,
    onTabChange: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onLaunchMission: () -> Unit,
    onOpenLevelSelect: () -> Unit,
    onBackToMenu: () -> Unit,
    onSelectLevel: (Int) -> Unit,
    onStateMutated: () -> Unit
) {
    val notchInsets = rememberSafeNotchInsets(minTop = 24.dp)
    val scrollContentPadding = PaddingValues(
        top = notchInsets.top + 62.dp,
        bottom = 104.dp + notchInsets.bottom,
        start = 20.dp,
        end = 20.dp
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Middle Content Zone (full-height so scrollable content glides smoothly behind Top HUD & BottomNavBar)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = notchInsets.start,
                    end = notchInsets.end
                )
        ) {
            if (screenState == ScreenState.LEVEL_SELECT) {
                val levelSelectPadding = PaddingValues(
                    top = notchInsets.top + 62.dp,
                    bottom = 104.dp + notchInsets.bottom,
                    start = GameConfig.LEVEL_SELECT_HORIZONTAL_PADDING_DP.dp,
                    end = GameConfig.LEVEL_SELECT_HORIZONTAL_PADDING_DP.dp
                )
                LevelSelectSection(
                    res = res,
                    engine = engine,
                    campaignManager = campaignManager,
                    contentPadding = levelSelectPadding,
                    onSelectLevel = onSelectLevel,
                    onBackToMenu = onBackToMenu
                )
            } else {
                when (activeTab) {
                    0 -> TechTabSection(
                        res = res,
                        engine = engine,
                        campaignManager = campaignManager,
                        contentPadding = scrollContentPadding,
                        onUpgraded = onStateMutated
                    )
                    1 -> ShopTabSection(
                        res = res,
                        engine = engine,
                        campaignManager = campaignManager,
                        contentPadding = scrollContentPadding,
                        onPurchased = onStateMutated
                    )
                    2 -> MissionTabSection(
                        res = res,
                        campaignManager = campaignManager,
                        contentPadding = scrollContentPadding,
                        onLaunchMission = onLaunchMission,
                        onOpenLevelSelect = onOpenLevelSelect
                    )
                    3 -> ProfileTabSection(
                        res = res,
                        campaignManager = campaignManager,
                        contentPadding = scrollContentPadding
                    )
                    else -> ArmoryTabSection(
                        res = res,
                        engine = engine,
                        campaignManager = campaignManager,
                        contentPadding = scrollContentPadding,
                        onSkinSelected = onStateMutated
                    )
                }
            }
        }

        // Top HUD Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.95f), Color.Transparent)
                    )
                )
                .padding(
                    top = notchInsets.top + 8.dp,
                    bottom = 12.dp,
                    start = notchInsets.start + 16.dp,
                    end = notchInsets.end + 16.dp
                )
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CurrencyPill(
                creditsText = res.getString(R.string.currency_credits_format, campaignManager.formatNumber(campaignManager.credits)),
                gemsText = res.getString(R.string.currency_gems_format, campaignManager.formatNumber(campaignManager.gems))
            )
            IconCircleButton(
                iconRes = R.drawable.ic_settings,
                onClick = onOpenSettings
            )
        }

        // Bottom Navigation Bar (0: TECH | 1: SHOP | 2: HOME | 3: PROFILE | 4: ARMORY)
        BottomNavBar(
            activeTab = if (screenState == ScreenState.LEVEL_SELECT) -1 else activeTab,
            titles = listOf(
                res.getString(R.string.tab_tech),
                res.getString(R.string.tab_shop),
                res.getString(R.string.tab_home),
                res.getString(R.string.tab_profile),
                res.getString(R.string.tab_armory)
            ),
            onTabSelected = onTabChange,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // Settings Modal
        if (isSettingsOpen) {
            SettingsModalDialog(
                res = res,
                engine = engine,
                campaignManager = campaignManager,
                onClose = onCloseSettings,
                onMutated = onStateMutated
            )
        }
    }
}

@Composable
private fun MissionTabSection(
    res: Resources,
    campaignManager: CampaignManager,
    contentPadding: PaddingValues,
    onLaunchMission: () -> Unit,
    onOpenLevelSelect: () -> Unit
) {
    val lvl = campaignManager.playerLevel
    val rank = res.getString(campaignManager.getRankResId())
    val sectors = campaignManager.sectorsConquered
    val winRate = String.format(Locale.US, "%.1f%%", campaignManager.getWinRatePercent())
    val streak = campaignManager.winStreak

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // 1. Pulsing Rank Badge
        PulsingRankBadge(text = res.getString(R.string.rank_badge_format, rank, lvl))

        Spacer(modifier = Modifier.height(10.dp))

        // 2. Game Logo: WARGAME (White) + .IO (Cyan)
        val rawLogo = res.getString(R.string.logo_title)
        val dotIndex = rawLogo.indexOf('.')
        Text(
            text = buildAnnotatedString {
                if (dotIndex > 0) {
                    withStyle(SpanStyle(color = Color.White)) {
                        append(rawLogo.substring(0, dotIndex))
                    }
                    withStyle(SpanStyle(color = WarGameColors.CyanBright)) {
                        append(rawLogo.substring(dotIndex))
                    }
                } else {
                    append(rawLogo)
                }
            },
            fontSize = 34.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 4.5.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(4.dp))

        // 3. Subtitle
        Text(
            text = res.getString(R.string.logo_subtitle),
            color = Color(0xFF888888),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 4. Horizontal Gold Gradient Separator
        Box(
            modifier = Modifier
                .width(130.dp)
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, WarGameColors.Gold, Color.Transparent)
                    )
                )
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 5. Player Stat Card
        WarGameCard(
            modifier = Modifier.width(320.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(
                text = res.getString(R.string.player_level_label),
                color = WarGameColors.TextMuted,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = res.getString(R.string.player_level_value, lvl),
                color = WarGameColors.Gold,
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                style = TextStyle(
                    shadow = Shadow(
                        color = WarGameColors.Gold.copy(alpha = 0.38f),
                        offset = Offset(0f, 4f),
                        blurRadius = 24f
                    )
                )
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = res.getString(R.string.sectors_conquered_format, sectors),
                color = WarGameColors.Cyan,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp
            )

            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(WarGameColors.Divider)
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = res.getString(R.string.win_rate_format, winRate),
                    color = WarGameColors.Green,
                    fontSize = 10.5.sp
                )
                Text(
                    text = res.getString(R.string.streak_format, streak),
                    color = WarGameColors.Gold,
                    fontSize = 10.5.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 6. Last Sector Pill (clickable -> opens Sector Select)
        WarGameCard(
            modifier = Modifier.width(320.dp),
            backgroundColor = WarGameColors.CardAltBg,
            cornerRadius = 8.dp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            onClick = onOpenLevelSelect
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_crosshair),
                        contentDescription = null,
                        tint = WarGameColors.TextSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = res.getString(R.string.last_sector_format, campaignManager.lastSector),
                        color = WarGameColors.TextSecondary,
                        fontSize = 10.5.sp
                    )
                }
                Text(
                    text = res.getString(
                        R.string.last_sector_rewards_format,
                        campaignManager.formatNumber(campaignManager.lastScore),
                        campaignManager.lastCreditsReward,
                        campaignManager.lastGemsReward
                    ),
                    color = Color(0xFFE2E8F0),
                    fontSize = 10.5.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 7. Main Pill Button with Glow & Breathing Pulse
        PrimaryGlowPillButton(
            text = res.getString(R.string.launch_mission),
            iconRes = R.drawable.ic_play,
            onClick = onLaunchMission,
            modifier = Modifier.width(320.dp),
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 8. Tactical Hints
        Text(
            text = res.getString(R.string.tactical_hint_1),
            color = WarGameColors.TextSubtle,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = res.getString(R.string.tactical_hint_2),
            color = Color(0xFF444444),
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TechTabSection(
    res: Resources,
    engine: GameEngine,
    campaignManager: CampaignManager,
    contentPadding: PaddingValues,
    onUpgraded: () -> Unit
) {
    val hostView = LocalView.current
    val icons = listOf(
        R.drawable.ic_zap,
        R.drawable.ic_rotate_ccw,
        R.drawable.ic_shield,
        R.drawable.ic_box
    )
    val names = listOf(
        res.getString(R.string.tech_speed),
        res.getString(R.string.tech_regen),
        res.getString(R.string.tech_shield),
        res.getString(R.string.tech_capacity)
    )
    val levels = listOf(
        campaignManager.techSpeedLevel,
        campaignManager.techRegenLevel,
        campaignManager.techShieldLevel,
        campaignManager.techCapacityLevel
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = res.getString(R.string.tech_title),
            color = WarGameColors.Gold,
            fontSize = 20.sp,
            letterSpacing = 2.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = res.getString(R.string.tech_subtitle),
            color = Color(0xFF888888),
            fontSize = 9.5.sp,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(16.dp))

        for (i in 0 until 4) {
            val lvl = levels[i]
            val cost = lvl * 250
            val canAfford = campaignManager.credits >= cost && lvl < 10

            WarGameCard(
                modifier = Modifier
                    .width(320.dp)
                    .padding(bottom = 10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(icons[i]),
                        contentDescription = null,
                        tint = WarGameColors.Cyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = names[i], color = Color.White, fontSize = 12.sp)
                        Text(
                            text = res.getString(R.string.tech_level_format, lvl),
                            color = WarGameColors.Cyan,
                            fontSize = 10.sp
                        )
                    }

                    val btnBg = if (canAfford) WarGameColors.Gold else WarGameColors.Divider
                    val btnFg = if (canAfford) WarGameColors.GoldDarkText else WarGameColors.TextMuted

                    Row(
                        modifier = Modifier
                            .width(92.dp)
                            .height(36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(btnBg)
                            .clickable {
                                if (lvl < 10 && campaignManager.credits >= cost) {
                                    campaignManager.credits -= cost
                                    when (i) {
                                        0 -> campaignManager.techSpeedLevel = lvl + 1
                                        1 -> campaignManager.techRegenLevel = lvl + 1
                                        2 -> campaignManager.techShieldLevel = lvl + 1
                                        else -> campaignManager.techCapacityLevel = lvl + 1
                                    }
                                    hostView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                    engine.soundManager.playBaseCaptured()
                                    onUpgraded()
                                } else {
                                    hostView.performHapticFeedback(HapticFeedbackConstants.REJECT)
                                    engine.soundManager.playBaseHit()
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (lvl < 10) {
                            Icon(
                                painter = painterResource(R.drawable.ic_coins),
                                contentDescription = null,
                                tint = btnFg,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        Text(
                            text = if (lvl >= 10) res.getString(R.string.tech_max) else res.getString(R.string.tech_cost_format, cost),
                            color = btnFg,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArmoryTabSection(
    res: Resources,
    engine: GameEngine,
    campaignManager: CampaignManager,
    contentPadding: PaddingValues,
    onSkinSelected: () -> Unit
) {
    val hostView = LocalView.current
    val skinNames = listOf(
        res.getString(R.string.skin_cyan),
        res.getString(R.string.skin_gold),
        res.getString(R.string.skin_emerald),
        res.getString(R.string.skin_violet)
    )
    val skinColors = listOf(
        WarGameColors.CyanBright,
        WarGameColors.Gold,
        Color(0xFF10B981),
        WarGameColors.Violet
    )
    val selectedSkin = campaignManager.selectedSkinIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = res.getString(R.string.armory_title),
            color = WarGameColors.Cyan,
            fontSize = 20.sp,
            letterSpacing = 2.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = res.getString(R.string.armory_subtitle),
            color = Color(0xFF888888),
            fontSize = 9.5.sp,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(16.dp))

        for (i in 0 until 4) {
            val isSel = i == selectedSkin
            WarGameCard(
                modifier = Modifier
                    .width(320.dp)
                    .padding(bottom = 10.dp),
                borderColor = if (isSel) skinColors[i] else WarGameColors.CardBorder,
                borderWidth = if (isSel) 1.8.dp else 1.dp,
                contentPadding = PaddingValues(14.dp),
                onClick = {
                    campaignManager.selectedSkinIndex = i
                    hostView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    engine.soundManager.playDragSelect()
                    onSkinSelected()
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .background(skinColors[i], CircleShape)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = skinNames[i],
                        color = Color.White,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = res.getString(if (isSel) R.string.skin_equipped else R.string.skin_select),
                        color = if (isSel) WarGameColors.Gold else WarGameColors.TextMuted,
                        fontSize = 10.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun LevelSelectSection(
    res: Resources,
    engine: GameEngine,
    campaignManager: CampaignManager,
    contentPadding: PaddingValues,
    onSelectLevel: (Int) -> Unit,
    onBackToMenu: () -> Unit
) {
    val context = LocalContext.current
    val levelEntries = remember(context) {
        LevelLoader.getAvailableLevelIndices(context).map { idx ->
            idx to LevelLoader.loadLevel(context, idx).name
        }
    }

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
                        val dimBadgeColor = Color(0xFF282C33)
                        val winRate = campaignManager.getLevelWinRatePercent(lvlIdx)
                        val rateColor = when {
                            winRate == null -> WarGameColors.TextMuted
                            winRate >= 60 -> WarGameColors.Green
                            winRate >= 30 -> WarGameColors.Gold
                            else -> WarGameColors.Danger
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(cardBgColor)
                                .drawBehind {
                                    if (isWon && glowAlpha > 0f) {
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
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "#$lvlIdx",
                                    color = if (isCurrent || isWon) WarGameColors.Gold else Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Black,
                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                )
                                Text(
                                    text = lvlTitle,
                                    color = WarGameColors.TextSecondary,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(5.dp))
                                // Stars (time) & Shields (moves) badges
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    for (sIdx in 1..3) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_star_filled),
                                            contentDescription = null,
                                            tint = if (sIdx <= stars) WarGameColors.Gold else dimBadgeColor,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(5.dp))
                                    for (shIdx in 1..3) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_shield_filled),
                                            contentDescription = null,
                                            tint = if (shIdx <= shields) WarGameColors.Gold else dimBadgeColor,
                                            modifier = Modifier.size(10.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Text(
                                    text = bestMs?.let { campaignManager.formatTimeMs(it) } ?: "--:--.-",
                                    color = if (bestMs != null) WarGameColors.Gold else WarGameColors.TextMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                    maxLines = 1
                                )
                                Text(
                                    text = bestMoves?.let { "$it MOVES" } ?: "-- MOVES",
                                    color = if (bestMoves != null) WarGameColors.Gold.copy(alpha = 0.82f) else WarGameColors.TextMuted,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "${plays}×",
                                        color = WarGameColors.TextSecondary,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                    )
                                    Text(
                                        text = " · ",
                                        color = WarGameColors.TextMuted,
                                        fontSize = 9.5.sp
                                    )
                                    Text(
                                        text = winRate?.let { "$it%" } ?: "—",
                                        color = rateColor,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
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
private fun ShopTabSection(
    res: Resources,
    engine: GameEngine,
    campaignManager: CampaignManager,
    contentPadding: PaddingValues,
    onPurchased: () -> Unit
) {
    val hostView = LocalView.current
    val packs = listOf(
        Triple(res.getString(R.string.shop_pack_small), 500, 10),
        Triple(res.getString(R.string.shop_pack_medium), 1500, 25),
        Triple(res.getString(R.string.shop_pack_large), 5000, 75)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = res.getString(R.string.shop_title),
            color = WarGameColors.Gold,
            fontSize = 20.sp,
            letterSpacing = 2.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = res.getString(R.string.shop_subtitle),
            color = Color(0xFF888888),
            fontSize = 9.5.sp,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(16.dp))

        for ((label, creditsAmount, gemCost) in packs) {
            val canAfford = campaignManager.gems >= gemCost

            WarGameCard(
                modifier = Modifier
                    .width(320.dp)
                    .padding(bottom = 10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_coins),
                        contentDescription = null,
                        tint = WarGameColors.Gold,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f)
                    )

                    val btnBg = if (canAfford) WarGameColors.Cyan else WarGameColors.Divider
                    val btnFg = if (canAfford) WarGameColors.GoldDarkText else WarGameColors.TextMuted

                    Row(
                        modifier = Modifier
                            .width(88.dp)
                            .height(36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(btnBg)
                            .clickable {
                                if (campaignManager.gems >= gemCost) {
                                    campaignManager.gems -= gemCost
                                    campaignManager.credits += creditsAmount
                                    hostView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                    engine.soundManager.playBaseCaptured()
                                    onPurchased()
                                } else {
                                    hostView.performHapticFeedback(HapticFeedbackConstants.REJECT)
                                    engine.soundManager.playBaseHit()
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_gem),
                            contentDescription = null,
                            tint = btnFg,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "$gemCost",
                            color = btnFg,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileTabSection(
    res: Resources,
    campaignManager: CampaignManager,
    contentPadding: PaddingValues
) {
    val rank = res.getString(campaignManager.getRankResId())
    val winRate = String.format(Locale.US, "%.1f%%", campaignManager.getWinRatePercent())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = res.getString(R.string.profile_title),
            color = WarGameColors.Cyan,
            fontSize = 20.sp,
            letterSpacing = 2.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = res.getString(R.string.profile_subtitle),
            color = Color(0xFF888888),
            fontSize = 9.5.sp,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(16.dp))

        WarGameCard(
            modifier = Modifier.width(320.dp),
            contentPadding = PaddingValues(18.dp)
        ) {
            PulsingRankBadge(
                text = res.getString(R.string.rank_badge_format, rank, campaignManager.playerLevel)
            )
            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = res.getString(R.string.sectors_conquered_format, campaignManager.sectorsConquered),
                color = WarGameColors.Gold,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = res.getString(R.string.profile_matches_played, campaignManager.totalMatches),
                color = Color.White,
                fontSize = 11.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = res.getString(R.string.profile_wins_total, campaignManager.winsCount),
                color = WarGameColors.Green,
                fontSize = 11.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = res.getString(R.string.win_rate_format, winRate),
                color = WarGameColors.Cyan,
                fontSize = 11.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = res.getString(R.string.streak_format, campaignManager.winStreak),
                color = WarGameColors.Gold,
                fontSize = 11.5.sp
            )
        }
    }
}

@Composable
private fun SettingsModalDialog(
    res: Resources,
    engine: GameEngine,
    campaignManager: CampaignManager,
    onClose: () -> Unit,
    onMutated: () -> Unit
) {
    val hostView = LocalView.current

    WarGameModal(
        title = res.getString(R.string.settings_title)
    ) {
        // 1. Language Switch
        SecondaryButton(
            text = res.getString(R.string.settings_language),
            iconRes = R.drawable.ic_globe,
            textColor = WarGameColors.Cyan,
            onClick = {
                hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                engine.soundManager.playDragSelect()
                campaignManager.language = if (campaignManager.language.equals("sk", ignoreCase = true)) "en" else "sk"
                onMutated()
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))

        // 2. Sound Toggle
        val muted = engine.soundManager.isMuted
        SecondaryButton(
            text = res.getString(if (muted) R.string.settings_sound_muted else R.string.settings_sound_active),
            iconRes = if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_on,
            textColor = if (muted) Color(0xFFEF4444) else WarGameColors.Green,
            onClick = {
                hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                engine.soundManager.isMuted = !engine.soundManager.isMuted
                if (!engine.soundManager.isMuted) {
                    engine.soundManager.playDragSelect()
                }
                onMutated()
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))

        // 3. Reset Progress
        SecondaryButton(
            text = res.getString(R.string.settings_reset_progress),
            iconRes = R.drawable.ic_trash,
            textColor = WarGameColors.Danger,
            onClick = {
                hostView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                engine.soundManager.playBaseLost()
                campaignManager.resetProgress()
                onMutated()
                onClose()
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = res.getString(R.string.settings_close),
            color = WarGameColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier
                .clickable(onClick = onClose)
                .padding(8.dp)
        )
    }
}

