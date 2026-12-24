package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.utils.GdxNativesLoader
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The chart ships are steered by, against the map the player looks at.
 *
 * They are two files, and nothing in the game compares them. The first mask was a little smaller
 * than the painted land almost everywhere, and ships crossed the tip of every other cape without
 * breaking a single rule. If this fails, the map has been repainted and its mask not made again:
 * `python tools/art/land_mask.py`.
 */
class LandMaskTest {

    private val cell = 10f
    private lateinit var worldMap: WorldMap

    @BeforeTest
    fun loadRealMap() {
        GdxNativesLoader.load()
        val mask = picture("caribbean_mask.png")
        worldMap = WorldMap(mask, MapProjection.MAP_WIDTH, MapProjection.MAP_HEIGHT, cell)
        mask.dispose()
    }

    private fun picture(name: String): Pixmap {
        val bytes = File("../assets/maps/$name").readBytes()
        return Pixmap(bytes, 0, bytes.size)
    }

    private fun squares(): List<Pair<Float, Float>> {
        val columns = (MapProjection.MAP_WIDTH / cell).toInt()
        val rows = (MapProjection.MAP_HEIGHT / cell).toInt()
        return (0 until rows).flatMap { y -> (0 until columns).map { x -> (x + 0.5f) * cell to (y + 0.5f) * cell } }
    }

    @Test
    fun `no water a ship may sail on is painted as land`() {
        val painting = picture("caribbean.jpg")
        // The middle of the square and four points round it; land where most of them are.
        val points = listOf(0f to 0f, -2.5f to -2.5f, 2.5f to -2.5f, -2.5f to 2.5f, 2.5f to 2.5f)

        val ashore = squares().filter { (x, y) ->
            worldMap.isWater(x, y) && points.count { (dx, dy) -> painting.isLandAt(x + dx, y + dy) } >= 3
        }
        painting.dispose()

        assertTrue(ashore.size <= STROKES_OF_THE_BRUSH, "${ashore.size} squares of sea are painted as land: ${ashore.take(12)}")
    }

    @Test
    fun `the sea is one piece`() {
        val sea = squares().filter { (x, y) -> worldMap.isWater(x, y) }.toHashSet()
        val start = resolvePorts(worldMap).first().approachPoint
        val reached = hashSetOf(start.x to start.y)
        val next = ArrayDeque(reached)
        while (next.isNotEmpty()) {
            val (x, y) = next.removeFirst()
            for (neighbour in listOf(x + cell to y, x - cell to y, x to y + cell, x to y - cell)) {
                if (neighbour in sea && reached.add(neighbour)) next.addLast(neighbour)
            }
        }
        assertEquals(sea.size, reached.size, "there is water a ship could be put on and never leave")
    }

    /** What the eye takes for land: redder than it is blue, and not the near white of a bank. The
     *  same rule as in tools/art/land_mask.py. */
    private fun Pixmap.isLandAt(x: Float, y: Float): Boolean {
        val colour = getPixel(
            (x / MapProjection.MAP_WIDTH * width).toInt().coerceIn(0, width - 1),
            (height - y / MapProjection.MAP_HEIGHT * height).toInt().coerceIn(0, height - 1)
        )
        val red = colour ushr 24 and 0xFF
        val green = colour ushr 16 and 0xFF
        val blue = colour ushr 8 and 0xFF
        val pale = minOf(red, green, blue) > 185 && blue - red > -14
        return blue - red <= 12 && !pale
    }

    private companion object {
        /** Rocks and the odd dark stroke at sea, too small for the chart to have. */
        const val STROKES_OF_THE_BRUSH = 20
    }
}
