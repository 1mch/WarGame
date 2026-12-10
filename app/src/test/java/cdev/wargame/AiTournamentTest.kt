package cdev.wargame

import cdev.wargame.ai.AiAgent
import cdev.wargame.ai.AiTactic
import cdev.wargame.core.GameEngine
import cdev.wargame.core.GameStatus
import cdev.wargame.levels.LevelData
import cdev.wargame.levels.LevelLoader
import java.io.File
import java.util.Locale
import org.junit.Test

/**
 * Headless PC AI-vs-AI Tournament Simulator running the exact real WarGame physics & AI
 * (GameEngine, AiAgent, SteeringBehavior, CollisionSystem, LevelLoader.parseJson)
 * across all real level*.json maps at ~1000x real-time speed.
 *
 * Run with:
 *   .\gradlew.bat testDebugUnitTest --tests "cdev.wargame.AiTournamentTest"
 */
class AiTournamentTest {

    private data class LoadedMap(
        val index: Int,
        val fileName: String,
        val data: LevelData,
        val factions: List<Int>,
        val hasBlocked: Boolean,
        val hasDestructible: Boolean,
        val hasAttractor: Boolean
    )

    private data class TacticStats(
        var wins: Int = 0,
        var losses: Int = 0,
        var draws: Int = 0,
        var totalWinSec: Double = 0.0
    ) {
        val games: Int get() = wins + losses + draws
        val winRate: Double get() = if (games > 0) (wins * 100.0 / games) else 0.0
        val avgWinSec: Double get() = if (wins > 0) (totalWinSec / wins) else 0.0
    }

    private data class MatchResult(
        val winnerFactionId: Int, // 0 = draw/timeout, >0 = winning faction ownerId
        val elapsedSec: Float
    )

    private fun findLevelsDir(): File {
        val candidates = listOf(
            File("src/main/assets/levels"),
            File("app/src/main/assets/levels")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate assets/levels directory from cwd=${File(".").absolutePath}")
    }

    private fun loadAllMaps(): List<LoadedMap> {
        val dir = findLevelsDir()
        val regex = Regex("^level(\\d+)\\.json$", RegexOption.IGNORE_CASE)
        return dir.listFiles()
            .orEmpty()
            .mapNotNull { file ->
                val idx = regex.matchEntire(file.name)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: return@mapNotNull null
                val data = LevelLoader.parseJson(file.readText(Charsets.UTF_8), defaultName = "Level $idx")
                val factions = data.bases.map { it.ownerId }.filter { it > 0 }.distinct().sorted()
                LoadedMap(
                    index = idx,
                    fileName = file.name,
                    data = data,
                    factions = factions,
                    hasBlocked = data.blockedRegions.isNotEmpty(),
                    hasDestructible = data.destructibleRegions.isNotEmpty(),
                    hasAttractor = data.obstacles.any { it.type.equals("attractor", ignoreCase = true) }
                )
            }
            .sortedBy { it.index }
    }

    private fun runHeadlessMatch(
        engine: GameEngine,
        map: LoadedMap,
        tacticByFaction: Map<Int, AiTactic>,
        maxSimSec: Float = 180f,
        dtMs: Float = 33.333f
    ): MatchResult {
        engine.soundManager.isMuted = true
        engine.loadLevelData(map.data, levelIndex = map.index, startPlaying = true)
        engine.aiAgents.clear()
        for ((factionId, tactic) in tacticByFaction) {
            engine.aiAgents.add(AiAgent(ownerId = factionId, tactic = tactic))
        }

        val maxSteps = ((maxSimSec * 1000f) / dtMs).toInt()
        val isTwoFaction = map.factions.size == 2

        for (step in 0 until maxSteps) {
            engine.update(dtMs)

            if (isTwoFaction) {
                if (engine.status == GameStatus.VICTORY) {
                    return MatchResult(winnerFactionId = 1, elapsedSec = (step + 1) * dtMs / 1000f)
                }
                if (engine.status == GameStatus.DEFEAT) {
                    val other = map.factions.firstOrNull { it != 1 } ?: 2
                    return MatchResult(winnerFactionId = other, elapsedSec = (step + 1) * dtMs / 1000f)
                }
            } else {
                // Multi-faction FFA: keep running even if faction 1 dies, until only 1 active faction remains
                if (engine.status != GameStatus.RUNNING) {
                    engine.status = GameStatus.RUNNING
                }
                if (step % 15 == 0) {
                    val aliveFactions = HashSet<Int>(6)
                    for (b in engine.bases) {
                        if (b.ownerId > 0) aliveFactions.add(b.ownerId)
                    }
                    for (u in engine.units) {
                        if (!u.isDead && u.ownerId > 0) aliveFactions.add(u.ownerId)
                    }
                    if (aliveFactions.size == 1) {
                        return MatchResult(
                            winnerFactionId = aliveFactions.first(),
                            elapsedSec = (step + 1) * dtMs / 1000f
                        )
                    }
                }
            }
        }
        return MatchResult(winnerFactionId = 0, elapsedSec = maxSimSec)
    }

    @Test
    fun runAiTacticTournament() {
        val startWallMs = System.currentTimeMillis()
        val maps = loadAllMaps()
        val maps1v1 = maps.filter { it.factions.size == 2 && it.factions.contains(1) }
        val mapsFfa = maps.filter { it.factions.size >= 3 }

        val tactics = AiTactic.entries
        val overall1v1 = tactics.associateWith { TacticStats() }
        val byCategory = linkedMapOf(
            "Open" to tactics.associateWith { TacticStats() },
            "Blocked" to tactics.associateWith { TacticStats() },
            "Destructible" to tactics.associateWith { TacticStats() },
            "Attractor" to tactics.associateWith { TacticStats() }
        )
        // h2hWins[A][B] = wins of tactic A against tactic B
        val h2hWins = tactics.associateWith { tactics.associateWith { 0 }.toMutableMap() }
        val h2hGames = tactics.associateWith { tactics.associateWith { 0 }.toMutableMap() }
        val mapDraws = HashMap<String, Int>()
        val mapSide1Wins = HashMap<String, Int>()
        val mapTotalGames = HashMap<String, Int>()

        val engine = GameEngine()
        engine.soundManager.isMuted = true

        // 1. Fair 1v1 Round-Robin across all 2-faction maps (both sides swapped for every pair!)
        var total1v1Matches = 0
        for (map in maps1v1) {
            val enemyId = map.factions.first { it != 1 }
            val cats = mutableListOf<String>()
            if (!map.hasBlocked && !map.hasDestructible && !map.hasAttractor) cats.add("Open")
            if (map.hasBlocked) cats.add("Blocked")
            if (map.hasDestructible) cats.add("Destructible")
            if (map.hasAttractor) cats.add("Attractor")

            for (i in tactics.indices) {
                for (j in i + 1 until tactics.size) {
                    val tA = tactics[i]
                    val tB = tactics[j]
                    // Play both side assignments to remove map asymmetry bias
                    val pairings = listOf(
                        (1 to tA) to (enemyId to tB),
                        (1 to tB) to (enemyId to tA)
                    )
                    for ((side1, side2) in pairings) {
                        val res = runHeadlessMatch(
                            engine = engine,
                            map = map,
                            tacticByFaction = mapOf(side1, side2)
                        )
                        total1v1Matches++
                        mapTotalGames[map.fileName] = (mapTotalGames[map.fileName] ?: 0) + 1

                        val tactic1 = side1.second
                        val tactic2 = side2.second
                        h2hGames[tactic1]!![tactic2] = h2hGames[tactic1]!![tactic2]!! + 1
                        h2hGames[tactic2]!![tactic1] = h2hGames[tactic2]!![tactic1]!! + 1

                        when (res.winnerFactionId) {
                            1 -> {
                                mapSide1Wins[map.fileName] = (mapSide1Wins[map.fileName] ?: 0) + 1
                                overall1v1[tactic1]!!.apply { wins++; totalWinSec += res.elapsedSec }
                                overall1v1[tactic2]!!.losses++
                                h2hWins[tactic1]!![tactic2] = h2hWins[tactic1]!![tactic2]!! + 1
                                for (c in cats) {
                                    byCategory[c]!![tactic1]!!.apply { wins++; totalWinSec += res.elapsedSec }
                                    byCategory[c]!![tactic2]!!.losses++
                                }
                            }
                            enemyId -> {
                                overall1v1[tactic2]!!.apply { wins++; totalWinSec += res.elapsedSec }
                                overall1v1[tactic1]!!.losses++
                                h2hWins[tactic2]!![tactic1] = h2hWins[tactic2]!![tactic1]!! + 1
                                for (c in cats) {
                                    byCategory[c]!![tactic2]!!.apply { wins++; totalWinSec += res.elapsedSec }
                                    byCategory[c]!![tactic1]!!.losses++
                                }
                            }
                            else -> {
                                mapDraws[map.fileName] = (mapDraws[map.fileName] ?: 0) + 1
                                overall1v1[tactic1]!!.draws++
                                overall1v1[tactic2]!!.draws++
                                for (c in cats) {
                                    byCategory[c]!![tactic1]!!.draws++
                                    byCategory[c]!![tactic2]!!.draws++
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Multi-Faction FFA Benchmark across all 3+ faction maps (6 rotated seating rounds per map)
        val overallFfa = tactics.associateWith { TacticStats() }
        var totalFfaMatches = 0
        for (map in mapsFfa) {
            for (rot in tactics.indices) {
                val assignment = HashMap<Int, AiTactic>()
                for ((idx, fid) in map.factions.withIndex()) {
                    assignment[fid] = tactics[(rot + idx) % tactics.size]
                }
                val res = runHeadlessMatch(engine = engine, map = map, tacticByFaction = assignment)
                totalFfaMatches++
                if (res.winnerFactionId == 0) {
                    for (t in assignment.values) overallFfa[t]!!.draws++
                } else {
                    val winTactic = assignment[res.winnerFactionId]
                    for ((fid, t) in assignment) {
                        if (fid == res.winnerFactionId) {
                            overallFfa[t]!!.apply { wins++; totalWinSec += res.elapsedSec }
                        } else if (t != winTactic) {
                            overallFfa[t]!!.losses++
                        }
                    }
                }
            }
        }

        engine.soundManager.release()
        val wallSec = (System.currentTimeMillis() - startWallMs) / 1000.0

        // 3. Build crisp Markdown report
        val sb = StringBuilder()
        sb.appendLine("# WarGame AI vs AI Tournament Report")
        sb.appendLine()
        sb.appendLine(
            String.format(
                Locale.US,
                "- **Maps tested:** %d total (%d 1v1 maps, %d multi-faction FFA maps)",
                maps.size, maps1v1.size, mapsFfa.size
            )
        )
        sb.appendLine(
            String.format(
                Locale.US,
                "- **Matches simulated:** %d 1v1 matches + %d FFA matches (completed in **%.2fs**)",
                total1v1Matches, totalFfaMatches, wallSec
            )
        )
        sb.appendLine()

        sb.appendLine("## 1. Overall 1v1 Standings (Side-Swapped Fair Round-Robin)")
        sb.appendLine("| Rank | Tactic | Win% | Wins | Losses | Draws | Avg Win Time |")
        sb.appendLine("|---:|---|---:|---:|---:|---:|---:|")
        overall1v1.entries.sortedByDescending { it.value.winRate }.forEachIndexed { idx, (t, st) ->
            sb.appendLine(
                String.format(
                    Locale.US,
                    "| %d | **%s** | **%.1f%%** | %d | %d | %d | %.1fs |",
                    idx + 1, t.name, st.winRate, st.wins, st.losses, st.draws, st.avgWinSec
                )
            )
        }
        sb.appendLine()

        sb.appendLine("## 2. Head-to-Head 1v1 Matrix (Row Win% vs Column)")
        sb.append("| Tactic \\ vs |")
        for (col in tactics) sb.append(" ${col.name.take(4)} |")
        sb.appendLine()
        sb.append("|---|")
        for (col in tactics) sb.append("---:|")
        sb.appendLine()
        for (row in tactics) {
            sb.append("| **${row.name}** |")
            for (col in tactics) {
                if (row == col) {
                    sb.append(" — |")
                } else {
                    val g = h2hGames[row]!![col]!!
                    val w = h2hWins[row]!![col]!!
                    val pct = if (g > 0) (w * 100.0 / g) else 0.0
                    sb.append(String.format(Locale.US, " %.0f%% |", pct))
                }
            }
            sb.appendLine()
        }
        sb.appendLine()

        sb.appendLine("## 3. 1v1 Win% by Map Type")
        sb.append("| Tactic | Open | Blocked | Destructible | Attractor |")
        sb.appendLine()
        sb.append("|---|---:|---:|---:|---:|")
        sb.appendLine()
        for (t in tactics) {
            sb.append("| **${t.name}** |")
            for (cat in listOf("Open", "Blocked", "Destructible", "Attractor")) {
                val st = byCategory[cat]!![t]!!
                sb.append(
                    if (st.games > 0) String.format(Locale.US, " %.1f%% |", st.winRate) else " — |"
                )
            }
            sb.appendLine()
        }
        sb.appendLine()

        if (mapsFfa.isNotEmpty()) {
            sb.appendLine("## 4. Multi-Faction FFA Standings (${mapsFfa.size} maps, $totalFfaMatches matches)")
            sb.appendLine("| Rank | Tactic | Win% | Wins | Losses | Draws | Avg Win Time |")
            sb.appendLine("|---:|---|---:|---:|---:|---:|---:|")
            overallFfa.entries.sortedByDescending { it.value.winRate }.forEachIndexed { idx, (t, st) ->
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "| %d | **%s** | **%.1f%%** | %d | %d | %d | %.1fs |",
                        idx + 1, t.name, st.winRate, st.wins, st.losses, st.draws, st.avgWinSec
                    )
                )
            }
            sb.appendLine()
        }

        val drawnMaps = mapDraws.entries.sortedByDescending { it.value }
        if (drawnMaps.isNotEmpty()) {
            sb.appendLine("## 5. Maps With Timeouts / Draws (Potential Stalemates)")
            for ((file, d) in drawnMaps) {
                val tot = mapTotalGames[file] ?: d
                sb.appendLine("- `$file`: $d / $tot draws")
            }
            sb.appendLine()
        }

        val asymmetricMaps = mapTotalGames.entries
            .map { (file, tot) ->
                val s1 = mapSide1Wins[file] ?: 0
                val s1Pct = s1 * 100.0 / tot.coerceAtLeast(1)
                Triple(file, s1Pct, tot)
            }
            .filter { it.second >= 75.0 || it.second <= 25.0 }
            .sortedByDescending { kotlin.math.abs(it.second - 50.0) }
        if (asymmetricMaps.isNotEmpty()) {
            sb.appendLine("## 6. Most Asymmetric 1v1 Maps (Side 1 Win%)")
            for ((file, pct, tot) in asymmetricMaps.take(10)) {
                sb.appendLine(String.format(Locale.US, "- `$file`: Side 1 won **%.0f%%** (%d matches)", pct, tot))
            }
            sb.appendLine()
        }

        val report = sb.toString()
        println(report)

        // Persist report to tools/ai_tournament_report.md for easy reading
        val reportFile = if (File("tools").isDirectory) {
            File("tools/ai_tournament_report.md")
        } else {
            File("../tools/ai_tournament_report.md")
        }
        reportFile.parentFile?.mkdirs()
        reportFile.writeText(report, Charsets.UTF_8)
    }
}
