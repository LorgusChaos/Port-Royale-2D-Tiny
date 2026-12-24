package com.portroyale.tiny.economy

import com.portroyale.tiny.world.Ports
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What a town shows a ship out at sea: its dearest good and its cheapest, and which stores are
 *  nearly gone or nearly bursting. */
class MarketSignsTest {

    private val signs get() = MarketState.signs

    @BeforeTest
    fun clearMarket() {
        MarketState.reset()
        MarketState.update(0f)
    }

    private fun buy(port: String, good: Good, units: Int) {
        repeat(units) { MarketState.onBuy(port, good) }
        MarketState.update(0f)
    }

    private fun sell(port: String, good: Good, units: Int) {
        repeat(units) { MarketState.onSell(port, good) }
        MarketState.update(0f)
    }

    @Test
    fun `every town shows the good it is dearest in and the good it is cheapest in`() {
        for (port in Ports.ALL) {
            val dear = assertNotNull(signs.dear(port.name), "${port.name} shows nothing dear")
            val cheap = assertNotNull(signs.cheap(port.name), "${port.name} shows nothing cheap")
            for (good in Good.entries) {
                val price = MarketState.combinedMultiplier(port.name, good)
                assertTrue(price <= MarketState.combinedMultiplier(port.name, dear), "${port.name}: $good is dearer than $dear")
                assertTrue(price >= MarketState.combinedMultiplier(port.name, cheap), "${port.name}: $good is cheaper than $cheap")
            }
        }
        // The first four in the order of the goods list, which is what the map used to show, left
        // this one out: the cheapest good of the lot.
        assertEquals(Good.CLOTH, signs.cheap("Sint Eustatius"))
    }

    @Test
    fun `a rival takes a sign only when it is clearly ahead`() {
        // Tobacco and cloth are equally dear in Portobelo to begin with.
        val shown = assertNotNull(signs.dear("Portobelo"))
        val rival = if (shown == Good.TOBACCO) Good.CLOTH else Good.TOBACCO
        buy("Portobelo", rival, 2)
        assertEquals(shown, signs.dear("Portobelo"), "changed places over a hair's breadth")
        buy("Portobelo", rival, 3)
        assertEquals(rival, signs.dear("Portobelo"))
    }

    @Test
    fun `a frame turns bold when the store is nearly empty and thin only once it has properly filled again`() {
        buy("Portobelo", Good.TOBACCO, 11) // 0.66 of the way to empty
        assertFalse(signs.isBold("Portobelo", Good.TOBACCO))
        buy("Portobelo", Good.TOBACCO, 1)
        assertTrue(signs.isBold("Portobelo", Good.TOBACCO))
        sell("Portobelo", Good.TOBACCO, 4) // back to 0.48: it would not have turned bold here
        assertTrue(signs.isBold("Portobelo", Good.TOBACCO), "blinks on the edge")
        sell("Portobelo", Good.TOBACCO, 2)
        assertFalse(signs.isBold("Portobelo", Good.TOBACCO))
    }

    @Test
    fun `a good that is cheap here is bold when the store is bursting, not when it is empty`() {
        buy("Portobelo", Good.SILVER, 17)
        assertFalse(signs.isBold("Portobelo", Good.SILVER))
        sell("Portobelo", Good.SILVER, 34)
        assertTrue(signs.isBold("Portobelo", Good.SILVER))
    }

    @Test
    fun `signs come back from a save as they were, even where today's prices alone would not put them`() {
        buy("Portobelo", Good.TOBACCO, 12)
        sell("Portobelo", Good.TOBACCO, 4)
        val saved = signs.snapshot()
        val stock = MarketState.snapshot()

        MarketState.reset()
        MarketState.restore(stock, mapOf("Portobelo|TOBACCO" to 0f))
        assertFalse(signs.isBold("Portobelo", Good.TOBACCO))
        signs.restore(saved)

        assertTrue(signs.isBold("Portobelo", Good.TOBACCO))
        assertEquals(saved, signs.snapshot())
    }
}
