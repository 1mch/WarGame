package cdev.wargame.ai

import cdev.wargame.core.GameConfig
import cdev.wargame.entities.Base
import cdev.wargame.entities.BaseType
import cdev.wargame.entities.DestructibleBlock
import cdev.wargame.entities.Unit
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Distinct AI personality / tactical doctrine assigned to each enemy faction at level start.
 */
enum class AiTactic {
    CLASSIC,       // Balanced expansion, defense, and attacks
    AGGRESSIVE,    // Fast decisions, relentless pressure, multi-base assaults, targets enemies early
    CAUTIOUS,      // Builds strong garrisons, prioritizes defense & frontline supply, attacks only with clear advantage
    EXPANSIONIST,  // Aggressively captures neutral and large bases for economic dominance
    OPPORTUNIST,   // Snipes weakened/low-garrison targets with precise force and coordinated strikes
    CHAOTIC;       // Unpredictable tempo, sudden all-ins or feints, irregular target choices

    companion object {
        fun random(): AiTactic {
            val all = entries
            return all[Random.nextInt(all.size)]
        }
    }
}

private class TacticalOption(
    val weight: Float,
    val execute: () -> kotlin.Unit
)

class AiAgent(
    val ownerId: Int,
    val tactic: AiTactic = if (GameConfig.AI_TACTICS_ENABLED) AiTactic.random() else AiTactic.CLASSIC
) {

    private var decisionTimer: Float = 0f
    private var nextDecisionInterval: Float = computeNextInterval()

    init {
        // Random initial offset to desynchronize multiple AI factions at level start
        decisionTimer = Random.nextFloat() * 1400f
    }

    private fun computeNextInterval(): Float {
        val baseInterval = GameConfig.AI_DECISION_MIN_MS + Random.nextFloat() * GameConfig.AI_DECISION_RANDOM_MS
        val mult = when (tactic) {
            AiTactic.CLASSIC -> 1.0f
            AiTactic.AGGRESSIVE -> GameConfig.AI_AGGRESSIVE_INTERVAL_MULT
            AiTactic.CAUTIOUS -> GameConfig.AI_CAUTIOUS_INTERVAL_MULT
            AiTactic.EXPANSIONIST -> GameConfig.AI_EXPANSIONIST_INTERVAL_MULT
            AiTactic.OPPORTUNIST -> GameConfig.AI_OPPORTUNIST_INTERVAL_MULT
            AiTactic.CHAOTIC -> GameConfig.AI_CHAOTIC_INTERVAL_MIN_MULT +
                Random.nextFloat() * (GameConfig.AI_CHAOTIC_INTERVAL_MAX_MULT - GameConfig.AI_CHAOTIC_INTERVAL_MIN_MULT)
        }
        return (baseInterval * mult).coerceAtLeast(450f)
    }

    private fun minUnitsToAttack(): Int {
        val mult = when (tactic) {
            AiTactic.CLASSIC -> 1.0f
            AiTactic.AGGRESSIVE -> GameConfig.AI_AGGRESSIVE_MIN_UNITS_MULT
            AiTactic.CAUTIOUS -> GameConfig.AI_CAUTIOUS_MIN_UNITS_MULT
            AiTactic.EXPANSIONIST -> GameConfig.AI_EXPANSIONIST_MIN_UNITS_MULT
            AiTactic.OPPORTUNIST -> GameConfig.AI_OPPORTUNIST_MIN_UNITS_MULT
            AiTactic.CHAOTIC -> GameConfig.AI_CHAOTIC_MIN_UNITS_MULT
        }
        return (GameConfig.AI_MIN_UNITS_TO_ATTACK * mult).toInt().coerceAtLeast(4)
    }

    private fun isBusySending(base: Base): Boolean {
        return GameConfig.AI_AVOID_INTERRUPT_SENDING && base.sendingUnitsCount > 0
    }

    fun update(
        dtMs: Float,
        allBases: List<Base>,
        allUnits: List<Unit> = emptyList(),
        reachableBasesById: Map<String, List<Base>> = emptyMap(),
        destructibleBlocks: List<DestructibleBlock> = emptyList()
    ) {
        decisionTimer += dtMs
        if (decisionTimer < nextDecisionInterval) return

        decisionTimer = 0f
        nextDecisionInterval = computeNextInterval()

        // 1. Gather owned & foreign bases
        val myBases = allBases.filter { it.ownerId == ownerId }
        if (myBases.isEmpty()) return
        val foreignBases = allBases.filter { it.ownerId != ownerId }
        if (foreignBases.isEmpty()) return

        // 2. Tally in-flight units per target base (incoming friendlies vs incoming hostiles)
        val incomingFriendly = HashMap<String, Int>()
        val incomingHostile = HashMap<String, Int>()
        for (i in 0 until allUnits.size) {
            val u = allUnits[i]
            if (u.isDead) continue
            val tid = u.target.id
            if (u.ownerId == ownerId) {
                incomingFriendly[tid] = (incomingFriendly[tid] ?: 0) + 1
            } else {
                incomingHostile[tid] = (incomingHostile[tid] ?: 0) + 1
            }
        }

        val minAttackUnits = minUnitsToAttack()

        // 3. Build a pool of viable tactical options and choose via weighted decision
        //    so AI adapts smartly to the board while keeping varied, non-robotic play.
        val options = ArrayList<TacticalOption>(5)

        buildDefenseOption(myBases, incomingFriendly, incomingHostile, reachableBasesById)?.let {
            options.add(it)
        }
        buildEndgamePushOption(
            myBases, foreignBases, incomingFriendly, incomingHostile,
            reachableBasesById, destructibleBlocks, minAttackUnits
        )?.let {
            options.add(it)
        }
        buildCoordinatedAttackOption(
            myBases, foreignBases, incomingFriendly, incomingHostile,
            reachableBasesById, destructibleBlocks, minAttackUnits
        )?.let {
            options.add(it)
        }
        buildMultiHopSupplyOption(
            myBases, allBases, reachableBasesById, minAttackUnits
        )?.let {
            options.add(it)
        }
        buildSingleAttackOption(
            myBases, allBases, incomingFriendly, incomingHostile,
            reachableBasesById, destructibleBlocks, minAttackUnits
        )?.let {
            options.add(it)
        }

        if (options.isEmpty()) return

        // Weighted random selection among viable options
        var totalWeight = 0f
        for (i in 0 until options.size) {
            totalWeight += options[i].weight.coerceAtLeast(0.01f)
        }
        var roll = Random.nextFloat() * totalWeight
        for (i in 0 until options.size) {
            roll -= options[i].weight.coerceAtLeast(0.01f)
            if (roll <= 0f) {
                options[i].execute()
                return
            }
        }
        options.last().execute()
    }

    /**
     * Option A: Emergency defense when an owned base is about to fall to incoming hostile units.
     * Allowed to interrupt an active outgoing wave if needed to save the base.
     */
    private fun buildDefenseOption(
        myBases: List<Base>,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>,
        reachableBasesById: Map<String, List<Base>>
    ): TacticalOption? {
        val threatened = myBases.filter { base ->
            val hostile = incomingHostile[base.id] ?: 0
            val friendly = incomingFriendly[base.id] ?: 0
            hostile > 0 && (hostile + GameConfig.AI_DEFENSE_THREAT_MARGIN >= base.unitCount + friendly)
        }.maxByOrNull { base ->
            (incomingHostile[base.id] ?: 0) - base.unitCount
        } ?: return null

        val deficit = ((incomingHostile[threatened.id] ?: 0) - (threatened.unitCount + (incomingFriendly[threatened.id] ?: 0)) + 4)
            .coerceAtLeast(3)

        val helper = myBases
            .filter { candidate ->
                if (candidate === threatened) return@filter false
                val reach = reachableBasesById[candidate.id]
                if (reach != null && !reach.contains(threatened)) return@filter false
                val ownHostile = incomingHostile[candidate.id] ?: 0
                candidate.unitCount > ownHostile + 5
            }
            .minByOrNull { candidate ->
                val busyPenalty = if (isBusySending(candidate)) 45f else 0f
                candidate.position.distanceTo(threatened.position) - candidate.unitCount * 2.5f + busyPenalty
            } ?: return null

        val baseWeight = when (tactic) {
            AiTactic.CAUTIOUS -> 9.0f
            AiTactic.CLASSIC -> 5.5f
            AiTactic.OPPORTUNIST -> 4.8f
            AiTactic.EXPANSIONIST -> 3.8f
            AiTactic.AGGRESSIVE -> 2.2f
            AiTactic.CHAOTIC -> 1.8f
        }
        val urgencyBoost = if (threatened.type == BaseType.LARGE) 1.35f else 1.0f

        return TacticalOption(weight = baseWeight * urgencyBoost) {
            val ratio = (deficit.toFloat() / helper.unitCount.toFloat()).coerceIn(
                GameConfig.AI_SEND_RATIO_ONE_THIRD,
                if (tactic == AiTactic.CAUTIOUS) GameConfig.AI_SEND_RATIO_TWO_THIRDS else GameConfig.AI_SEND_RATIO_ALL
            )
            helper.sendUnitsTo(threatened, ratio = ratio)
        }
    }

    /**
     * Option B: Endgame finishing push when AI has overwhelming total unit advantage or a large frontline overstack.
     */
    private fun buildEndgamePushOption(
        myBases: List<Base>,
        foreignBases: List<Base>,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>,
        reachableBasesById: Map<String, List<Base>>,
        destructibleBlocks: List<DestructibleBlock>,
        minAttackUnits: Int
    ): TacticalOption? {
        if (!GameConfig.AI_ENDGAME_PUSH_ENABLED) return null

        val myTotalUnits = myBases.sumOf { it.unitCount }
        val foreignTotalUnits = foreignBases.sumOf { it.unitCount }.coerceAtLeast(1)
        val hasDominance = myTotalUnits >= foreignTotalUnits * GameConfig.AI_ENDGAME_ADVANTAGE_RATIO
        val hasBigOverstack = myBases.any { b ->
            val canHitForeign = (reachableBasesById[b.id] ?: foreignBases).any { it.ownerId != ownerId }
            canHitForeign && b.unitCount >= (b.maxUnits * GameConfig.AI_ENDGAME_OVERSTACK_RATIO).toInt()
        }
        if (!hasDominance && !hasBigOverstack) return null

        val readyBases = myBases.filter { it.unitCount >= minAttackUnits }
        if (readyBases.isEmpty()) return null

        // Pick a key target (prefer enemy-owned over neutral during endgame push)
        var bestTarget: Base? = null
        var bestAttackers: List<Base> = emptyList()
        var bestScore = Float.MAX_VALUE

        for (target in foreignBases) {
            val capable = readyBases.filter { b ->
                val reach = reachableBasesById[b.id]
                reach == null || reach.contains(target)
            }.sortedByDescending { it.unitCount }
            if (capable.isEmpty()) continue

            val wallHp = capable.minOf { estimateBlockingWallHp(it, target, destructibleBlocks) }
            val avgDist = capable.map { it.position.distanceTo(target.position) }.average().toFloat()
            val needed = effectiveEnemyStrength(target, avgDist, incomingFriendly, incomingHostile) + wallHp + 3
            val power = capable.sumOf { (it.unitCount * GameConfig.AI_SEND_RATIO_TWO_THIRDS).toInt() }
            if (power < needed) continue

            val enemyBonus = if (target.ownerId != 0) -25f else 0f
            val score = needed * 1.1f + (avgDist / GameConfig.LOGICAL_HALF_WIDTH) * 10f + enemyBonus
            if (score < bestScore) {
                bestScore = score
                bestTarget = target
                bestAttackers = capable
            }
        }

        val target = bestTarget ?: return null
        val weight = when (tactic) {
            AiTactic.AGGRESSIVE -> 6.5f
            AiTactic.CHAOTIC -> 5.0f
            AiTactic.OPPORTUNIST -> 4.8f
            AiTactic.CLASSIC -> 4.2f
            AiTactic.EXPANSIONIST -> 3.8f
            AiTactic.CAUTIOUS -> 3.0f
        } * if (hasDominance) 1.3f else 1.0f

        return TacticalOption(weight = weight) {
            val ratio = if (hasDominance && Random.nextFloat() < 0.55f) {
                GameConfig.AI_SEND_RATIO_ALL
            } else {
                GameConfig.AI_SEND_RATIO_TWO_THIRDS
            }
            for (attacker in bestAttackers) {
                attacker.sendUnitsTo(target, ratio = ratio)
            }
        }
    }

    /**
     * Option C: Coordinated multi-base attack (2..N non-busy bases striking a strong target or breaching a wall together).
     */
    private fun buildCoordinatedAttackOption(
        myBases: List<Base>,
        foreignBases: List<Base>,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>,
        reachableBasesById: Map<String, List<Base>>,
        destructibleBlocks: List<DestructibleBlock>,
        minAttackUnits: Int
    ): TacticalOption? {
        val readyBases = myBases.filter { it.unitCount >= minAttackUnits && !isBusySending(it) }
        if (readyBases.size < 2) return null

        val candidateStrikes = ArrayList<Pair<Float, Pair<Base, List<Base>>>>()

        for (target in foreignBases) {
            val capable = readyBases.filter { base ->
                val reach = reachableBasesById[base.id]
                reach == null || reach.contains(target)
            }.sortedByDescending { it.unitCount }
                .take(GameConfig.AI_COORDINATED_MAX_BASES)

            if (capable.size < 2) continue

            val avgDist = capable.map { it.position.distanceTo(target.position) }.average().toFloat()
            val avgWallHp = capable.map { estimateBlockingWallHp(it, target, destructibleBlocks) }.average().toInt()
            val needed = effectiveEnemyStrength(target, avgDist, incomingFriendly, incomingHostile) + avgWallHp + 2
            val combinedPower = capable.sumOf { (it.unitCount * GameConfig.AI_SEND_RATIO_TWO_THIRDS).toInt() }
            if (combinedPower < needed) continue

            // Avoid overkill coordination if a single base could easily take it alone (unless breaching a wall or Aggressive/Chaotic)
            val singleBest = (capable[0].unitCount * GameConfig.AI_SEND_RATIO_TWO_THIRDS).toInt()
            if (avgWallHp == 0 && singleBest >= needed + 4 && tactic != AiTactic.AGGRESSIVE && tactic != AiTactic.CHAOTIC) {
                continue
            }

            val score = scoreTargetForTactic(target, avgDist, avgWallHp, incomingFriendly, incomingHostile)
            candidateStrikes.add(score to (target to capable))
        }

        if (candidateStrikes.isEmpty()) return null
        candidateStrikes.sortBy { it.first }
        // Slight variety: occasionally pick 2nd-best coordinated target
        val chosen = if (candidateStrikes.size > 1 && Random.nextFloat() < 0.25f) {
            candidateStrikes[1].second
        } else {
            candidateStrikes[0].second
        }
        val (target, attackers) = chosen

        val weight = when (tactic) {
            AiTactic.AGGRESSIVE -> 3.6f
            AiTactic.OPPORTUNIST -> 3.4f
            AiTactic.CLASSIC -> 2.4f
            AiTactic.CAUTIOUS -> 2.2f
            AiTactic.CHAOTIC -> 2.5f
            AiTactic.EXPANSIONIST -> 2.0f
        }

        return TacticalOption(weight = weight) {
            val ratio = when (tactic) {
                AiTactic.AGGRESSIVE -> GameConfig.AI_SEND_RATIO_TWO_THIRDS
                AiTactic.CAUTIOUS -> GameConfig.AI_SEND_RATIO_ONE_THIRD
                AiTactic.CHAOTIC -> if (Random.nextBoolean()) GameConfig.AI_SEND_RATIO_ALL else GameConfig.AI_SEND_RATIO_TWO_THIRDS
                else -> GameConfig.AI_SEND_RATIO_TWO_THIRDS
            }
            for (attacker in attackers) {
                attacker.sendUnitsTo(target, ratio = ratio)
            }
        }
    }

    /**
     * Option D: Multi-hop BFS supply & full-base overstacking.
     * Computes exact graph hop-distance from frontline bases (hop = 0) through reachable owned bases (hop = 1, 2, ...),
     * so rear bases behind multiple corridors feed mid bases, and full bases overstack frontline allies to keep regenerating.
     */
    private fun buildMultiHopSupplyOption(
        myBases: List<Base>,
        allBases: List<Base>,
        reachableBasesById: Map<String, List<Base>>,
        minAttackUnits: Int
    ): TacticalOption? {
        if (myBases.size < 2) return null

        val hopToFront = HashMap<String, Int>(myBases.size)
        val distToFront = HashMap<String, Float>(myBases.size)
        val queue = ArrayDeque<Base>(myBases.size)

        // Seed BFS with every owned base that directly reaches at least one foreign base (hop = 0)
        for (b in myBases) {
            val reach = reachableBasesById[b.id] ?: allBases
            val nearestForeign = reach.filter { it.ownerId != ownerId }
                .minOfOrNull { b.position.distanceTo(it.position) }
            if (nearestForeign != null) {
                hopToFront[b.id] = 0
                distToFront[b.id] = nearestForeign
                queue.addLast(b)
            }
        }

        // Propagate hop counts backwards to rear owned bases across multi-hop corridors
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val curHop = hopToFront[current.id] ?: continue
            val curDist = distToFront[current.id] ?: Float.MAX_VALUE
            val reach = reachableBasesById[current.id] ?: allBases
            for (neighbor in reach) {
                if (neighbor.ownerId != ownerId) continue
                val nextHop = curHop + 1
                val nextDist = curDist + neighbor.position.distanceTo(current.position)
                val existingHop = hopToFront[neighbor.id]
                if (existingHop == null || nextHop < existingHop ||
                    (nextHop == existingHop && nextDist < (distToFront[neighbor.id] ?: Float.MAX_VALUE))
                ) {
                    hopToFront[neighbor.id] = nextHop
                    distToFront[neighbor.id] = nextDist
                    queue.addLast(neighbor)
                }
            }
        }

        // Find non-busy owned bases that want to push units forward (cut-off/rear or nearly full)
        val rearCandidates = myBases.filter { b ->
            if (isBusySending(b) || b.unitCount < minAttackUnits) return@filter false
            val hop = hopToFront[b.id] ?: Int.MAX_VALUE
            val fillRatio = b.unitCount.toFloat() / b.maxUnits.toFloat().coerceAtLeast(1f)
            hop > 0 || fillRatio >= GameConfig.AI_REAR_SUPPLY_MIN_FILL_RATIO
        }.sortedByDescending { b ->
            val hop = hopToFront[b.id] ?: 10
            hop * 100f + b.unitCount
        }
        if (rearCandidates.isEmpty()) return null

        // Try top candidates to find a valid forward ally
        for (rear in rearCandidates) {
            val rearHop = hopToFront[rear.id] ?: Int.MAX_VALUE
            val rearDist = distToFront[rear.id] ?: Float.MAX_VALUE
            val rearFill = rear.unitCount.toFloat() / rear.maxUnits.toFloat().coerceAtLeast(1f)
            val allowOverstack = GameConfig.AI_OVERSTACK_ENABLED &&
                (rearHop > 0 || rearFill >= GameConfig.AI_OVERSTACK_TRIGGER_FILL_RATIO)

            val reach = reachableBasesById[rear.id] ?: allBases
            val validAllies = reach.filter { ally ->
                if (ally.ownerId != ownerId || ally === rear) return@filter false
                val allyHop = hopToFront[ally.id] ?: Int.MAX_VALUE
                val allyDist = distToFront[ally.id] ?: Float.MAX_VALUE
                val isCloser = (allyHop < rearHop) || (allyHop == rearHop && allyDist < rearDist)
                val isSameFrontOverstack = allowOverstack && allyHop == 0 && rearHop == 0 && allyDist <= rearDist
                if (!isCloser && !isSameFrontOverstack) return@filter false

                val hasRoom = ally.unitCount < ally.maxUnits - 3
                val canOverstack = allowOverstack &&
                    ally.unitCount < (ally.maxUnits * GameConfig.AI_OVERSTACK_MAX_MULT).toInt()
                hasRoom || canOverstack
            }.sortedWith(compareBy<Base> { hopToFront[it.id] ?: Int.MAX_VALUE }.thenBy { distToFront[it.id] ?: Float.MAX_VALUE })

            if (validAllies.isEmpty()) continue

            // Variety: occasionally feed 2nd-best frontline ally instead of always the exact same one
            val targetAlly = if (validAllies.size > 1 && Random.nextFloat() < 0.25f) validAllies[1] else validAllies[0]
            val baseWeight = when (tactic) {
                AiTactic.CAUTIOUS -> 3.8f
                AiTactic.EXPANSIONIST -> 2.8f
                AiTactic.CLASSIC -> 2.2f
                AiTactic.OPPORTUNIST -> 2.0f
                AiTactic.AGGRESSIVE -> 1.4f
                AiTactic.CHAOTIC -> 1.1f
            }
            // Boost priority if rear base is capped out (don't waste regen!) or strictly behind the front
            val urgency = when {
                rearHop > 0 && rearFill >= 0.90f -> 1.9f
                rearFill >= GameConfig.AI_OVERSTACK_TRIGGER_FILL_RATIO -> 1.55f
                rearHop > 0 -> 1.3f
                else -> 1.0f
            }

            return TacticalOption(weight = baseWeight * urgency) {
                val ratio = if (rearHop > 0 || rearFill >= GameConfig.AI_OVERSTACK_TRIGGER_FILL_RATIO) {
                    GameConfig.AI_SEND_RATIO_TWO_THIRDS
                } else {
                    GameConfig.AI_SEND_RATIO_ONE_THIRD
                }
                rear.sendUnitsTo(targetAlly, ratio = ratio)
            }
        }
        return null
    }

    /**
     * Option E: Single-base tactical attack (expansion, snipe, harass, or wall-breach).
     * Filters out busy-sending bases and cut-off rear bases before picking an attacker.
     */
    private fun buildSingleAttackOption(
        myBases: List<Base>,
        allBases: List<Base>,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>,
        reachableBasesById: Map<String, List<Base>>,
        destructibleBlocks: List<DestructibleBlock>,
        minAttackUnits: Int
    ): TacticalOption? {
        val attackCapable = myBases.filter { b ->
            b.unitCount >= minAttackUnits &&
                !isBusySending(b) &&
                (reachableBasesById[b.id] ?: allBases).any { it.ownerId != ownerId }
        }
        if (attackCapable.isEmpty()) return null

        val attacker = if (tactic == AiTactic.CHAOTIC) {
            attackCapable[Random.nextInt(attackCapable.size)]
        } else {
            val sorted = attackCapable.sortedByDescending { it.unitCount }
            if (sorted.size > 1 && Random.nextFloat() < 0.28f) sorted[1] else sorted[0]
        }

        val candidates = reachableBasesById[attacker.id] ?: allBases
        val reachableTargets = candidates.filter { it.ownerId != ownerId }
        if (reachableTargets.isEmpty()) return null

        val targetBase = selectTarget(
            attacker, reachableTargets, incomingFriendly, incomingHostile, destructibleBlocks
        ) ?: return null

        val dist = attacker.position.distanceTo(targetBase.position)
        val wallHp = estimateBlockingWallHp(attacker, targetBase, destructibleBlocks)
        val effectiveNeeded = effectiveEnemyStrength(targetBase, dist, incomingFriendly, incomingHostile) + wallHp

        // Cautious AI avoids suicidal attacks unless it has a clear advantage or the base is nearly full
        if (tactic == AiTactic.CAUTIOUS) {
            val nearlyFull = attacker.unitCount >= (attacker.maxUnits * 0.85f).toInt()
            if (!nearlyFull && attacker.unitCount < effectiveNeeded + 3) {
                return null
            }
        }

        // If a thick destructible wall blocks the path and single base can't even breach half of it, skip unless capped
        if (wallHp > 0 && attacker.unitCount < wallHp + 3 && attacker.unitCount < (attacker.maxUnits * 0.90f).toInt()) {
            return null
        }

        val weight = when (tactic) {
            AiTactic.AGGRESSIVE -> 3.8f
            AiTactic.EXPANSIONIST -> 3.6f
            AiTactic.CHAOTIC -> 3.5f
            AiTactic.CLASSIC -> 3.0f
            AiTactic.OPPORTUNIST -> 3.0f
            AiTactic.CAUTIOUS -> 2.4f
        }

        return TacticalOption(weight = weight) {
            val ratio = chooseAttackRatio(
                attacker, targetBase, dist, wallHp, myBases.size, incomingFriendly, incomingHostile
            )
            attacker.sendUnitsTo(targetBase, ratio = ratio)
        }
    }

    /**
     * Estimates how much destructible block HP lies in the direct flight corridor between [from] and [to].
     */
    private fun estimateBlockingWallHp(
        from: Base,
        to: Base,
        destructibleBlocks: List<DestructibleBlock>
    ): Int {
        if (!GameConfig.AI_WALL_AWARENESS_ENABLED || destructibleBlocks.isEmpty()) return 0
        val ax = from.position.x
        val ay = from.position.y
        val abx = to.position.x - ax
        val aby = to.position.y - ay
        val abLenSq = abx * abx + aby * aby
        if (abLenSq <= 0.001f) return 0

        val invAbLenSq = 1f / abLenSq
        val corridorExtra = GameConfig.UNIT_RADIUS * 2.2f
        var hpSum = 0
        val count = destructibleBlocks.size
        for (i in 0 until count) {
            val blk = destructibleBlocks[i]
            if (blk.isDestroyed) continue
            val apx = blk.position.x - ax
            val apy = blk.position.y - ay
            val t = (apx * abx + apy * aby) * invAbLenSq
            if (t <= 0.04f || t >= 0.96f) continue
            val cx = ax + abx * t
            val cy = ay + aby * t
            val dx = blk.position.x - cx
            val dy = blk.position.y - cy
            val limit = blk.currentHalfSize + corridorExtra
            if (dx * dx + dy * dy <= limit * limit) {
                hpSum += blk.hp
            }
        }
        return (hpSum * GameConfig.AI_WALL_BREACH_HP_FACTOR).toInt()
    }

    /**
     * Selects a target from [reachableTargets] based on this agent's [tactic], with slight top-2 variety.
     */
    private fun selectTarget(
        source: Base,
        reachableTargets: List<Base>,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>,
        destructibleBlocks: List<DestructibleBlock>
    ): Base? {
        if (tactic == AiTactic.CHAOTIC && Random.nextFloat() < 0.35f) {
            return reachableTargets[Random.nextInt(reachableTargets.size)]
        }

        val scored = reachableTargets.map { target ->
            val dist = source.position.distanceTo(target.position)
            val wallHp = estimateBlockingWallHp(source, target, destructibleBlocks)
            target to scoreTargetForTactic(target, dist, wallHp, incomingFriendly, incomingHostile)
        }.sortedBy { it.second }

        if (scored.isEmpty()) return null
        // Allow occasional tactical variety when 2nd-best target is close in score
        if (scored.size > 1 && (scored[1].second - scored[0].second) < 12f && Random.nextFloat() < 0.25f) {
            return scored[1].first
        }
        return scored[0].first
    }

    /**
     * Lower score = higher priority target.
     */
    private fun scoreTargetForTactic(
        target: Base,
        dist: Float,
        wallHp: Int,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>
    ): Float {
        val effectiveUnits = effectiveEnemyStrength(target, dist, incomingFriendly, incomingHostile)
        val normDist = dist / GameConfig.LOGICAL_HALF_WIDTH
        val isNeutral = target.ownerId == 0
        val isPlayer = target.ownerId == 1

        // Slight priority bonus for larger bases (higher regeneration & cap)
        val typeBonus = when (target.type) {
            BaseType.LARGE -> -8f
            BaseType.MEDIUM -> -2f
            BaseType.SMALL -> 0f
        }

        // Wall penalty (Aggressive minds walls less; Cautious/Opportunist strongly prefer open flanks)
        val wallPenalty = wallHp * when (tactic) {
            AiTactic.AGGRESSIVE -> 0.8f
            AiTactic.CHAOTIC -> 0.7f
            AiTactic.CAUTIOUS -> 2.0f
            AiTactic.OPPORTUNIST -> 1.8f
            else -> 1.3f
        }

        // If our units are already en route and likely to capture it, deprioritize slightly to avoid waste
        val alreadyInbound = incomingFriendly[target.id] ?: 0
        val overkillPenalty = if (alreadyInbound >= target.unitCount + 2) 35f else 0f

        return when (tactic) {
            AiTactic.CLASSIC -> {
                effectiveUnits * 1.5f + normDist * 20f + typeBonus + wallPenalty + overkillPenalty
            }
            AiTactic.AGGRESSIVE -> {
                val enemyFocus = if (!isNeutral) -12f else 6f
                val playerFocus = if (isPlayer) -4f else 0f
                effectiveUnits * 1.15f + normDist * 16f + enemyFocus + playerFocus + typeBonus + wallPenalty + overkillPenalty
            }
            AiTactic.CAUTIOUS -> {
                val neutralPref = if (isNeutral) -10f else 4f
                effectiveUnits * 2.1f + normDist * 24f + neutralPref + typeBonus + wallPenalty + overkillPenalty
            }
            AiTactic.EXPANSIONIST -> {
                val neutralPref = if (isNeutral) -18f else 8f
                val bigBonus = if (target.type == BaseType.LARGE) -14f else typeBonus
                effectiveUnits * 1.4f + normDist * 18f + neutralPref + bigBonus + wallPenalty + overkillPenalty
            }
            AiTactic.OPPORTUNIST -> {
                val thirdPartyFightBonus = if ((incomingHostile[target.id] ?: 0) > 0 && !isNeutral) -12f else 0f
                effectiveUnits * 2.3f + normDist * 14f + thirdPartyFightBonus + typeBonus + wallPenalty + overkillPenalty
            }
            AiTactic.CHAOTIC -> {
                val jitter = (Random.nextFloat() - 0.5f) * 28f
                effectiveUnits * 1.2f + normDist * 15f + jitter + wallPenalty + overkillPenalty
            }
        }
    }

    /**
     * Estimates effective defending strength of [target] by the time our units arrive,
     * accounting for in-flight units and target regeneration during flight time.
     */
    private fun effectiveEnemyStrength(
        target: Base,
        dist: Float,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>
    ): Int {
        val friendlyOnWay = incomingFriendly[target.id] ?: 0
        val hostileOnWay = incomingHostile[target.id] ?: 0
        val expectedRegen = if (target.ownerId != 0 && target.unitCount < target.maxUnits && GameConfig.BASE_SPEED > 0f) {
            val travelMs = (dist / GameConfig.BASE_SPEED) * 1000f
            val regenRate = target.type.regenRateMs.coerceAtLeast(100L).toFloat()
            ((travelMs / regenRate) * GameConfig.AI_TRAVEL_REGEN_FACTOR).toInt()
                .coerceIn(0, (target.maxUnits - target.unitCount).coerceAtLeast(0))
        } else {
            0
        }
        return (target.unitCount + expectedRegen - friendlyOnWay + ceil(hostileOnWay * 0.25f).toInt()).coerceAtLeast(0)
    }

    /**
     * Tactically selects between sending 1/3, 2/3, or all (100%) of the base's units,
     * modulated by the agent's assigned [tactic] and any blocking wall HP.
     */
    private fun chooseAttackRatio(
        source: Base,
        target: Base,
        dist: Float,
        wallHp: Int,
        myBasesCount: Int,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>
    ): Float {
        val available = source.unitCount
        val neededToCapture = effectiveEnemyStrength(target, dist, incomingFriendly, incomingHostile) + wallHp + 2

        val oneThirdUnits = (available * GameConfig.AI_SEND_RATIO_ONE_THIRD).toInt()
        val twoThirdsUnits = (available * GameConfig.AI_SEND_RATIO_TWO_THIRDS).toInt()
        val roll = Random.nextFloat()

        // Chaotic occasionally fires off an unexpected all-in or light poke
        if (tactic == AiTactic.CHAOTIC) {
            return when {
                roll < 0.30f -> GameConfig.AI_SEND_RATIO_ALL
                roll < 0.65f -> GameConfig.AI_SEND_RATIO_TWO_THIRDS
                else -> GameConfig.AI_SEND_RATIO_ONE_THIRD
            }
        }

        // Cautious prefers keeping garrison reserves at home
        if (tactic == AiTactic.CAUTIOUS) {
            return when {
                oneThirdUnits >= neededToCapture -> GameConfig.AI_SEND_RATIO_ONE_THIRD
                twoThirdsUnits >= neededToCapture -> GameConfig.AI_SEND_RATIO_TWO_THIRDS
                else -> GameConfig.AI_SEND_RATIO_ONE_THIRD
            }
        }

        // Opportunist sends the smallest tier that cleanly captures the target
        if (tactic == AiTactic.OPPORTUNIST) {
            return when {
                oneThirdUnits >= neededToCapture -> GameConfig.AI_SEND_RATIO_ONE_THIRD
                twoThirdsUnits >= neededToCapture -> GameConfig.AI_SEND_RATIO_TWO_THIRDS
                available >= neededToCapture -> GameConfig.AI_SEND_RATIO_ALL
                else -> GameConfig.AI_SEND_RATIO_ONE_THIRD
            }
        }

        // Aggressive pushes harder and goes all-in more often
        if (tactic == AiTactic.AGGRESSIVE) {
            return when {
                oneThirdUnits >= neededToCapture ->
                    if (roll < 0.45f) GameConfig.AI_SEND_RATIO_ONE_THIRD else GameConfig.AI_SEND_RATIO_TWO_THIRDS
                twoThirdsUnits >= neededToCapture ->
                    if (roll < 0.45f) GameConfig.AI_SEND_RATIO_ALL else GameConfig.AI_SEND_RATIO_TWO_THIRDS
                else ->
                    if (myBasesCount > 1 || roll < 0.65f) GameConfig.AI_SEND_RATIO_ALL else GameConfig.AI_SEND_RATIO_TWO_THIRDS
            }
        }

        // Classic & Expansionist balanced ratios
        return when {
            oneThirdUnits >= neededToCapture -> {
                if (roll < 0.75f) GameConfig.AI_SEND_RATIO_ONE_THIRD else GameConfig.AI_SEND_RATIO_TWO_THIRDS
            }
            twoThirdsUnits >= neededToCapture -> {
                if (myBasesCount > 1 && roll < 0.30f) GameConfig.AI_SEND_RATIO_ALL else GameConfig.AI_SEND_RATIO_TWO_THIRDS
            }
            available >= neededToCapture -> {
                if (myBasesCount > 1 || roll < 0.65f) GameConfig.AI_SEND_RATIO_ALL else GameConfig.AI_SEND_RATIO_TWO_THIRDS
            }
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
