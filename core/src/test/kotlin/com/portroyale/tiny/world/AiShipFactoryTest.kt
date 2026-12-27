package com.portroyale.tiny.world

import com.portroyale.tiny.diagnostics.GameRandom
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.ships.ShipTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiShipFactoryTest {

    private fun somewhere() = Vector2(100f, 100f)

    @Test
    fun `every sprite an AI ship can spawn with is preloaded`() {
        // PortRoyaleGame preloads exactly ALL_SPRITES; a path produced here but missing from that
        // list is a ship that renders as nothing at runtime.
        for (faction in Faction.entries) {
            assertTrue(
                AiShipFactory.trade(faction, somewhere()).spritePath in AiShipFactory.ALL_SPRITES,
                "$faction trader sprite is not preloaded"
            )
            assertTrue(
                AiShipFactory.military(faction, somewhere()).spritePath in AiShipFactory.ALL_SPRITES,
                "$faction warship sprite is not preloaded"
            )
        }
        repeat(300) {
            val pirate = AiShipFactory.pirate(somewhere())
            assertTrue(pirate.spritePath in AiShipFactory.ALL_SPRITES, "pirate tier ${pirate.tier} is not preloaded")
        }
    }

    @Test
    fun `the preload list has no dead entries`() {
        val produced = buildSet {
            Faction.entries.forEach {
                add(AiShipFactory.trade(it, somewhere()).spritePath)
                add(AiShipFactory.military(it, somewhere()).spritePath)
            }
            repeat(300) { add(AiShipFactory.pirate(somewhere()).spritePath) }
        }
        assertEquals(AiShipFactory.ALL_SPRITES.toSet(), produced, "ALL_SPRITES has drifted from what the factory makes")
    }

    @Test
    fun `the preload list holds no duplicates`() {
        assertEquals(AiShipFactory.ALL_SPRITES.size, AiShipFactory.ALL_SPRITES.distinct().size)
    }

    @Test
    fun `each faction's ships fly that faction's colours`() {
        val tradeSprites = Faction.entries.map { AiShipFactory.trade(it, somewhere()).spritePath }
        assertEquals(Faction.entries.size, tradeSprites.distinct().size, "two factions share a trader sprite")
    }

    @Test
    fun `a trader is easy prey and a warship is not`() {
        val trader = AiShipFactory.trade(Faction.SPAIN, somewhere())
        val warship = AiShipFactory.military(Faction.SPAIN, somewhere())

        assertTrue(warship.maxHull > trader.maxHull)
        assertTrue(warship.maxDamage > trader.maxDamage)
        assertTrue(warship.goldReward > trader.goldReward, "the harder fight should pay better")
        assertTrue(warship.tier > trader.tier)
    }

    @Test
    fun `an AI ship sails at the speed of the hull it is drawn as`() {
        // Speed comes from the matching ShipTypes tier, not a separate hand-tuned number.
        val trader = AiShipFactory.trade(Faction.ENGLAND, somewhere())
        assertEquals(ShipTypes.ALL[trader.tier - 1].speed, trader.speed)

        val warship = AiShipFactory.military(Faction.ENGLAND, somewhere())
        assertEquals(ShipTypes.ALL[warship.tier - 1].speed, warship.speed)
    }

    @Test
    fun `pirates roll across the whole tier ladder`() {
        val tiers = (1..500).map { AiShipFactory.pirate(somewhere()).tier }.toSet()
        assertEquals((1..5).toSet(), tiers)
    }

    @Test
    fun `a pirate's stats and payout rise with its tier`() {
        val byTier = mutableMapOf<Int, AiShip>()
        repeat(500) { AiShipFactory.pirate(somewhere()).let { byTier.putIfAbsent(it.tier, it) } }

        val sorted = byTier.toSortedMap().values.toList()
        for (i in 1 until sorted.size) {
            assertTrue(sorted[i].maxHull > sorted[i - 1].maxHull, "tier ${sorted[i].tier} is no tougher")
            assertTrue(sorted[i].maxDamage > sorted[i - 1].maxDamage, "tier ${sorted[i].tier} hits no harder")
            assertTrue(sorted[i].goldReward > sorted[i - 1].goldReward, "tier ${sorted[i].tier} pays no better")
        }
    }

    @Test
    fun `pirates answer to no flag`() {
        repeat(50) { assertNull(AiShipFactory.pirate(somewhere()).faction) }
    }

    @Test
    fun `a ship's name tells the player what they are looking at`() {
        val raven = AiShipFactory.pirate(somewhere()).apply { name = "Raven" }
        val sort = ShipTypes.ALL[raven.tier - 1].name.lowercase()
        assertEquals("Raven, pirate $sort", raven.title)
        assertEquals("the Raven, a pirate $sort", raven.introduced)
        assertEquals("Spanish trader", AiShipFactory.trade(Faction.SPAIN, somewhere()).kind)
        val lion = AiShipFactory.military(Faction.ENGLAND, somewhere()).apply { name = "Lion" }
        assertEquals("the Lion, an English warship", lion.introduced)
    }

    @Test
    fun `no two merchantmen are worth the same, and all of them something like it`() {
        val worth = GameRandom.withSeed(3L) { (1..200).map { AiShipFactory.trade(Faction.SPAIN, somewhere()).goldReward } }
        assertTrue(worth.all { it in 60..180 }, "worth ${worth.min()} to ${worth.max()}")
        assertEquals(120.0, worth.average(), 8.0)
    }

    @Test
    fun `a raid's takings or a name that is known treble what a pirate is worth, and both make it fivefold`() {
        val pirate = AiShipFactory.pirate(somewhere())
        val plain = pirate.goldReward
        pirate.sunk = FAMOUS_AFTER - 1
        assertEquals(plain, pirate.goldReward, "two ships are no fame yet")
        pirate.sunk = FAMOUS_AFTER
        assertEquals(plain * 3, pirate.goldReward)
        pirate.laden = true
        assertEquals(plain * 5, pirate.goldReward)
        pirate.sunk = 0
        assertEquals(plain * 3, pirate.goldReward)
        val warship = AiShipFactory.military(Faction.SPAIN, somewhere()).apply { sunk = 20 }
        assertFalse(warship.isFamous, "a warship does its duty")
    }

    @Test
    fun `every AI ship can actually fight and move`() {
        val ships = Faction.entries.flatMap {
            listOf(AiShipFactory.trade(it, somewhere()), AiShipFactory.military(it, somewhere()))
        } + (1..50).map { AiShipFactory.pirate(somewhere()) }

        for (ship in ships) {
            assertTrue(ship.maxHull > 0, "${ship.kind} has no hull")
            assertTrue(ship.speed > 0f, "${ship.kind} cannot move")
            assertTrue(ship.minDamage > 0, "${ship.kind} cannot fight")
            assertTrue(ship.minDamage <= ship.maxDamage, "${ship.kind} damage range is inverted")
            assertTrue(ship.goldReward > 0, "${ship.kind} is worth nothing to sink")
            assertTrue(ship.tier in 1..5, "${ship.kind} has no matching sprite tier")
        }
    }

    @Test
    fun `a newly spawned ship is not chasing anyone`() {
        val ship = AiShipFactory.pirate(somewhere())
        assertFalse(ship.isPursuing)
        assertNull(ship.pursuingCaptain)
        assertEquals(0f, ship.giveUpCooldown, "a fresh ship is free to engage immediately")
        assertTrue(ship.path.isEmpty())
        assertEquals(0, ship.pathIndex)
    }

    @Test
    fun `a spawned ship keeps the position it was placed at`() {
        val position = Vector2(1234f, 5678f)
        assertEquals(position, AiShipFactory.pirate(position).position)
    }
}
