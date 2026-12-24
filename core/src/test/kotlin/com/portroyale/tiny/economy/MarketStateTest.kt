package com.portroyale.tiny.economy

import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.world.Ports
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** MarketState is a singleton holding process-wide mutable stock, so every test starts from a
 *  cleared board - otherwise trades from one test would leak into the next one's prices. */
class MarketStateTest {

    @BeforeTest
    fun clearMarket() {
        MarketState.reset()
    }

    @Test
    fun `a port always buys lower than it sells`() {
        // The spread is what makes instant round-tripping in one port a loss - if it ever
        // inverted, the player could farm gold by buying and selling on the spot.
        for (port in Ports.ALL) {
            for (good in Good.entries) {
                assertTrue(
                    MarketState.buyPrice(port.name, good) > MarketState.sellPrice(port.name, good),
                    "${port.name}/${good.name}: buy must cost more than the port pays"
                )
            }
        }
    }

    @Test
    fun `buying up a port's stock drives its price up`() {
        val before = MarketState.buyPrice("Havana", Good.SPICES)
        repeat(10) { MarketState.onBuy("Havana", Good.SPICES) }
        assertTrue(MarketState.buyPrice("Havana", Good.SPICES) > before)
    }

    @Test
    fun `flooding a port with a good drives its price down`() {
        val before = MarketState.sellPrice("Havana", Good.SPICES)
        repeat(10) { MarketState.onSell("Havana", Good.SPICES) }
        assertTrue(MarketState.sellPrice("Havana", Good.SPICES) < before)
    }

    @Test
    fun `one port's trading does not move another port's prices`() {
        val elsewhere = MarketState.buyPrice("Nassau", Good.SUGAR)
        repeat(50) { MarketState.onBuy("Havana", Good.SUGAR) }
        assertEquals(elsewhere, MarketState.buyPrice("Nassau", Good.SUGAR))
    }

    @Test
    fun `stock is clamped so prices cannot run away`() {
        repeat(500) { MarketState.onBuy("Havana", Good.SUGAR) }
        // stock floors at -1, so the dynamic half of the price tops out at 1 + 1 * 0.3.
        assertEquals(1.3f, MarketState.dynamicMultiplier("Havana", Good.SUGAR), 0.0001f)

        repeat(1000) { MarketState.onSell("Havana", Good.SUGAR) }
        assertEquals(0.7f, MarketState.dynamicMultiplier("Havana", Good.SUGAR), 0.0001f)
    }

    @Test
    fun `a good the town neither makes nor needs goes back to neutral over time`() {
        repeat(10) { MarketState.onBuy("Havana", Good.SUGAR) }
        val disturbed = MarketState.dynamicMultiplier("Havana", Good.SUGAR)
        assertTrue(disturbed > 1f)

        MarketState.update(60f)
        val partlyRecovered = MarketState.dynamicMultiplier("Havana", Good.SUGAR)
        assertTrue(partlyRecovered < disturbed, "60s of drift should have moved it back")
        assertTrue(partlyRecovered > 1f, "60s is not enough to fully recover")
    }

    @Test
    fun `and settles there instead of going past it`() {
        repeat(5) { MarketState.onSell("Havana", Good.SUGAR) }
        MarketState.update(10_000f) // far more than enough to close the gap
        assertEquals(1f, MarketState.dynamicMultiplier("Havana", Good.SUGAR), 0.0001f)
    }

    @Test
    fun `left alone, such a good does not move at all`() {
        val before = MarketState.buyPrice("Havana", Good.SUGAR)
        MarketState.update(600f)
        assertEquals(before, MarketState.buyPrice("Havana", Good.SUGAR))
    }

    @Test
    fun `half of a trade is forgotten in five minutes, and all but a tenth in a quarter of an hour`() {
        repeat(8) { MarketState.onSell("San Juan", Good.SUGAR) } // a middling town: 0.48 over half full
        val dent = 1f - MarketState.dynamicMultiplier("San Juan", Good.SUGAR)
        MarketState.update(300f)
        assertEquals(0.5f, (1f - MarketState.dynamicMultiplier("San Juan", Good.SUGAR)) / dent, 0.02f)
        MarketState.update(600f)
        assertEquals(0.125f, (1f - MarketState.dynamicMultiplier("San Juan", Good.SUGAR)) / dent, 0.01f)
    }

    @Test
    fun `a town fills up with what it makes and runs short of what it needs`() {
        GameRandom.withSeed(3L) {
            repeat(180) { MarketState.update(10f) } // half an hour with no ships calling
            assertTrue(MarketState.fill("Portobelo", Good.SILVER) > 0.55f, "silver: ${MarketState.fill("Portobelo", Good.SILVER)}")
            assertTrue(MarketState.fill("Portobelo", Good.TOBACCO) < 0.48f, "tobacco: ${MarketState.fill("Portobelo", Good.TOBACCO)}")
            assertEquals(0.5f, MarketState.fill("Portobelo", Good.SUGAR), "sugar is nothing to Portobelo either way")
        }
    }

    @Test
    fun `a price comes back to what the town is short of today, not to what it was`() {
        GameRandom.withSeed(3L) {
            MarketState.openForTrade()
            repeat(6) { MarketState.onSell("Portobelo", Good.TOBACCO) }
            repeat(360) { MarketState.update(10f) } // an hour: the sale is long forgotten, the day has changed
            val sold = MarketState.combinedMultiplier("Portobelo", Good.TOBACCO)
            assertTrue(sold in 1.3f * 0.7f..1.3f * 1.3f)
        }
        // The same hour with and without the sale ends at the same price: only the town decides it.
        fun afterAnHour(sale: Int): Float = GameRandom.withSeed(3L) {
            MarketState.openForTrade()
            repeat(sale) { MarketState.onSell("Portobelo", Good.TOBACCO) }
            repeat(360) { MarketState.update(10f) }
            MarketState.combinedMultiplier("Portobelo", Good.TOBACCO)
        }
        assertEquals(afterAnHour(0), afterAnHour(6), 0.005f)
    }

    @Test
    fun `making and using rise and fall by themselves, and stay within reason`() {
        GameRandom.withSeed(3L) {
            MarketState.openForTrade()
            val seen = List(48) { // eight hours, a look every ten minutes
                repeat(60) { MarketState.update(10f) }
                MarketState.fill("Havana", Good.SPICES)
            }
            assertTrue(seen.max() - seen.min() > 0.1f, "the same all day: $seen")
            assertTrue(seen.average() in 0.15..0.5, "Havana needs spices, so its store is on the empty side: ${seen.average()}")
        }
    }

    @Test
    fun `a big town takes more of a good than a small one before its price is on the floor`() {
        fun unitsToTheFloor(port: String): Int {
            var units = 0
            while (MarketState.fill(port, Good.SUGAR) < 1f) {
                MarketState.onSell(port, Good.SUGAR)
                units++
            }
            return units
        }
        assertEquals(listOf(25, 17, 12), listOf("Havana", "San Juan", "Roatan").map(::unitsToTheFloor))
        assertEquals(TownSize.LARGE, Market.townSize("Havana"))
        assertEquals(TownSize.MEDIUM, Market.townSize("San Juan"))
        assertEquals(TownSize.SMALL, Market.townSize("Roatan"))
    }

    @Test
    fun `what a sale would fetch is what it does fetch, in a town of any size`() {
        for (port in listOf("Havana", "San Juan", "Roatan")) {
            val promised = MarketState.projectedSellPrices(port, Good.SUGAR, 9)
            val fetched = List(9) { MarketState.sellPrice(port, Good.SUGAR).also { MarketState.onSell(port, Good.SUGAR) } }
            assertEquals(promised, fetched, port)
        }
    }

    @Test
    fun `combined multiplier is the historical bias times the current conditions`() {
        repeat(7) { MarketState.onBuy("Havana", Good.TOBACCO) }
        val expected = Market.historicalMultiplier("Havana", Good.TOBACCO) *
            MarketState.dynamicMultiplier("Havana", Good.TOBACCO)
        assertEquals(expected, MarketState.combinedMultiplier("Havana", Good.TOBACCO), 0.0001f)
    }

    @Test
    fun `a port's historical specialty reads as notably cheap`() {
        // Portobelo is the game's cheapest silver port (0.45x) - well past the 0.15 threshold.
        assertEquals(true, MarketState.notability("Portobelo", Good.SILVER))
    }

    @Test
    fun `a port's historically scarce good reads as notably expensive`() {
        assertEquals(false, MarketState.notability("Portobelo", Good.TOBACCO))
    }

    @Test
    fun `a good with no bias either way is not notable`() {
        assertNull(MarketState.notability("Nowhere", Good.SUGAR))
    }

    @Test
    fun `trading alone can make a good notable at a port with no historical bias`() {
        assertNull(MarketState.notability("Nowhere", Good.SUGAR))
        repeat(30) { MarketState.onSell("Nowhere", Good.SUGAR) } // saturate: flooded, so cheap
        assertEquals(true, MarketState.notability("Nowhere", Good.SUGAR))
    }

    @Test
    fun `a snapshot survives a round trip through restore`() {
        repeat(4) { MarketState.onBuy("Havana", Good.SUGAR) }
        repeat(9) { MarketState.onSell("Nassau", Good.RUM) }
        val saved = MarketState.snapshot()
        val havanaBefore = MarketState.buyPrice("Havana", Good.SUGAR)
        val nassauBefore = MarketState.sellPrice("Nassau", Good.RUM)

        MarketState.reset()
        MarketState.restore(saved)

        assertEquals(havanaBefore, MarketState.buyPrice("Havana", Good.SUGAR))
        assertEquals(nassauBefore, MarketState.sellPrice("Nassau", Good.RUM))
    }

    @Test
    fun `today's demand comes back with the stock, so prices go on the way they were going`() {
        fun halfAnHourOn(): List<Int> = GameRandom.withSeed(9L) {
            repeat(180) { MarketState.update(10f) }
            Ports.ALL.flatMap { port -> Good.entries.map { MarketState.buyPrice(port.name, it) } }
        }
        GameRandom.withSeed(4L) { MarketState.openForTrade() }
        val stock = MarketState.snapshot()
        val demand = MarketState.demandSnapshot()
        val expected = halfAnHourOn()

        MarketState.restore(stock, demand)

        assertEquals(expected, halfAnHourOn())
    }

    @Test
    fun `a save from before towns had goods of their own opens on markets that have been going for a while`() {
        GameRandom.withSeed(4L) {
            MarketState.restore(mapOf("Havana|SUGAR" to -0.5f))
            assertEquals(0.25f, MarketState.fill("Havana", Good.SUGAR), 0.0001f)
            assertTrue(Ports.ALL.any { MarketState.fill(it.name, Market.dearestByNature(it.name)) < 0.4f }, "nobody is short of anything")
            assertTrue(MarketState.demandSnapshot().isNotEmpty())
        }
    }

    @Test
    fun `restore keeps the port and good apart in the composite key`() {
        repeat(4) { MarketState.onBuy("Port Royal", Good.SUGAR) } // a port name containing a space
        val saved = MarketState.snapshot()
        MarketState.reset()
        MarketState.restore(saved)
        assertTrue(MarketState.dynamicMultiplier("Port Royal", Good.SUGAR) > 1f)
    }

    @Test
    fun `restore ignores malformed and unknown entries instead of crashing`() {
        MarketState.restore(
            mapOf(
                "Havana|SUGAR" to -0.5f,
                "no-separator" to 0.4f,
                "Havana|NOT_A_GOOD" to 0.4f,
                "Havana|SUGAR|extra" to 0.4f
            )
        )
        assertTrue(MarketState.dynamicMultiplier("Havana", Good.SUGAR) > 1f)
    }

    @Test
    fun `restore clamps out-of-range values from a tampered save`() {
        MarketState.restore(mapOf("Havana|SUGAR" to 99f))
        assertEquals(0.7f, MarketState.dynamicMultiplier("Havana", Good.SUGAR), 0.0001f)
    }

    @Test
    fun `reset clears the board back to neutral`() {
        repeat(20) { MarketState.onBuy("Havana", Good.SUGAR) }
        MarketState.reset()
        assertEquals(1f, MarketState.dynamicMultiplier("Havana", Good.SUGAR), 0.0001f)
        assertTrue(MarketState.snapshot().isEmpty())
    }

    @Test
    fun `prices never drop to zero or below`() {
        for (port in Ports.ALL) {
            for (good in Good.entries) {
                repeat(30) { MarketState.onSell(port.name, good) }
                assertTrue(MarketState.sellPrice(port.name, good) >= 1, "${port.name}/${good.name}")
                assertTrue(MarketState.buyPrice(port.name, good) >= 1, "${port.name}/${good.name}")
            }
        }
    }

    @Test
    fun `a snapshot only records ports that were actually traded in`() {
        MarketState.onBuy("Havana", Good.SUGAR)
        val keys = MarketState.snapshot().keys
        assertEquals(1, keys.size)
        assertNotNull(keys.firstOrNull { it.startsWith("Havana|") })
    }

    // --- a town the pirates have been in ---------------------------------------------------------

    @Test
    fun `raiders carry off what a town is richest in, not the same three goods everywhere`() {
        repeat(20) { MarketState.onTraderLands("Bridgetown", Good.RUM) } // a rum town with full cellars
        val taken = MarketState.plunder("Bridgetown")

        assertEquals(3, taken.size)
        assertTrue(Good.RUM in taken, "left the rum behind: $taken")
        for (good in taken) assertEquals(0f, MarketState.fill("Bridgetown", good), "$good was not carried off")
        for (good in Good.entries - taken.toSet() - Good.WOOD) {
            assertTrue(MarketState.fill("Bridgetown", good) > 0.4f, "$good went with the rest")
        }
        assertEquals(40f, MarketState.woodWanted("Bridgetown"), "a large town rebuilds with forty")
        assertEquals(0f, MarketState.woodWanted("Havana"))
    }

    @Test
    fun `a rebuilding town pays its highest price for wood until it has enough, and no longer`() {
        MarketState.reset()
        MarketState.plunder("San Juan") // a middling town: 25
        val top = MarketState.sellPrice("San Juan", Good.WOOD)

        val shares = List(25) {
            assertEquals(top, MarketState.sellPrice("San Juan", Good.WOOD), "the price fell with ${MarketState.woodWanted("San Juan")} still wanted")
            MarketState.onSell("San Juan", Good.WOOD)
        }

        assertEquals(1f, shares.sum(), 0.001f, "the whole of the wood is the whole of the thanks")
        assertEquals(0f, MarketState.woodWanted("San Juan"))
        assertEquals(0f, MarketState.onSell("San Juan", Good.WOOD), "thanked for wood nobody asked for")
        repeat(5) { MarketState.onSell("San Juan", Good.WOOD) }
        assertTrue(MarketState.sellPrice("San Juan", Good.WOOD) < top, "the town has enough and still pays the same")
    }

    @Test
    fun `a rebuilding town parts with no wood, and with everything else as ever`() {
        MarketState.plunder("Belize Town") // a logging town: cheap in wood even now
        assertEquals(listOf(Good.WOOD), Good.entries.filterNot { MarketState.sells("Belize Town", it) })
        MarketState.onBuy("Belize Town", Good.WOOD)
        MarketState.onTraderLoads("Belize Town", Good.WOOD)
        assertEquals(15f, MarketState.woodWanted("Belize Town"), "carried off, it is wanted all over again")

        repeat(15) { MarketState.onSell("Belize Town", Good.WOOD) }
        assertTrue(MarketState.sells("Belize Town", Good.WOOD))
    }

    @Test
    fun `a quote for wood in a rebuilding town is what the sale then brings`() {
        MarketState.plunder("Nassau") // 15 wanted
        val quoted = MarketState.projectedSellPrices("Nassau", Good.WOOD, 25)
        val fetched = List(25) { MarketState.sellPrice("Nassau", Good.WOOD).also { MarketState.onSell("Nassau", Good.WOOD) } }
        assertEquals(quoted, fetched)
    }

    @Test
    fun `a town still rebuilding fills its stores more slowly`() {
        fun fillOfSilverAfter(minutes: Int, rebuilt: Boolean): Float {
            MarketState.reset()
            assertTrue(Good.SILVER in MarketState.plunder("San Juan"))
            if (rebuilt) repeat(25) { MarketState.onSell("San Juan", Good.WOOD) }
            GameRandom.withSeed(3L) { repeat(minutes * 60) { MarketState.update(1f) } }
            return MarketState.fill("San Juan", Good.SILVER)
        }
        assertTrue(fillOfSilverAfter(8, rebuilt = true) > 1.5f * fillOfSilverAfter(8, rebuilt = false))
    }

    @Test
    fun `a town nobody brings wood to finds it in the end, a logging town a good deal sooner`() {
        MarketState.plunder("San Juan")
        MarketState.plunder("Belize Town")
        GameRandom.withSeed(3L) {
            repeat(40 * 6) { MarketState.update(10f) }
            assertEquals(0f, MarketState.woodWanted("Belize Town"), "forty minutes in the middle of a forest")
            assertTrue(MarketState.woodWanted("San Juan") > 0f, "nobody brought any, and it is done in forty minutes")
            repeat(81 * 6) { MarketState.update(10f) }
            assertEquals(0f, MarketState.woodWanted("San Juan"), "two hours on and still in ruins")
        }
    }

    // --- reasons -----------------------------------------------------------------------------------

    @Test
    fun `a swing has a name only when it is far out, and keeps it most of the way back`() {
        fun swingAt(mood: Float, before: Swing?): Swing? {
            val swings = if (before == null) emptyMap() else mapOf("Havana|CLOTH" to before.name)
            MarketState.restore(emptyMap(), mapOf("Havana|CLOTH" to mood * 0.9f), swings)
            return MarketState.swing("Havana", Good.CLOTH)
        }
        assertEquals(null, swingAt(1.4f, before = null), "an ordinary busy day")
        assertEquals(Swing.LIVELY, swingAt(1.9f, before = null))
        assertEquals(Swing.LIVELY, swingAt(0.6f, before = Swing.LIVELY), "forgotten half way back")
        assertEquals(null, swingAt(-0.1f, before = Swing.LIVELY), "all over, and still talked of")
        assertEquals(Swing.SLACK, swingAt(-1.9f, before = null))
        assertEquals(null, swingAt(0.1f, before = Swing.SLACK))
    }

    @Test
    fun `a price with a reason to it is still so half an hour later more often than not`() {
        GameRandom.withSeed(9L) {
            MarketState.openForTrade()
            var named = 0
            var still = 0
            repeat(40) {
                val now = Ports.ALL.flatMap { port ->
                    Good.entries.filter { MarketState.swing(port.name, it) == Swing.LIVELY }.map { port.name to it }
                }
                repeat(30 * 6) { MarketState.update(10f) }
                named += now.size
                still += now.count { (port, good) -> MarketState.swing(port, good) == Swing.LIVELY }
            }
            assertTrue(named in 200..1200, "$named reasons in forty looks at the whole sea")
            assertTrue(still * 10 > named * 6, "$still of $named were still so half an hour later")
        }
    }

    @Test
    fun `wood wanted and named swings come back from a save as they were`() {
        MarketState.restore(emptyMap(), mapOf("Havana|CLOTH" to 0.9f * 0.9f), mapOf("Havana|CLOTH" to "LIVELY"))
        MarketState.plunder("Nassau")
        repeat(4) { MarketState.onSell("Nassau", Good.WOOD) }
        val stock = MarketState.snapshot()
        val demand = MarketState.demandSnapshot()
        val swings = MarketState.swingSnapshot()
        val wanted = MarketState.woodWantedSnapshot()
        val asked = MarketState.woodAskedSnapshot()

        MarketState.reset()
        assertEquals(0f, MarketState.woodWanted("Nassau"))
        MarketState.restore(stock, demand, swings, wanted, asked)

        assertEquals(Swing.LIVELY, MarketState.swing("Havana", Good.CLOTH))
        assertEquals(11f, MarketState.woodWanted("Nassau"), 0.001f)
        assertEquals(1f / 15f, MarketState.onSell("Nassau", Good.WOOD), 0.001f, "it has forgotten how much it asked for")
    }

    @Test
    fun `a save from before raids had consequences has no town in ruins`() {
        MarketState.plunder("Nassau")
        MarketState.restore(MarketState.snapshot(), MarketState.demandSnapshot())
        assertTrue(Ports.ALL.all { MarketState.woodWanted(it.name) == 0f })
    }
}
