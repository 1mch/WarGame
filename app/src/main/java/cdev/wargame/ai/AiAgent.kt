package cdev.wargame.ai

import cdev.wargame.core.GameConfig
import cdev.wargame.entities.Base
import cdev.wargame.entities.BlockedRegion
import kotlin.random.Random

class AiAgent(val ownerId: Int) {

    private var decisionTimer: Float = 0f
    // Random initial delay to desynchronize multiple AI factions
    private var nextDecisionInterval: Float =
        GameConfig.AI_DECISION_MIN_MS + Random.nextFloat() * GameConfig.AI_DECISION_RANDOM_MS

    init {
        decisionTimer = Random.nextFloat() * 1500f
    }

    fun update(dtMs: Float, allBases: List<Base>, blockedRegions: List<BlockedRegion> = emptyList()) {
        decisionTimer += dtMs
        if (decisionTimer < nextDecisionInterval) return

        decisionTimer = 0f
        nextDecisionInterval =
            GameConfig.AI_DECISION_MIN_MS + Random.nextFloat() * GameConfig.AI_DECISION_RANDOM_MS

        // 1. Get owned bases
        val myBases = allBases.filter { it.ownerId == ownerId }
        if (myBases.isEmpty()) return // AI has no bases left

        // 2. Get foreign bases
        val foreignBases = allBases.filter { it.ownerId != ownerId }
        if (foreignBases.isEmpty()) return // Already won everything

        // 3. Find strongest base
        val strongestBase = myBases.maxByOrNull { it.unitCount } ?: return

        // 4. Only attack if strongest base has enough units
        if (strongestBase.unitCount < GameConfig.AI_MIN_UNITS_TO_ATTACK) return

        // 5. Filter out targets blocked by impassable regions
        val reachableTargets = if (blockedRegions.isEmpty()) {
            foreignBases
        } else {
            foreignBases.filter { target ->
                blockedRegions.none { it.intersectsSegment(strongestBase.position, target.position) }
            }
        }
        if (reachableTargets.isEmpty()) return

        // 6. Tactical target selection (Vulnerability Scoring)
        val targetBase = reachableTargets.minByOrNull { base ->
            val dist = strongestBase.position.distanceTo(base.position)
            base.unitCount * 1.5f + (dist / GameConfig.LOGICAL_HALF_WIDTH) * 20f
        } ?: return

        // 6. Decide how many units to send: 1/3, 2/3, or All (3/3)
        val attackRatio = chooseAttackRatio(strongestBase, targetBase, myBases.size)
        strongestBase.sendUnitsTo(targetBase, ratio = attackRatio)
    }

    /**
     * Tactically selects between sending 1/3, 2/3, or all (100%) of the base's units.
     */
    private fun chooseAttackRatio(source: Base, target: Base, myBasesCount: Int): Float {
        val available = source.unitCount
        val neededToCapture = target.unitCount + 2 // +1 to reduce to 0, +1 to capture

        val oneThirdUnits = (available * GameConfig.AI_SEND_RATIO_ONE_THIRD).toInt()
        val twoThirdsUnits = (available * GameConfig.AI_SEND_RATIO_TWO_THIRDS).toInt()
        val roll = Random.nextFloat()

        return when {
            // If 1/3 of units is enough to capture a weak/empty target, send 1/3 (or 2/3 occasionally)
            oneThirdUnits >= neededToCapture -> {
                if (roll < 0.75f) GameConfig.AI_SEND_RATIO_ONE_THIRD else GameConfig.AI_SEND_RATIO_TWO_THIRDS
            }

            // If 2/3 of units is enough to capture the target, prefer 2/3 (or go all-in if we have backup bases)
            twoThirdsUnits >= neededToCapture -> {
                if (myBasesCount > 1 && roll < 0.30f) {
                    GameConfig.AI_SEND_RATIO_ALL
                } else {
                    GameConfig.AI_SEND_RATIO_TWO_THIRDS
                }
            }

            // If only a 100% all-in push can capture the target (or we have multiple bases)
            available >= neededToCapture -> {
                if (myBasesCount > 1 || roll < 0.65f) {
                    GameConfig.AI_SEND_RATIO_ALL
                } else {
                    GameConfig.AI_SEND_RATIO_TWO_THIRDS
                }
            }

            // Target is stronger than our single base: poke with 1/3 or pressure with 2/3 / all-in
            else -> {
                when {
                    roll < 0.45f -> GameConfig.AI_SEND_RATIO_ONE_THIRD
                    roll < 0.85f -> GameConfig.AI_SEND_RATIO_TWO_THIRDS
                    else -> GameConfig.AI_SEND_RATIO_ALL
                }
            }
        }
    }
}
