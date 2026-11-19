package cdev.wargame.entities

import cdev.wargame.core.Vector2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * An impassable polygon region on the battlefield.
 * Units cannot pass through it, and drag tethers crossing it are blocked (shown in red).
 */
class BlockedRegion(
    val id: String,
    val points: List<Vector2>
) {
    fun isValid(): Boolean = points.size >= 3

    /**
     * Ray-casting point-in-polygon test.
     */
    fun containsPoint(p: Vector2): Boolean {
        val n = points.size
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = points[i].x
            val yi = points[i].y
            val xj = points[j].x
            val yj = points[j].y

            val intersects = ((yi > p.y) != (yj > p.y)) &&
                (p.x < (xj - xi) * (p.y - yi) / (yj - yi) + xi)
            if (intersects) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    /**
     * Returns true if the line segment [a] -> [b] intersects any edge of this polygon
     * or lies inside it.
     */
    fun intersectsSegment(a: Vector2, b: Vector2): Boolean {
        val n = points.size
        if (n < 3) return false

        if (containsPoint(a) || containsPoint(b)) return true
        val mid = Vector2((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
        if (containsPoint(mid)) return true

        for (i in 0 until n) {
            val p1 = points[i]
            val p2 = points[(i + 1) % n]
            if (segmentsIntersect(a, b, p1, p2)) {
                return true
            }
        }
        return false
    }

    /**
     * Returns the closest point on the polygon's perimeter to [p] and the distance to that point.
     */
    fun closestPointOnBoundary(p: Vector2): Pair<Vector2, Float> {
        var bestPt = points[0]
        var bestDist = Float.MAX_VALUE
        val n = points.size
        for (i in 0 until n) {
            val a = points[i]
            val b = points[(i + 1) % n]
            val proj = closestPointOnSegment(p, a, b)
            val d = hypot((p.x - proj.x).toDouble(), (p.y - proj.y).toDouble()).toFloat()
            if (d < bestDist) {
                bestDist = d
                bestPt = proj
            }
        }
        return bestPt to bestDist
    }

    companion object {
        private fun closestPointOnSegment(p: Vector2, a: Vector2, b: Vector2): Vector2 {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lenSq = dx * dx + dy * dy
            if (lenSq <= 0.000001f) return a
            val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
            return Vector2(a.x + t * dx, a.y + t * dy)
        }

        private fun cross(o: Vector2, a: Vector2, b: Vector2): Float {
            return (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
        }

        private fun onSegment(a: Vector2, b: Vector2, p: Vector2): Boolean {
            return p.x >= min(a.x, b.x) - 0.0001f &&
                p.x <= max(a.x, b.x) + 0.0001f &&
                p.y >= min(a.y, b.y) - 0.0001f &&
                p.y <= max(a.y, b.y) + 0.0001f
        }

        private fun segmentsIntersect(a1: Vector2, a2: Vector2, b1: Vector2, b2: Vector2): Boolean {
            val d1 = cross(b1, b2, a1)
            val d2 = cross(b1, b2, a2)
            val d3 = cross(a1, a2, b1)
            val d4 = cross(a1, a2, b2)

            if (((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) &&
                ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))
            ) {
                return true
            }
            if (d1 == 0f && onSegment(b1, b2, a1)) return true
            if (d2 == 0f && onSegment(b1, b2, a2)) return true
            if (d3 == 0f && onSegment(a1, a2, b1)) return true
            if (d4 == 0f && onSegment(a1, a2, b2)) return true
            return false
        }
    }
}

