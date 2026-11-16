package cdev.wargame.levels

import android.content.Context
import cdev.wargame.core.Vector2
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

object LevelLoader {

    const val TOTAL_LEVELS = 11

    /**
     * Picks a random level index in 1..TOTAL_LEVELS, avoiding [excludeIndex] so the same map
     * is not picked twice in a row.
     */
    fun pickRandomLevelIndex(excludeIndex: Int? = null): Int {
        if (TOTAL_LEVELS <= 1) return 1
        val candidates = (1..TOTAL_LEVELS).filter { it != excludeIndex }
        return candidates[Random.nextInt(candidates.size)]
    }

    /**
     * Loads a level exclusively from JSON assets (`assets/levels/level<levelIndex>.json`).
     * Coordinate system:
     *   Center = (0, 0)
     *   X axis = -175 (left) .. +175 (right)
     *   Y axis = -300 (top)  .. +300 (bottom)
     */
    fun loadLevel(context: Context, levelIndex: Int): LevelData {
        val safeIndex = levelIndex.coerceIn(1, TOTAL_LEVELS)
        val fileName = "levels/level$safeIndex.json"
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

        return LevelData(cleanName, basesList, obsList)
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
