package cdev.wargame.ai

import cdev.wargame.core.GameConfig
import cdev.wargame.entities.Base
import cdev.wargame.entities.BaseType
import cdev.wargame.entities.Unit
import kotlin.math.ceil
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

    fun update(
        dtMs: Float,
        allBases: List<Base>,
        allUnits: List<Unit> = emptyList(),
        reachableBasesById: Map<String, List<Base>> = emptyMap()
    ) {
        decisionTimer += dtMs
        if (decisionTimer < nextDecisionInterval) return

        decisionTimer = 0f
        nextDecisionInterval = computeNextInterval()

        // 1. Gather owned bases
        val myBases = allBases.filter { it.ownerId == ownerId }
        if (myBases.isEmpty()) return

        // If we already own every base on the map, nothing to do
        if (myBases.size == allBases.size) return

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

        // 3. Defense check: reinforce any owned base threatened by incoming hostile waves
        if (tryDefendThreatenedBase(myBases, incomingFriendly, incomingHostile, reachableBasesById)) {
            return
        }

        val minAttackUnits = minUnitsToAttack()

        // 4. Opportunistic / Coordinated Multi-Base Attack
        val coordinatedChance = when (tactic) {
            AiTactic.AGGRESSIVE -> 0.55f
            AiTactic.OPPORTUNIST -> 0.50f
            AiTactic.CLASSIC -> 0.30f
            AiTactic.EXPANSIONIST -> 0.25f
            AiTactic.CAUTIOUS -> 0.35f
            AiTactic.CHAOTIC -> 0.40f
        }
        if (myBases.size >= 2 && Random.nextFloat() < coordinatedChance) {
            if (tryCoordinatedAttack(myBases, allBases, incomingFriendly, incomingHostile, reachableBasesById, minAttackUnits)) {
                return
            }
        }

        // 5. Rear-to-frontline supply (if a strong base is in the rear or capped out, feed a frontline base)
        val supplyChance = when (tactic) {
            AiTactic.CAUTIOUS -> 0.65f
            AiTactic.EXPANSIONIST -> 0.45f
            AiTactic.CLASSIC -> 0.35f
            AiTactic.OPPORTUNIST -> 0.30f
            AiTactic.AGGRESSIVE -> 0.20f
            AiTactic.CHAOTIC -> 0.15f
        }
        if (myBases.size >= 2 && Random.nextFloat() < supplyChance) {
            if (tryReinforceFrontline(myBases, allBases, reachableBasesById, minAttackUnits)) {
                return
            }
        }

        // 6. Standard single-base tactical attack
        val readyBases = myBases.filter { it.unitCount >= minAttackUnits }
        if (readyBases.isEmpty()) return

        // Choose acting base (Chaotic picks randomly among ready bases; others favor strongest with slight variety)
        val attacker = if (tactic == AiTactic.CHAOTIC) {
            readyBases[Random.nextInt(readyBases.size)]
        } else {
            val sorted = readyBases.sortedByDescending { it.unitCount }
            if (sorted.size > 1 && Random.nextFloat() < 0.25f) sorted[1] else sorted[0]
        }

        val candidates = reachableBasesById[attacker.id] ?: allBases
        val reachableTargets = candidates.filter { it.ownerId != ownerId }
        if (reachableTargets.isEmpty()) {
            // Completely cut off from enemy/neutral targets -> push units to a reachable friendly base instead
            tryReinforceFrontline(myBases, allBases, reachableBasesById, minAttackUnits)
            return
        }

        val targetBase = selectTarget(attacker, reachableTargets, incomingFriendly, incomingHostile) ?: return

        // Cautious AI refuses suicidal attacks unless it has a clear advantage (or base is nearly full)
        if (tactic == AiTactic.CAUTIOUS) {
            val effectiveTargetUnits = effectiveEnemyStrength(targetBase, incomingFriendly, incomingHostile)
            val nearlyFull = attacker.unitCount >= (attacker.maxUnits * 0.85f).toInt()
            if (!nearlyFull && attacker.unitCount < effectiveTargetUnits + 3) {
                return
            }
        }

        val attackRatio = chooseAttackRatio(attacker, targetBase, myBases.size, incomingFriendly, incomingHostile)
        attacker.sendUnitsTo(targetBase, ratio = attackRatio)
    }

    /**
     * Checks if any owned base is about to fall to incoming hostile units, and dispatches
     * reinforcements from the best reachable friendly base.
     */
    private fun tryDefendThreatenedBase(
        myBases: List<Base>,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>,
        reachableBasesById: Map<String, List<Base>>
    ): Boolean {
        val defenseChance = when (tactic) {
            AiTactic.CAUTIOUS -> 0.92f
            AiTactic.CLASSIC -> 0.70f
            AiTactic.OPPORTUNIST -> 0.65f
            AiTactic.EXPANSIONIST -> 0.55f
            AiTactic.AGGRESSIVE -> 0.35f
            AiTactic.CHAOTIC -> 0.30f
        }
        if (Random.nextFloat() > defenseChance) return false

        val threatened = myBases.filter { base ->
            val hostile = incomingHostile[base.id] ?: 0
            val friendly = incomingFriendly[base.id] ?: 0
            hostile > 0 && (hostile + GameConfig.AI_DEFENSE_THREAT_MARGIN >= base.unitCount + friendly)
        }.maxByOrNull { base ->
            (incomingHostile[base.id] ?: 0) - base.unitCount
        } ?: return false

        val deficit = ((incomingHostile[threatened.id] ?: 0) - (threatened.unitCount + (incomingFriendly[threatened.id] ?: 0)) + 4)
            .coerceAtLeast(3)

        // Find a reachable friendly base that is not itself critically threatened and has spare units
        val helper = myBases
            .filter { candidate ->
                if (candidate === threatened) return@filter false
                val reach = reachableBasesById[candidate.id]
                if (reach != null && !reach.contains(threatened)) return@filter false
                val ownHostile = incomingHostile[candidate.id] ?: 0
                candidate.unitCount > ownHostile + 5
            }
            .minByOrNull { candidate ->
                candidate.position.distanceTo(threatened.position) - candidate.unitCount * 2.5f
            } ?: return false

        val ratio = (deficit.toFloat() / helper.unitCount.toFloat()).coerceIn(
            GameConfig.AI_SEND_RATIO_ONE_THIRD,
            if (tactic == AiTactic.CAUTIOUS) GameConfig.AI_SEND_RATIO_TWO_THIRDS else GameConfig.AI_SEND_RATIO_ALL
        )
        helper.sendUnitsTo(threatened, ratio = ratio)
        return true
    }

    /**
     * Coordinates 2..N reachable bases to attack the same high-value or well-defended target simultaneously.
     */
    private fun tryCoordinatedAttack(
        myBases: List<Base>,
        allBases: List<Base>,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>,
        reachableBasesById: Map<String, List<Base>>,
        minAttackUnits: Int
    ): Boolean {
        val readyBases = myBases.filter { it.unitCount >= minAttackUnits }
        if (readyBases.size < 2) return false

        val foreignBases = allBases.filter { it.ownerId != ownerId }
        if (foreignBases.isEmpty()) return false

        // Score potential targets reachable by at least 2 ready bases
        var bestTarget: Base? = null
        var bestAttackers: List<Base> = emptyList()
        var bestScore = Float.MAX_VALUE

        for (target in foreignBases) {
            val capable = readyBases.filter { base ->
                val reach = reachableBasesById[base.id]
                reach == null || reach.contains(target)
            }.sortedByDescending { it.unitCount }
                .take(GameConfig.AI_COORDINATED_MAX_BASES)

            if (capable.size < 2) continue

            val combinedPower = capable.sumOf { (it.unitCount * GameConfig.AI_SEND_RATIO_TWO_THIRDS).toInt() }
            val needed = effectiveEnemyStrength(target, incomingFriendly, incomingHostile) + 2
            if (combinedPower < needed) continue

            // Avoid overkill coordination if a single base could easily take it alone (except Aggressive/Chaotic)
            val singleBest = (capable[0].unitCount * GameConfig.AI_SEND_RATIO_TWO_THIRDS).toInt()
            if (singleBest >= needed + 4 && tactic != AiTactic.AGGRESSIVE && tactic != AiTactic.CHAOTIC) continue

            val avgDist = capable.map { it.position.distanceTo(target.position) }.average().toFloat()
            val score = scoreTargetForTactic(target, avgDist, incomingFriendly, incomingHostile)
            if (score < bestScore) {
                bestScore = score
                bestTarget = target
                bestAttackers = capable
            }
        }

        val target = bestTarget ?: return false
        val ratio = when (tactic) {
            AiTactic.AGGRESSIVE -> GameConfig.AI_SEND_RATIO_TWO_THIRDS
            AiTactic.CAUTIOUS -> GameConfig.AI_SEND_RATIO_ONE_THIRD
            AiTactic.CHAOTIC -> if (Random.nextBoolean()) GameConfig.AI_SEND_RATIO_ALL else GameConfig.AI_SEND_RATIO_TWO_THIRDS
            else -> GameConfig.AI_SEND_RATIO_TWO_THIRDS
        }
        for (attacker in bestAttackers) {
            attacker.sendUnitsTo(target, ratio = ratio)
        }
        return true
    }

    /**
     * Sends units from rear/cut-off or nearly-full bases forward to a frontline friendly base.
     */
    private fun tryReinforceFrontline(
        myBases: List<Base>,
        allBases: List<Base>,
        reachableBasesById: Map<String, List<Base>>,
        minAttackUnits: Int
    ): Boolean {
        val foreignBases = allBases.filter { it.ownerId != ownerId }
        if (foreignBases.isEmpty()) return false

        // Compute nearest foreign distance for each owned base
        val distToFront = HashMap<String, Float>()
        for (b in myBases) {
            val reach = reachableBasesById[b.id] ?: allBases
            val nearestForeign = reach.filter { it.ownerId != ownerId }
                .minOfOrNull { b.position.distanceTo(it.position) }
            distToFront[b.id] = nearestForeign ?: Float.MAX_VALUE
        }

        val rearCandidate = myBases
            .filter { b ->
                val isCutOff = (distToFront[b.id] ?: Float.MAX_VALUE) == Float.MAX_VALUE
                val fillRatio = b.unitCount.toFloat() / b.maxUnits.toFloat().coerceAtLeast(1f)
                (isCutOff && b.unitCount >= minAttackUnits) ||
                    (fillRatio >= GameConfig.AI_REAR_SUPPLY_MIN_FILL_RATIO && b.unitCount >= minAttackUnits)
            }
            .maxByOrNull { it.unitCount } ?: return false

        val rearDist = distToFront[rearCandidate.id] ?: Float.MAX_VALUE
        val reach = reachableBasesById[rearCandidate.id] ?: allBases
        val frontlineBuddy = reach
            .filter { it.ownerId == ownerId && it !== rearCandidate }
            .filter { buddy ->
                val buddyDist = distToFront[buddy.id] ?: Float.MAX_VALUE
                buddyDist < rearDist && buddy.unitCount < buddy.maxUnits - 3
            }
            .minByOrNull { distToFront[it.id] ?: Float.MAX_VALUE } ?: return false

        val ratio = if (rearDist == Float.MAX_VALUE) GameConfig.AI_SEND_RATIO_TWO_THIRDS else GameConfig.AI_SEND_RATIO_ONE_THIRD
        rearCandidate.sendUnitsTo(frontlineBuddy, ratio = ratio)
        return true
    }

    /**
     * Selects the best target from [reachableTargets] based on this agent's [tactic].
     */
    private fun selectTarget(
        source: Base,
        reachableTargets: List<Base>,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>
    ): Base? {
        if (tactic == AiTactic.CHAOTIC && Random.nextFloat() < 0.35f) {
            return reachableTargets[Random.nextInt(reachableTargets.size)]
        }

        return reachableTargets.minByOrNull { target ->
            val dist = source.position.distanceTo(target.position)
            scoreTargetForTactic(target, dist, incomingFriendly, incomingHostile)
        }
    }

    /**
     * Lower score = higher priority target.
     */
    private fun scoreTargetForTactic(
        target: Base,
        dist: Float,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>
    ): Float {
        val effectiveUnits = effectiveEnemyStrength(target, incomingFriendly, incomingHostile)
        val normDist = dist / GameConfig.LOGICAL_HALF_WIDTH
        val isNeutral = target.ownerId == 0
        val isPlayer = target.ownerId == 1

        // Slight priority bonus for larger bases (higher regeneration & cap)
        val typeBonus = when (target.type) {
            BaseType.LARGE -> -8f
            BaseType.MEDIUM -> -2f
            BaseType.SMALL -> 0f
        }

        // If our units are already en route and likely to capture it, deprioritize slightly to avoid waste
        val alreadyInbound = incomingFriendly[target.id] ?: 0
        val overkillPenalty = if (alreadyInbound >= target.unitCount + 2) 35f else 0f

        return when (tactic) {
            AiTactic.CLASSIC -> {
                effectiveUnits * 1.5f + normDist * 20f + typeBonus + overkillPenalty
            }
            AiTactic.AGGRESSIVE -> {
                val enemyFocus = if (!isNeutral) -12f else 6f
                val playerFocus = if (isPlayer) -4f else 0f
                effectiveUnits * 1.15f + normDist * 16f + enemyFocus + playerFocus + typeBonus + overkillPenalty
            }
            AiTactic.CAUTIOUS -> {
                val neutralPref = if (isNeutral) -10f else 4f
                effectiveUnits * 2.1f + normDist * 24f + neutralPref + typeBonus + overkillPenalty
            }
            AiTactic.EXPANSIONIST -> {
                val neutralPref = if (isNeutral) -18f else 8f
                val bigBonus = if (target.type == BaseType.LARGE) -14f else typeBonus
                effectiveUnits * 1.4f + normDist * 18f + neutralPref + bigBonus + overkillPenalty
            }
            AiTactic.OPPORTUNIST -> {
                // Loves weakened targets or bases currently under attack by another faction
                val thirdPartyFightBonus = if ((incomingHostile[target.id] ?: 0) > 0 && !isNeutral) -12f else 0f
                effectiveUnits * 2.3f + normDist * 14f + thirdPartyFightBonus + typeBonus + overkillPenalty
            }
            AiTactic.CHAOTIC -> {
                val jitter = (Random.nextFloat() - 0.5f) * 28f
                effectiveUnits * 1.2f + normDist * 15f + jitter + overkillPenalty
            }
        }
    }

    private fun effectiveEnemyStrength(
        target: Base,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>
    ): Int {
        val friendlyOnWay = incomingFriendly[target.id] ?: 0
        val hostileOnWay = incomingHostile[target.id] ?: 0
        // If hostile units belong to target's owner, they reinforce; simplified as slight extra buffer
        return (target.unitCount - friendlyOnWay + ceil(hostileOnWay * 0.25f).toInt()).coerceAtLeast(0)
    }

    /**
     * Tactically selects between sending 1/3, 2/3, or all (100%) of the base's units,
     * modulated by the agent's assigned [tactic].
     */
    private fun chooseAttackRatio(
        source: Base,
        target: Base,
        myBasesCount: Int,
        incomingFriendly: Map<String, Int>,
        incomingHostile: Map<String, Int>
    ): Float {
        val available = source.unitCount
        val neededToCapture = effectiveEnemyStrength(target, incomingFriendly, incomingHostile) + 2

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
