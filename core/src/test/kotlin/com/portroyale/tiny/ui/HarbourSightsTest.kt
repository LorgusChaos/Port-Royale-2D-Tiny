package com.portroyale.tiny.ui

import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.world.Helm
import com.portroyale.tiny.world.Ports
import com.portroyale.tiny.world.ResolvedPort
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What is to be seen of a trader's call: the way its picture takes into the town, and where the goods
 *  it landed rise over the roofs, and for how long. What they look like is for the eye. */
class HarbourSightsTest {

    private val trader = Any()

    @Test
    fun `a captain given another ship in port is not seen going into it`() {
        val sights = HarbourSights()
        val captain = Captain("Test Captain", 0f, 0.5f)
        fun seen(inPort: Boolean) = sights.watch(captain, inPort, "ship.png", 13f, Vector2(90f, 100f), Vector2(100f, 100f), 0f, -90f)
        seen(inPort = false)

        sights.forget(captain) // recalled at sea, and idle for a while
        seen(inPort = true)

        assertTrue(sights.goingIn.isEmpty(), "a ship came out of nowhere and sailed in")
    }

    /** A trader taken off the sea at (100, 100), heading [headingDeg], with its town [off] away. */
    private fun HarbourSights.goesIn(headingDeg: Float, off: Vector2): HarbourSights.GoingIn {
        goesIn(trader, "ship.png", 13f, Vector2(100f, 100f), Vector2(100f, 100f).add(off), headingDeg, -90f)
        return goingIn.single()
    }

    @Test
    fun `a ship goes into port bow first, from whichever way it came`() {
        for (heading in 0 until 360 step 15) {
            val sights = HarbourSights()
            val town = Vector2(114f, 112f)
            val ship = sights.goesIn(heading.toFloat(), Vector2(14f, 12f))
            val began = ship.at.dst(town)
            var t = 0f
            while (sights.goingIn.isNotEmpty()) {
                val from = ship.at.cpy()
                sights.update(TICK)
                t += TICK
                val made = Vector2(ship.at).sub(from)
                assertTrue(abs(Helm.shortestTurn(ship.headingDeg, made.angleDeg())) < 2f, "heading $heading: it slid sideways after ${t}s")
                if (t > 0.7f) assertTrue(abs(ship.offTheBow()) < 10f, "heading $heading: the bow is still ${ship.offTheBow()} off the town after ${t}s")
            }
            assertEquals(1.2f, t, 2 * TICK)
            assertTrue(ship.at.dst(town) < began, "heading $heading: it is no nearer to the town")
        }
    }

    @Test
    fun `it comes round as solid as ever, and only then fades`() {
        val sights = HarbourSights()
        val ship = sights.goesIn(90f, Vector2(20f, 0f))

        sights.update(0.39f)
        assertEquals(1f, ship.alpha)
        sights.update(0.4f)
        assertEquals(0.5f, ship.alpha, 0.03f)
    }

    @Test
    fun `a ship that fetched up right at the quay holds its course`() {
        val sights = HarbourSights()
        val ship = sights.goesIn(200f, Vector2(4f, 3f))

        repeat(50) { sights.update(TICK) }

        assertEquals(200f, ship.headingDeg, "it spun round on top of the town")
    }

    @Test
    fun `a ship that is out again before it was seen to go in is not in two places at once`() {
        val sights = HarbourSights()
        sights.goesIn(90f, Vector2(20f, 0f))

        sights.comesOut(trader)

        assertTrue(sights.goingIn.isEmpty())
        assertEquals(0f, sights.alphaOf(trader))
    }

    private fun town(index: Int) = ResolvedPort(Ports.ALL[index], Vector2(100f, 100f), Vector2(110f, 100f))

    private fun HarbourSights.standing(town: ResolvedPort) = landed.filter { it.port === town }.map { it.good to it.aside }

    @Test
    fun `goods landed before the last have faded stand beside them, to the right and to the left`() {
        val sights = HarbourSights()
        val town = town(0)

        sights.lands(town, Good.SUGAR)
        sights.lands(town, Good.RUM)
        sights.lands(town, Good.CLOTH)

        assertEquals(listOf(Good.SUGAR to 0, Good.RUM to 1, Good.CLOTH to -1), sights.standing(town))
    }

    @Test
    fun `each town has places of its own`() {
        val sights = HarbourSights()
        val here = town(0)
        val there = town(1)

        sights.lands(here, Good.SUGAR)
        sights.lands(there, Good.RUM)

        assertEquals(listOf(Good.RUM to 0), sights.standing(there), "the other town's goods pushed these aside")
    }

    @Test
    fun `a picture stays four seconds, and then its place is free again`() {
        val sights = HarbourSights()
        val town = town(0)
        sights.lands(town, Good.SUGAR)

        sights.update(3.9f)
        assertEquals(listOf(Good.SUGAR to 0), sights.standing(town), "gone too soon to be read")

        sights.update(0.2f)
        sights.lands(town, Good.RUM)
        assertEquals(listOf(Good.RUM to 0), sights.standing(town))
    }

    private companion object {
        const val TICK = 1f / 60f
    }
}
