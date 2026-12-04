package cdev.wargame.levels

import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2

/**
 * Coordinates (x, y) and radius are in the 350x600 logical coordinate system:
 * - Center of the battlefield is (0, 0)
 * - Horizontal bounds: x in [-175, +175] (left edge = -175, right edge = +175)
 * - Vertical bounds: y in [-300, +300] (top edge = -300, bottom edge = +300)
 */
data class BaseDef(
    val id: String,
    val x: Float,
    val y: Float,
    val ownerId: Int,
    val initialUnits: Int,
    val type: String = "medium",
    val region: List<Vector2> = emptyList()
)

data class ObstacleDef(
    val id: String,
    val x: Float,
    val y: Float,
    val radius: Float = 13f,
    val type: String = "rock"
)

data class BlockedRegionDef(
    val id: String,
    val points: List<Vector2> = emptyList()
)

data class DestructibleRegionDef(
    val id: String,
    val x: Float = 0f,
    val y: Float = 0f,
    val points: List<Vector2> = emptyList(), // Relative to logical center (x, y)
    val hp: Int = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_HP,
    val angle: Float = 0f,
    val blockSize: Float? = null,
    val gap: Float? = null,
    val alignX: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X,
    val alignY: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y,
    val originMode: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE,
    val staggerAxis: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS,
    val staggerParity: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY
)

data class LevelData(
    val name: String = "Operation",
    val weight: Int = GameConfig.DEFAULT_LEVEL_WEIGHT,
    val starTime2Sec: Float = GameConfig.DEFAULT_STAR_TIME_2_SEC,
    val starTime3Sec: Float = GameConfig.DEFAULT_STAR_TIME_3_SEC,
    val shieldMoves1: Int = GameConfig.DEFAULT_SHIELD_MOVES_1,
    val shieldMoves2: Int = GameConfig.DEFAULT_SHIELD_MOVES_2,
    val shieldMoves3: Int = GameConfig.DEFAULT_SHIELD_MOVES_3,
    val bases: List<BaseDef>,
    val obstacles: List<ObstacleDef> = emptyList(),
    val blockedRegions: List<BlockedRegionDef> = emptyList(),
    val destructibleRegions: List<DestructibleRegionDef> = emptyList()
)
