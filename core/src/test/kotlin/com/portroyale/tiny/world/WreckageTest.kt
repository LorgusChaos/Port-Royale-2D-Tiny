package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeAll

/** What the sea gives back where a ship went down, and to whom. */
class WreckageTest {

    companion object {
        private lateinit var worldMap: WorldMap
        private lateinit var ports: List<ResolvedPort>

        @JvmStatic
        @BeforeAll
        fun loadRealMap() {
            GdxNativesLoader.load()
            val bytes = File("../assets/maps/caribbean_mask.png").readBytes()
            val pixmap = Pixmap(bytes, 0, bytes.size)
            worldMap = WorldMap(pixmap, MapProjection.MAP_WIDTH, MapProjection.MAP_HEIGHT, 10f)
            pixmap.dispose()
            ports = resolvePorts(worldMap)
        }

        private const val TICK = 0.25f
    }

    private class Told : WorldEvents {
        val toasts = mutableListOf<Pair<String, ToastIcon>>()
        val offered = mutableListOf<AiShip>()
        val fought = mutableListOf<AiShip>()
        val salvaged = mutableListOf<Pair<AiShip, Good?>>()
        override fun toast(message: String, icon: ToastIcon) { toasts += message to icon }
        override fun offerEncounter(ship: AiShip) { offered += ship }
        override fun arrivedAtPort(port: ResolvedPort) = Unit
        override fun startCombat(ship: AiShip) { fought += ship }
        override fun salvaged(finder: AiShip, good: Good?) { salvaged += finder to good }
    }

    private lateinit var told: Told
    private lateinit var player: Player
    private lateinit var world: GameWorld

    @BeforeTest
    fun newWorld() {
        GameClock.reset()
        MarketState.reset()
        told = Told()
        player = Player()
        world = GameWorld(worldMap, ports, player, told)
    }

    private fun port(name: String) = ports.first { it.port.name == name }

    private val openSea = Vector2(2345f, 1000f)

    private fun wreck(good: Good? = Good.SUGAR, units: Int = 2, sailorFor: String = "", sunkBy: Int = 0) =
        Wreck(openSea.cpy(), "the Santa Rosa", good, units, sailorFor, sunkBy).also { world.wreckage.afloat += it }

    private fun passing(at: Vector2 = openSea) = AiShipFactory.military(Faction.SPAIN, at.cpy()).also { world.aiShips += it }

    @Test
    fun `a merchantman leaves part of her cargo, and now and then a sailor who wants to go home`() {
        GameRandom.withSeed(11L) {
            repeat(200) {
                val rosa = AiShipFactory.trade(Faction.SPAIN, openSea.cpy()).also { it.anchor = port("Havana").approachPoint.cpy() }
                world.wreckage.left(rosa, Good.TOBACCO, null)
            }
            val left = world.wreckage.afloat
            assertTrue(left.all { it.good == Good.TOBACCO && it.units in 1..3 })
            assertEquals(setOf(1, 2, 3), left.map { it.units }.toSet())
            val sailors = left.filter { it.sailorFor.isNotEmpty() }
            assertTrue(sailors.size in 45..95, "${sailors.size} sailors out of 200 ships")
            assertTrue(sailors.all { it.sailorFor == "Havana" })
        }
    }

    @Test
    fun `every other pirate leaves something, and a warship nothing but planks`() {
        GameRandom.withSeed(11L) {
            repeat(200) { world.wreckage.left(AiShipFactory.pirate(openSea.cpy()), null, null) }
            val laden = world.wreckage.afloat.count { it.hasCargo }
            assertTrue(laden in 80..120, "$laden of 200")
            assertTrue(world.wreckage.afloat.all { it.units <= 2 && it.sailorFor.isEmpty() })
            world.wreckage.afloat.clear()
            world.wreckage.left(AiShipFactory.military(Faction.SPAIN, openSea.cpy()), null, null)
            assertFalse(world.wreckage.afloat.single().isWorthStoppingFor)
        }
    }

    @Test
    fun `the player fishes the cargo out by sailing over it, and is told once`() {
        val wreck = wreck()
        world.shipPosition.set(openSea.cpy().add(SALVAGE_RADIUS + 5f, 0f))
        world.wreckage.update(TICK)
        assertEquals(0, player.cargoUsed, "taken from a distance")

        world.shipPosition.set(openSea.cpy().add(SALVAGE_RADIUS - 5f, 0f))
        repeat(4) { world.wreckage.update(TICK) }
        assertEquals(2, player.cargo[Good.SUGAR])
        assertEquals(ToastIcon.Cargo(Good.SUGAR), told.toasts.single().second)
        assertFalse(wreck.isWorthStoppingFor)
    }

    @Test
    fun `a full hold takes what it can, the rest stays afloat, and the player hears of it once`() {
        player.cargo[Good.WOOD] = player.cargoCapacity - 1
        val wreck = wreck(units = 3)
        world.shipPosition.set(openSea)
        repeat(8) { world.wreckage.update(TICK) }
        assertEquals(player.cargoCapacity, player.cargoUsed, "the hold is over its limit, or short of it")
        assertEquals(2, wreck.units)
        assertEquals(2, told.toasts.size, "told ${told.toasts.map { it.first }}")
        assertTrue("your hold is full" in told.toasts.last().first)
    }

    @Test
    fun `a sailor comes aboard, a second one waits, and each is paid for at home`() {
        world.shipPosition.set(openSea)
        val first = wreck(good = null, units = 0, sailorFor = "Havana")
        world.wreckage.update(TICK)
        assertEquals(port("Havana"), world.passengerDestination)
        assertTrue("Havana" in told.toasts.single().first)
        assertEquals("", first.sailorFor)

        val second = wreck(good = null, units = 0, sailorFor = "Cartagena")
        world.wreckage.update(TICK)
        assertEquals("Cartagena", second.sailorFor, "the second sailor has taken the berth of the first")

        val gold = player.gold
        world.arriveAtPort(port("Cartagena"))
        assertEquals(gold, player.gold, "paid for somebody who is not there yet")
        world.arriveAtPort(port("Havana"))
        assertTrue(player.gold - gold in 300..700)
        assertNull(world.passengerDestination)
        world.putToSea()
        world.wreckage.update(TICK)
        assertEquals(port("Cartagena"), world.passengerDestination)
    }

    @Test
    fun `any ship that passes may have it, but not in the first minute, not the one that sank her, and not in a fight`() {
        world.shipPosition.set(port("Havana").approachPoint)
        val lion = passing()
        wreck(sunkBy = lion.id)
        repeat(8) { world.wreckage.update(20f) }
        assertTrue(told.salvaged.isEmpty(), "whoever sank her has had her chance")

        world.wreckage.afloat.clear()
        val wreck = wreck()
        world.wreckage.update(50f)
        assertTrue(told.salvaged.isEmpty(), "she has hardly gone down")
        val raven = AiShipFactory.pirate(openSea.cpy().add(35f, 0f)).also { world.aiShips += it }
        world.fights.open(raven, lion)
        world.wreckage.update(15f)
        assertTrue(told.salvaged.isEmpty(), "they have other things to do")
        world.fights.withdraw(raven)
        world.fights.withdraw(lion)
        world.wreckage.update(TICK)
        assertEquals(lion to Good.SUGAR, told.salvaged.single())
        assertFalse(wreck in world.wreckage.afloat)
    }

    @Test
    fun `five minutes, and there is nothing left`() {
        wreck()
        world.shipPosition.set(port("Havana").approachPoint)
        repeat(1199) { world.wreckage.update(TICK) }
        assertEquals(1, world.wreckage.afloat.size)
        repeat(2) { world.wreckage.update(TICK) }
        assertTrue(world.wreckage.afloat.isEmpty())
    }
}
