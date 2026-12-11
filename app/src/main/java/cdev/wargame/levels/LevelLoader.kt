package cdev.wargame.levels

import android.content.Context
import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

object LevelLoader {

    const val TOTAL_LEVELS = 46
    private val levelFileRegex = Regex("^level(\\d+)\\.json$", RegexOption.IGNORE_CASE)
    private val nameFieldRegex = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"")
    private val missionPrefixRegex = Regex("^Mission\\s+\\d+\\s*:\\s*", RegexOption.IGNORE_CASE)

    @Volatile private var cachedAvailableIndices: List<Int>? = null
    @Volatile private var cachedLevelSummaries: List<Pair<Int, String>>? = null

    /**
     * Returns all available level indices discovered in `assets/levels/level*.json` (cached in memory).
     */
    fun getAvailableLevelIndices(context: Context): List<Int> {
        cachedAvailableIndices?.let { return it }
        val result = try {
            val files = context.assets.list("levels") ?: emptyArray()
            val indices = files.mapNotNull { fileName ->
                levelFileRegex.matchEntire(fileName)?.groupValues?.getOrNull(1)?.toIntOrNull()
            }.sorted()
            indices.ifEmpty { (1..TOTAL_LEVELS).toList() }
        } catch (_: Exception) {
            (1..TOTAL_LEVELS).toList()
        }
        cachedAvailableIndices = result
        return result
    }

    /**
     * Fast cached list of (levelIndex, levelName) for Level Select without parsing full level geometry.
     */
    fun getLevelSummaries(context: Context): List<Pair<Int, String>> {
        cachedLevelSummaries?.let { return it }
        val indices = getAvailableLevelIndices(context)
        val buf = ByteArray(256)
        val list = indices.map { idx ->
            val name = try {
                context.assets.open("levels/level$idx.json").use { stream ->
                    val read = stream.read(buf)
                    val head = if (read > 0) String(buf, 0, read, Charsets.UTF_8) else ""
                    val raw = nameFieldRegex.find(head)?.groupValues?.getOrNull(1)
                        ?: loadLevel(context, idx).name
                    raw.replace(missionPrefixRegex, "").trim().ifEmpty { "Level $idx" }
                }
            } catch (_: Exception) {
                "Level $idx"
            }
            idx to name
        }
        cachedLevelSummaries = list
        return list
    }

    /**
     * Picks a random level index using weighted probability based on each level's `weight`
     * (default [GameConfig.DEFAULT_LEVEL_WEIGHT] = 100), avoiding [excludeIndex] so the same
     * map is not picked twice in a row.
     */
    fun pickRandomLevelIndex(context: Context, excludeIndex: Int? = null): Int {
        val allIndices = getAvailableLevelIndices(context)
        if (allIndices.size <= 1) return allIndices.firstOrNull() ?: 1

        val candidates = allIndices.filter { it != excludeIndex }.ifEmpty { allIndices }
        val weightedCandidates = candidates.map { idx ->
            val weight = try {
                loadLevel(context, idx).weight.coerceAtLeast(0)
            } catch (_: Exception) {
                GameConfig.DEFAULT_LEVEL_WEIGHT
            }
            idx to weight
        }

        val totalWeight = weightedCandidates.sumOf { it.second }
        if (totalWeight <= 0) {
            return candidates[Random.nextInt(candidates.size)]
        }

        var roll = Random.nextInt(totalWeight)
        for ((idx, weight) in weightedCandidates) {
            if (roll < weight) {
                return idx
            }
            roll -= weight
        }
        return weightedCandidates.last().first
    }

    /**
     * Loads a level exclusively from JSON assets (`assets/levels/level<levelIndex>.json`).
     * Coordinate system:
     *   Center = (0, 0)
     *   X axis = -175 (left) .. +175 (right)
     *   Y axis = -300 (top)  .. +300 (bottom)
     */
    fun loadLevel(context: Context, levelIndex: Int): LevelData {
        val fileName = "levels/level$levelIndex.json"
        context.assets.open(fileName).use { stream ->
            val jsonStr = stream.bufferedReader().use { it.readText() }
            return parseJson(jsonStr)
        }
    }

    fun parseJson(jsonStr: String, defaultName: String = "Operation"): LevelData {
        val root = JSONObject(jsonStr)
        val rawName = root.optString("name", defaultName)
        // Strip any "Mission X:" prefix if present
        val cleanName = rawName.replace(Regex("^Mission\\s+\\d+\\s*:\\s*", RegexOption.IGNORE_CASE), "").trim()
        val weight = root.optInt("weight", GameConfig.DEFAULT_LEVEL_WEIGHT).coerceAtLeast(0)
        val starTime2Sec = root.optDouble("starTime2Sec", GameConfig.DEFAULT_STAR_TIME_2_SEC.toDouble()).toFloat().coerceAtLeast(1f)
        val starTime3Sec = root.optDouble("starTime3Sec", GameConfig.DEFAULT_STAR_TIME_3_SEC.toDouble()).toFloat().coerceIn(1f, starTime2Sec)
        val shieldMoves1 = root.optInt("shieldMoves1", GameConfig.DEFAULT_SHIELD_MOVES_1).coerceAtLeast(1)
        val shieldMoves2 = root.optInt("shieldMoves2", GameConfig.DEFAULT_SHIELD_MOVES_2).coerceIn(1, shieldMoves1)
        val shieldMoves3 = root.optInt("shieldMoves3", GameConfig.DEFAULT_SHIELD_MOVES_3).coerceIn(1, shieldMoves2)

        val basesList = mutableListOf<BaseDef>()
        val basesArray = root.optJSONArray("bases")
        if (basesArray != null) {
            for (i in 0 until basesArray.length()) {
                val b = basesArray.getJSONObject(i)
                val regionPts = parseRegion(b.optJSONArray("region"))
                basesList.add(
                    BaseDef(
                        id = b.optString("id", "b$i"),
                        x = b.getDouble("x").toFloat(),
                        y = b.getDouble("y").toFloat(),
                        ownerId = b.getInt("ownerId"),
                        initialUnits = b.getInt("initialUnits"),
                        type = b.optString("type", "medium"),
                        region = regionPts
                    )
                )
            }
        }

        val obsList = mutableListOf<ObstacleDef>()
        val obsArray = root.optJSONArray("obstacles")
        if (obsArray != null) {
            for (i in 0 until obsArray.length()) {
                val o = obsArray.getJSONObject(i)
                obsList.add(
                    ObstacleDef(
                        id = o.optString("id", "obs$i"),
                        x = o.getDouble("x").toFloat(),
                        y = o.getDouble("y").toFloat(),
                        radius = o.optDouble("radius", 13.0).toFloat(),
                        type = o.optString("type", "rock")
                    )
                )
            }
        }

        val blockedList = mutableListOf<BlockedRegionDef>()
        val blockedArray = root.optJSONArray("blockedRegions")
        if (blockedArray != null) {
            for (i in 0 until blockedArray.length()) {
                val br = blockedArray.getJSONObject(i)
                val pts = parseRegion(br.optJSONArray("points"))
                if (pts.size >= 3) {
                    blockedList.add(
                        BlockedRegionDef(
                            id = br.optString("id", "blk$i"),
                            points = pts
                        )
                    )
                }
            }
        }

        val destructibleList = mutableListOf<DestructibleRegionDef>()
        val destructibleArray = root.optJSONArray("destructibleRegions")
        if (destructibleArray != null) {
            for (i in 0 until destructibleArray.length()) {
                val dr = destructibleArray.getJSONObject(i)
                val pts = parseRegion(dr.optJSONArray("points"))
                if (pts.size >= 3) {
                    val rx = dr.optDouble("x", 0.0).toFloat()
                    val ry = dr.optDouble("y", 0.0).toFloat()
                    val hp = dr.optInt("hp", GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_HP).coerceAtLeast(1)
                    val angle = dr.optDouble("angle", 0.0).toFloat()
                    val blockSize = if (dr.has("blockSize") && !dr.isNull("blockSize")) {
                        dr.optDouble("blockSize", -1.0).toFloat().takeIf { it > 0f }
                    } else null
                    val gap = if (dr.has("gap") && !dr.isNull("gap")) {
                        dr.optDouble("gap", -1.0).toFloat().takeIf { it >= 0f }
                    } else null
                    destructibleList.add(
                        DestructibleRegionDef(
                            id = dr.optString("id", "dst$i"),
                            x = rx,
                            y = ry,
                            points = pts,
                            hp = hp,
                            angle = angle,
                            blockSize = blockSize,
                            gap = gap,
                            alignX = dr.optString("alignX", GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X),
                            alignY = dr.optString("alignY", GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y),
                            originMode = dr.optString("originMode", GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE),
                            staggerAxis = dr.optString("staggerAxis", GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS),
                            staggerParity = dr.optString("staggerParity", GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY)
                        )
                    )
                }
            }
        }

        return LevelData(
            name = cleanName,
            weight = weight,
            starTime2Sec = starTime2Sec,
            starTime3Sec = starTime3Sec,
            shieldMoves1 = shieldMoves1,
            shieldMoves2 = shieldMoves2,
            shieldMoves3 = shieldMoves3,
            bases = basesList,
            obstacles = obsList,
            blockedRegions = blockedList,
            destructibleRegions = destructibleList
        )
    }

    private fun parseRegion(regionArray: JSONArray?): List<Vector2> {
        if (regionArray == null || regionArray.length() < 3) return emptyList()
        val points = mutableListOf<Vector2>()
        for (i in 0 until regionArray.length()) {
            val item = regionArray.get(i)
            when (item) {
                is JSONObject -> {
                    val rx = item.optDouble("x", 0.0).toFloat()
                    val ry = item.optDouble("y", 0.0).toFloat()
                    points.add(Vector2(rx, ry))
                }
                is JSONArray -> {
                    if (item.length() >= 2) {
                        val rx = item.optDouble(0, 0.0).toFloat()
                        val ry = item.optDouble(1, 0.0).toFloat()
                        points.add(Vector2(rx, ry))
                    }
                }
            }
        }
        return points
    }
}
