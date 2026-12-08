package cdev.wargame.core

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import cdev.wargame.R
import java.security.SecureRandom
import java.text.NumberFormat
import java.util.Locale

class CampaignManager(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("wargame_campaign", Context.MODE_PRIVATE)

    val installId: String
        get() = ensureInstallId()

    init {
        ensureInstallId()
    }

    private fun ensureInstallId(): String {
        val existing = prefs.getString("install_export_id", null)
        if (!existing.isNullOrBlank()) return existing
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        val len = GameConfig.RECORDS_EXPORT_INSTALL_ID_LENGTH.coerceAtLeast(4)
        val rng = SecureRandom()
        val sb = StringBuilder(len)
        for (i in 0 until len) {
            sb.append(chars[rng.nextInt(chars.length)])
        }
        val generated = sb.toString()
        prefs.edit().putString("install_export_id", generated).apply()
        return generated
    }

    var currentLevel: Int
        get() = prefs.getInt("current_level", 1)
        set(value) = prefs.edit().putInt("current_level", value).apply()

    var unlockedLevel: Int
        get() = prefs.getInt("unlocked_level", 1)
        private set(value) = prefs.edit().putInt("unlocked_level", value).apply()

    var playerLevel: Int
        get() = prefs.getInt("player_level", 12)
        set(value) = prefs.edit().putInt("player_level", value).apply()

    var sectorsConquered: Int
        get() = prefs.getInt("sectors_conquered", 12)
        set(value) = prefs.edit().putInt("sectors_conquered", value).apply()

    var winsCount: Int
        get() = prefs.getInt("wins_count", 12)
        private set(value) = prefs.edit().putInt("wins_count", value).apply()

    var totalMatches: Int
        get() = prefs.getInt("total_matches", 14)
        private set(value) = prefs.edit().putInt("total_matches", value).apply()

    var winStreak: Int
        get() = prefs.getInt("win_streak", 4)
        private set(value) = prefs.edit().putInt("win_streak", value).apply()

    var credits: Int
        get() = prefs.getInt("credits", 2450)
        set(value) = prefs.edit().putInt("credits", value).apply()

    var gems: Int
        get() = prefs.getInt("gems", 48)
        set(value) = prefs.edit().putInt("gems", value).apply()

    var lastSector: Int
        get() = prefs.getInt("last_sector", 7)
        set(value) = prefs.edit().putInt("last_sector", value).apply()

    var lastScore: Int
        get() = prefs.getInt("last_score", 4850)
        set(value) = prefs.edit().putInt("last_score", value).apply()

    var lastCreditsReward: Int
        get() = prefs.getInt("last_credits_reward", 150)
        set(value) = prefs.edit().putInt("last_credits_reward", value).apply()

    var lastGemsReward: Int
        get() = prefs.getInt("last_gems_reward", 6)
        set(value) = prefs.edit().putInt("last_gems_reward", value).apply()

    var language: String
        get() = prefs.getString("language", Locale.getDefault().language.let { if (it == "sk") "sk" else "en" }) ?: "en"
        set(value) = prefs.edit().putString("language", value).apply()

    // Tech upgrades (levels 1..10)
    var techSpeedLevel: Int
        get() = prefs.getInt("tech_speed", 2)
        set(value) = prefs.edit().putInt("tech_speed", value).apply()

    var techRegenLevel: Int
        get() = prefs.getInt("tech_regen", 3)
        set(value) = prefs.edit().putInt("tech_regen", value).apply()

    var techShieldLevel: Int
        get() = prefs.getInt("tech_shield", 1)
        set(value) = prefs.edit().putInt("tech_shield", value).apply()

    var techCapacityLevel: Int
        get() = prefs.getInt("tech_capacity", 2)
        set(value) = prefs.edit().putInt("tech_capacity", value).apply()

    var selectedSkinIndex: Int
        get() = prefs.getInt("selected_skin", 0)
        set(value) = prefs.edit().putInt("selected_skin", value).apply()

    val maxCampaignLevels: Int = 10

    var lastCompletionTimeMs: Long = 0L
        private set
    var lastCompletionWasRecord: Boolean = false
        private set
    var lastCompletionMoves: Int = 0
        private set
    var lastCompletionWasMovesRecord: Boolean = false
        private set
    var lastEarnedStars: Int = 0
        private set
    var lastEarnedShields: Int = 0
        private set

    fun getBestTimeMs(levelIndex: Int): Long? {
        val v = prefs.getLong("best_time_level_$levelIndex", -1L)
        return if (v > 0L) v else null
    }

    fun getLevelStars(levelIndex: Int): Int {
        return prefs.getInt("level_stars_$levelIndex", 0).coerceIn(0, 3)
    }

    fun getLevelShields(levelIndex: Int): Int {
        return prefs.getInt("level_shields_$levelIndex", 0).coerceIn(0, 3)
    }

    fun calculateStars(elapsedMs: Long, starTime2Sec: Float, starTime3Sec: Float): Int {
        val sec = elapsedMs / 1000f
        return when {
            sec <= starTime3Sec -> 3
            sec <= starTime2Sec -> 2
            else -> 1
        }
    }

    fun calculateShields(moves: Int, shieldMoves1: Int, shieldMoves2: Int, shieldMoves3: Int): Int {
        return when {
            moves <= shieldMoves3 -> 3
            moves <= shieldMoves2 -> 2
            moves <= shieldMoves1 -> 1
            else -> 0
        }
    }

    fun getBestMoves(levelIndex: Int): Int? {
        val v = prefs.getInt("best_moves_level_$levelIndex", -1)
        return if (v > 0) v else null
    }

    /**
     * Records the fewest moves to win [levelIndex]. Returns true if this is a new moves record.
     */
    fun recordLevelMoves(levelIndex: Int, moves: Int): Boolean {
        if (moves <= 0) return false
        val prev = getBestMoves(levelIndex)
        val isNewRecord = prev == null || moves < prev
        if (isNewRecord) {
            prefs.edit().putInt("best_moves_level_$levelIndex", moves).apply()
        }
        return isNewRecord
    }

    fun getLevelPlays(levelIndex: Int): Int {
        return prefs.getInt("level_plays_$levelIndex", 0)
    }

    fun getLevelWins(levelIndex: Int): Int {
        return prefs.getInt("level_wins_$levelIndex", 0)
    }

    fun getLevelWinRatePercent(levelIndex: Int): Int? {
        val plays = getLevelPlays(levelIndex)
        if (plays <= 0) return null
        val wins = getLevelWins(levelIndex)
        return ((wins.toFloat() / plays.toFloat()) * 100f).toInt().coerceIn(0, 100)
    }

    private fun incrementLevelStats(levelIndex: Int, won: Boolean) {
        val plays = getLevelPlays(levelIndex) + 1
        val wins = getLevelWins(levelIndex) + if (won) 1 else 0
        prefs.edit()
            .putInt("level_plays_$levelIndex", plays)
            .putInt("level_wins_$levelIndex", wins)
            .apply()
    }

    /**
     * Records a completion time for [levelIndex]. Returns true if this is a new best record.
     */
    fun recordLevelTime(levelIndex: Int, elapsedMs: Long): Boolean {
        if (elapsedMs <= 0L) return false
        val prev = getBestTimeMs(levelIndex)
        val isNewRecord = prev == null || elapsedMs < prev
        if (isNewRecord) {
            prefs.edit().putLong("best_time_level_$levelIndex", elapsedMs).apply()
        }
        return isNewRecord
    }

    fun formatTimeMs(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val tenths = (safeMs % 1000L) / 100L
        return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
    }

    fun completeLevel(
        levelIndex: Int,
        elapsedMs: Long = 0L,
        moves: Int = 0,
        starTime2Sec: Float = GameConfig.DEFAULT_STAR_TIME_2_SEC,
        starTime3Sec: Float = GameConfig.DEFAULT_STAR_TIME_3_SEC,
        shieldMoves1: Int = GameConfig.DEFAULT_SHIELD_MOVES_1,
        shieldMoves2: Int = GameConfig.DEFAULT_SHIELD_MOVES_2,
        shieldMoves3: Int = GameConfig.DEFAULT_SHIELD_MOVES_3
    ): Boolean {
        winsCount++
        totalMatches++
        winStreak++
        sectorsConquered++
        playerLevel++

        val earnedCredits = 100 + levelIndex * 50
        val earnedGems = 4 + levelIndex * 2
        val earnedScore = 3500 + levelIndex * 650

        credits += earnedCredits
        gems += earnedGems
        lastSector = levelIndex
        lastScore = earnedScore
        lastCreditsReward = earnedCredits
        lastGemsReward = earnedGems

        lastCompletionTimeMs = elapsedMs
        lastCompletionWasRecord = recordLevelTime(levelIndex, elapsedMs)
        lastCompletionMoves = moves
        lastCompletionWasMovesRecord = recordLevelMoves(levelIndex, moves)
        lastEarnedStars = calculateStars(elapsedMs, starTime2Sec, starTime3Sec)
        lastEarnedShields = calculateShields(moves, shieldMoves1, shieldMoves2, shieldMoves3)

        val prevStars = getLevelStars(levelIndex)
        val prevShields = getLevelShields(levelIndex)
        if (lastEarnedStars > prevStars || lastEarnedShields > prevShields) {
            prefs.edit()
                .putInt("level_stars_$levelIndex", maxOf(prevStars, lastEarnedStars))
                .putInt("level_shields_$levelIndex", maxOf(prevShields, lastEarnedShields))
                .apply()
        }

        incrementLevelStats(levelIndex, won = true)

        if (levelIndex >= unlockedLevel && unlockedLevel < maxCampaignLevels) {
            unlockedLevel = levelIndex + 1
        }
        return lastCompletionWasRecord
    }

    fun recordDefeat(levelIndex: Int) {
        totalMatches++
        winStreak = 0
        lastSector = levelIndex
        lastScore = 850
        lastCreditsReward = 25
        lastGemsReward = 0
        credits += 25
        incrementLevelStats(levelIndex, won = false)
    }

    fun getWinRatePercent(): Float {
        if (totalMatches <= 0) return 0f
        return (winsCount.toFloat() / totalMatches.toFloat()) * 100f
    }

    fun formatNumber(value: Int): String {
        return NumberFormat.getNumberInstance(Locale.US).format(value)
    }

    @StringRes
    fun getRankResId(): Int {
        return when {
            playerLevel < 3 -> R.string.rank_cadet
            playerLevel < 6 -> R.string.rank_lieutenant
            playerLevel < 15 -> R.string.rank_commander
            playerLevel < 25 -> R.string.rank_colonel
            playerLevel < 40 -> R.string.rank_general
            else -> R.string.rank_fleet_admiral
        }
    }

    fun resetProgress() {
        val currentLang = language
        prefs.edit().clear().apply()
        language = currentLang
        playerLevel = 1
        sectorsConquered = 0
        winsCount = 0
        totalMatches = 0
        winStreak = 0
        credits = 500
        gems = 10
        lastSector = 1
        lastScore = 0
        lastCreditsReward = 0
        lastGemsReward = 0
        techSpeedLevel = 1
        techRegenLevel = 1
        techShieldLevel = 1
        techCapacityLevel = 1
        selectedSkinIndex = 0
        ensureInstallId()
    }
}
