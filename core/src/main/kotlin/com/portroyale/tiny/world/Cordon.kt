package com.portroyale.tiny.world

import com.badlogic.gdx.math.Vector2
import java.util.PriorityQueue
import kotlin.math.abs

/** How far the besiegers lie from the quay, by water and not as the gull flies: half as far again as the
 *  harbour's safe water reaches, and well within sight of whatever tries to come in. */
private const val CORDON_RANGE = 120f
/** A post may be a little nearer than that, and a good deal further where the coast will have it so. */
private const val NEARER = 10f
private const val FURTHER = 35f
/** How deep a second row behind them is, and how many of those there may be. */
private const val ROW = 45f
private const val ROWS_BEHIND = 3
/** They lie all round a town if no two neighbours leave a gap wider than this between them, in degrees; and then no
 *  further from it than this. */
private const val RING_GAP = 160f
private const val RING_REACH = 102f
/** Nobody lies nearer to the next ship than this. */
private const val ELBOW_ROOM = 44f
/** Cells of water a post needs round it. */
private const val POST_CLEARANCE = 2
/** How far off the town, by water, the squadron gathers that comes to relieve it. */
private const val MUSTER_NEAREST = 270f
private const val MUSTER_FURTHEST = 370f
/** The line in which they fire on the town: straight off it, near enough for every gun to tell. */
private const val LINE_NEAREST = 34f
private const val LINE_FURTHEST = 78f
private const val LINE_REACH = 120f
private const val LINE_SPACING = 30f
private const val LINE_SPACING_LEAST = 22f
/** The grid the water is measured on: the pathfinder's own. */
private const val CELL = 10f

/**
 * Where pirates lie off a town.
 *
 * They used to sail to and fro between random points of a circle round it, half the time behind the
 * island, and the way in lay open. Now each has a post on the way in, and the measure of how far out that
 * is is the way by water: off a bay or a coast the posts make an arc across the mouth, round a small
 * island they make a ring, and in a narrow channel two lie in it and the rest behind them. One rule for
 * all of them.
 */
internal object Cordon {

    /** [count] posts off [town], the most important first: on the way most ships come, and then wherever
     *  they are worst watched. Where a narrow channel has no room for all of them the rest lie behind, in a
     *  second row. */
    fun posts(town: ResolvedPort, ports: List<ResolvedPort>, map: WorldMap, count: Int): List<Vector2> {
        val outermost = CORDON_RANGE + FURTHER + ROW * ROWS_BEHIND
        val water = Water(map, town.approachPoint, outermost + CELL * 2)
        val crossings = ports.filter { it !== town }.mapNotNull { crossing(it, town, map, water) }
        val posts = ArrayList<Vector2>()
        var sites = water.cells { by -> by in CORDON_RANGE - NEARER..CORDON_RANGE + FURTHER }
        for (row in 0..ROWS_BEHIND) {
            if (row > 0) sites = water.cells { by -> by > CORDON_RANGE + FURTHER + ROW * (row - 1) && by <= CORDON_RANGE + FURTHER + ROW * row }
            fill(posts, sites.filter { at -> isAtSea(at, ports, map) }, crossings, count)
            if (posts.size >= count) break
        }
        return if (isRing(posts, town)) drawnIn(posts, town, ports, map, water) else posts
    }

    /** Whether they lie on every side of [town]: a small island, and not a coast. */
    private fun isRing(posts: List<Vector2>, town: ResolvedPort): Boolean {
        val bearings = posts.map { (Vector2(it).sub(town.worldPos).angleDeg() + 360f) % 360f }.sorted()
        if (bearings.size < 3) return false
        return maxOf(bearings.zipWithNext { a, b -> b - a }.max(), bearings.first() + 360f - bearings.last()) < RING_GAP
    }

    /** The same ring, drawn in as near to the harbour as it may be. On the far side of a wide one they are too
     *  far off to come to the help of whoever is attacked, and a squadron would beat them one by one. */
    private fun drawnIn(posts: List<Vector2>, town: ResolvedPort, ports: List<ResolvedPort>, map: WorldMap, water: Water): List<Vector2> {
        val near = water.cells { true }.filter { it.dst(town.worldPos) <= RING_REACH && isAtSea(it, ports, map) }
        val ring = ArrayList<Vector2>()
        for (post in posts) {
            val nearer = Vector2(post).sub(town.worldPos).nor().scl(WorldScale.PORT_SAFE_RADIUS + 8f).add(town.worldPos)
            ring += near.filter { site -> ring.all { it.dst(site) >= ELBOW_ROOM } }.minByOrNull { it.dst(nearer) } ?: post
        }
        return ring
    }

    private fun isAtSea(at: Vector2, ports: List<ResolvedPort>, map: WorldMap): Boolean =
        map.clearanceCellsAt(at.x, at.y) >= POST_CLEARANCE && ports.none { it.worldPos.dst(at) < WorldScale.PORT_SAFE_RADIUS + 6f }

    private fun fill(posts: MutableList<Vector2>, sites: List<Vector2>, crossings: List<Vector2>, count: Int) {
        while (posts.size < count) {
            val free = sites.filter { site -> posts.all { it.dst(site) >= ELBOW_ROOM } }
            posts += free.minByOrNull { site ->
                val unwatched = crossings.fold(0f) { sum, at ->
                    val nearest = minOf(at.dst(site), posts.minOfOrNull { it.dst(at) } ?: Float.MAX_VALUE)
                    sum + nearest * nearest
                }
                // When every way in is watched alike, where the water is widest open.
                unwatched - (posts.minOfOrNull { it.dst(site) } ?: 0f) * 0.01f
            } ?: return
        }
    }

    /** Where the way from [from] to [town] crosses the cordon. */
    private fun crossing(from: ResolvedPort, town: ResolvedPort, map: WorldMap, water: Water): Vector2? {
        val way = listOf(from.approachPoint) + (map.findPath(from.approachPoint, town.approachPoint) ?: return null)
        for ((one, next) in way.zipWithNext().asReversed()) {
            val steps = (one.dst(next) / 5f).toInt().coerceAtLeast(1)
            for (step in steps downTo 0) {
                val at = Vector2(one).lerp(next, step.toFloat() / steps)
                if (water.sailingTo(at) >= CORDON_RANGE) return at
            }
        }
        return null
    }

    /** [count] places in a line off [town] from which to fire on it, the middle of it first. */
    fun line(town: ResolvedPort, map: WorldMap, count: Int): List<Vector2> {
        val water = Water(map, town.approachPoint, LINE_REACH + CELL * 2)
        val sites = water.cells { by -> by <= LINE_REACH }
            .filter { it.dst(town.worldPos) in LINE_NEAREST..LINE_FURTHEST && map.clearanceCellsAt(it.x, it.y) >= 1 }
            .sortedBy { abs(it.dst(town.worldPos) - 46f) + it.dst(town.approachPoint) * 0.4f }
        for (spacing in listOf(LINE_SPACING, LINE_SPACING_LEAST)) {
            val line = ArrayList<Vector2>()
            for (site in sites) if (line.size < count && line.all { it.dst(site) >= spacing }) line += site
            if (line.size >= count || spacing == LINE_SPACING_LEAST) return line
        }
        return emptyList()
    }

    /** Where a squadron gathers before it goes in: at sea, some way off [town] by water and clear of every harbour,
     *  as near as may be to [near]. */
    fun muster(town: ResolvedPort, ports: List<ResolvedPort>, map: WorldMap, near: Vector2): Vector2? {
        val water = Water(map, town.approachPoint, MUSTER_FURTHEST + CELL * 2)
        return water.cells { by -> by in MUSTER_NEAREST..MUSTER_FURTHEST }.filter { at ->
            map.clearanceCellsAt(at.x, at.y) >= POST_CLEARANCE && at.dst(town.worldPos) > MUSTER_NEAREST * 0.75f &&
                ports.none { it.worldPos.dst(at) < WorldScale.PORT_SAFE_RADIUS + 25f }
        }.minByOrNull { it.dst(near) }
    }

    /** How far it is by water from [to] to everywhere within [reach] of it. */
    private class Water(private val map: WorldMap, to: Vector2, private val reach: Float) {
        private val half = (reach / CELL).toInt()
        private val wide = half * 2 + 1
        private val left = (to.x / CELL).toInt() - half
        private val bottom = (to.y / CELL).toInt() - half
        private val sailing = FloatArray(wide * wide) { Float.MAX_VALUE }

        init {
            val next = PriorityQueue<Pair<Float, Int>>(compareBy { it.first })
            val start = half * wide + half
            sailing[start] = 0f
            next.add(0f to start)
            while (next.isNotEmpty()) {
                val (so, cell) = next.poll()
                if (so > sailing[cell] || so > reach) continue
                for (dy in -1..1) for (dx in -1..1) step(cell % wide, cell / wide, dx, dy, so)?.let { next.add(it) }
            }
        }

        private fun step(i: Int, j: Int, dx: Int, dy: Int, so: Float): Pair<Float, Int>? {
            val x = i + dx
            val y = j + dy
            if (dx == 0 && dy == 0 || x !in 0 until wide || y !in 0 until wide || !isWater(x, y)) return null
            // Not between two corners of land, like the pathfinder.
            if (dx != 0 && dy != 0 && (!isWater(x, j) || !isWater(i, y))) return null
            val by = so + if (dx != 0 && dy != 0) CELL * 1.41421f else CELL
            if (by >= sailing[y * wide + x]) return null
            sailing[y * wide + x] = by
            return by to y * wide + x
        }

        private fun middle(i: Int, j: Int) = Vector2((left + i + 0.5f) * CELL, (bottom + j + 0.5f) * CELL)
        private fun isWater(i: Int, j: Int): Boolean = middle(i, j).let { map.isWater(it.x, it.y) }

        fun cells(far: (Float) -> Boolean): List<Vector2> =
            sailing.indices.filter { sailing[it] != Float.MAX_VALUE && far(sailing[it]) }.map { middle(it % wide, it / wide) }

        fun sailingTo(at: Vector2): Float {
            val i = (at.x / CELL).toInt() - left
            val j = (at.y / CELL).toInt() - bottom
            return if (i in 0 until wide && j in 0 until wide) sailing[j * wide + i] else Float.MAX_VALUE
        }
    }
}
