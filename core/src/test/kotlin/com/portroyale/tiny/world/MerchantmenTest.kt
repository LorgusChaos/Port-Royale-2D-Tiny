package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import org.junit.jupiter.api.BeforeAll
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The world's trade on the real map: what a merchantman carries, where it goes with it, and what
 *  happens while it is in port and nobody can see it. */
class MerchantmenTest {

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

        private const val SEED = 71L
        private const val TICK = 0.25f
        private val EVERYONE = Ports.ALL.size + MILITARY_SHIPS_PER_FACTION * 4 + PIRATE_SHIP_COUNT
    }

    private class Recorded : WorldEvents {
        val landed = mutableListOf<Pair<String, Good>>()
        val entered = mutableListOf<String>()
        val left = mutableListOf<AiShip>()
        val toasts = mutableListOf<String>()
        override fun toast(message: String, icon: ToastIcon) { toasts += message }
        override fun offerEncounter(ship: AiShip) = Unit
        override fun startCombat(ship: AiShip) = Unit
        override fun arrivedAtPort(port: ResolvedPort) = Unit
        override fun shipEnteredPort(ship: AiShip, port: ResolvedPort) { entered += port.port.name }
        override fun shipLeftPort(ship: AiShip) { left += ship }
        override fun cargoLanded(port: ResolvedPort, good: Good) { landed += port.port.name to good }
    }

    private lateinit var events: Recorded
    private lateinit var world: GameWorld
    private val trade get() = world.merchantmen

    @BeforeTest
    fun setUp() {
        MarketState.reset()
        GameClock.reset()
        events = Recorded()
        world = GameWorld(worldMap, ports, Player(), events)
        world.shipPosition.set(port("Port Royal").approachPoint)
    }

    private fun port(name: String) = ports.first { it.port.name == name }

    private fun step(seconds: Float = TICK) {
        world.routeBudget = 6
        world.updateAiShips(seconds)
    }

    /** A trader from [home] lying at [at], with [hold] aboard for [boundFor]. */
    private fun trader(home: String, at: String = home, hold: Good? = null, boundFor: String = ""): AiShip {
        val ship = trade.fitOut(port(home))
        ship.position.set(port(at).approachPoint)
        ship.hold = hold
        ship.boundFor = boundFor
        world.aiShips += ship
        return ship
    }

    private fun waitFor(ship: AiShip, limit: Float = 120f): Float {
        var waited = 0f
        while (ship !in world.aiShips && waited < limit) {
            step()
            waited += TICK
        }
        return waited
    }

    @Test
    fun `there is one trader to a port and that port is its home`() {
        GameRandom.withSeed(SEED) { world.spawnAiShips() }

        val traders = world.aiShips.filter { it.role == AiShipRole.TRADE }
        assertEquals(ports.size, traders.size)
        for (port in ports) {
            val own = traders.filter { it.anchor.epsilonEquals(port.approachPoint, 0.01f) }
            assertEquals(listOf(port.port.faction), own.map { it.faction }, port.port.name)
        }
    }

    @Test
    fun `a trader that makes its port goes in, lands its cargo and comes out on another voyage`() {
        GameRandom.withSeed(SEED) {
            val ship = trader("Cartagena", at = "Havana", hold = Good.SPICES, boundFor = "Havana")
            val before = MarketState.sellPrice("Havana", Good.SPICES)

            step()

            assertTrue(ship !in world.aiShips, "still to be seen off the harbour")
            assertSame(ship, trade.inPort.single().ship)
            assertEquals(listOf("Havana" to Good.SPICES), events.landed)
            assertTrue(MarketState.sellPrice("Havana", Good.SPICES) < before, "a cargo landed and the price did not notice")
            assertNull(ship.hold)

            val boards = Good.entries.associateWith { MarketState.combinedMultiplier("Havana", it) }
            val waited = waitFor(ship)

            assertTrue(waited in PortStay.MIN_SECONDS - 1f..PortStay.MAX_SECONDS + 15f, "in port for ${waited}s")
            assertEquals(listOf(ship), events.left)
            assertTrue(trade.inPort.isEmpty())
            assertTrue(ship.boundFor.isNotEmpty() && ship.boundFor != "Havana", "bound for \"${ship.boundFor}\"")
            val loaded = assertNotNull(ship.hold, "went out empty from a town with three cheap goods")
            assertTrue(MarketState.combinedMultiplier("Havana", loaded) > boards.getValue(loaded), "what it loaded came from nowhere")
            assertTrue(ship.path.last().dst(port(ship.boundFor).approachPoint) < 20f, "its course does not lead where it is bound")
        }
    }

    @Test
    fun `nobody goes on after a ship that has gone into port`() {
        val ship = trader("Havana", boundFor = "Havana")
        val hunter = AiShipFactory.pirate(Vector2(ship.position)).also {
            it.quarry = ship
            it.fleeingFrom = ship
            it.avoidedThreat = ship
        }
        world.aiShips += hunter

        trade.retarget(ship)
        trade.berthArrivals()

        assertNull(hunter.quarry)
        assertNull(hunter.fleeingFrom)
        assertNull(hunter.avoidedThreat)
    }

    @Test
    fun `a trader driven into another port hides there and comes out with the cargo it had`() {
        GameRandom.withSeed(SEED) {
            val ship = trader("Santiago de Cuba", at = "Havana", hold = Good.COFFEE, boundFor = "Santo Domingo")
            ship.fleeingFrom = AiShipFactory.pirate(port("Veracruz").approachPoint.cpy())
            ship.fleeCommitment = 30f
            val before = MarketState.combinedMultiplier("Havana", Good.COFFEE)

            step()

            assertTrue(ship !in world.aiShips, "it ran for the harbour and stayed outside")
            assertTrue(events.landed.isEmpty(), "sold where it was only hiding")
            assertEquals(before, MarketState.combinedMultiplier("Havana", Good.COFFEE))

            waitFor(ship)

            assertEquals(Good.COFFEE, ship.hold)
            assertEquals("Santo Domingo", ship.boundFor)
            assertTrue(ship.path.last().dst(port("Santo Domingo").approachPoint) < 20f)
        }
    }

    @Test
    fun `a trader with nobody after it does not put into a port it is only passing`() {
        val ship = trader("Santiago de Cuba", at = "Havana", hold = Good.COFFEE, boundFor = "Santo Domingo")
        step()
        assertTrue(ship in world.aiShips)
        assertTrue(ship.path.last().dst(port("Santo Domingo").approachPoint) < 20f)
    }

    @Test
    fun `a sunk trader's cargo never arrives, and its place is taken out of the same home port`() {
        val ship = trader("Havana", hold = Good.TOBACCO, boundFor = "Santo Domingo")
        val before = MarketState.combinedMultiplier("Santo Domingo", Good.TOBACCO)

        world.sinkShip(ship, "Pirate Ship")

        val lost = trade.lostCargoes.single()
        assertEquals(Good.TOBACCO to "Santo Domingo", lost.good to lost.port)
        assertEquals(before, MarketState.combinedMultiplier("Santo Domingo", Good.TOBACCO))
        world.newcomers.update(10 * 60f)
        val next = trade.inPort.single()
        assertEquals("Havana", next.port.port.name)
        assertTrue(next.ship !== ship && next.ship.faction == ship.faction && next.ship.hold == null)
    }

    @Test
    fun `what the player sinks is no news to the player`() {
        world.sinkShip(trader("Havana", hold = Good.TOBACCO, boundFor = "Santo Domingo"), GameWorld.PLAYER_AS_VICTOR)
        assertTrue(trade.lostCargoes.isEmpty())
    }

    @Test
    fun `an hour of trade calls at every port and loses nobody`() {
        GameRandom.withSeed(SEED) {
            MarketState.openForTrade()
            world.spawnAiShips()
            var atSea = 0L
            val ticks = (3600 / TICK).toInt()
            repeat(ticks) {
                MarketState.update(TICK)
                step()
                atSea += world.aiShips.count { it.role == AiShipRole.TRADE }
                assertEquals(EVERYONE, world.aiShips.size + trade.inPort.size + world.newcomers.awaited.size, "ships unaccounted for")
            }
            val quiet = ports.map { it.port.name } - events.entered.toSet()
            assertTrue(quiet.isEmpty(), "nobody called at $quiet in an hour")
            assertTrue(atSea / ticks in 15..21, "${atSea / ticks} traders at sea on average")
            assertTrue(trade.inPort.all { it.secondsLeft > -30f }, "a ship cannot get out of port")
        }
    }

    @Test
    fun `a world lived in before the game starts has moved its prices, and nothing else`() {
        GameRandom.withSeed(SEED) {
            MarketState.openForTrade()
            world.spawnAiShips()
            val before = MarketState.snapshot()

            world.liveIn(300f)

            assertTrue(MarketState.snapshot() != before)
            assertTrue(events.entered.isNotEmpty(), "five minutes and nobody made port")
            assertEquals(0f, GameClock.totalGameMinutes, "the calendar ran before the game began")
            assertTrue(events.toasts.isEmpty(), "messages before the game began: ${events.toasts}")
            assertNull(world.raids.active)
        }
    }

    @Test
    fun `a roster short of traders is filled up port by port`() {
        trader("Havana")
        trade.fillRoster()
        assertEquals(ports.size - 1, trade.inPort.size)
        assertTrue(trade.inPort.none { it.port.port.name == "Havana" })
    }

    // --- pirates off a town ----------------------------------------------------------------------

    /** Pirates on station off [town], as a raid has them, without waiting for them to get there. */
    private fun besiege(town: String): PirateRaid {
        val raid = PirateRaid(
            town, "", port(town).approachPoint.cpy(), 240f, 600f, 600f, port(town).approachPoint.cpy(), RaidKind.SIEGE
        )
        raid.phase = RaidPhase.RAIDING
        world.raids.active = raid
        return raid
    }

    @Test
    fun `nothing puts out of a besieged town, or for one, until the pirates are gone`() {
        GameRandom.withSeed(SEED) {
            val inside = trader("Portobelo", hold = Good.SILVER, boundFor = "Portobelo")
            val bound = trader("Cartagena", at = "Havana", hold = Good.SPICES, boundFor = "Portobelo")
            step()
            assertEquals(1, trade.inPort.size)
            // The other has run into Havana from some trouble, with its cargo still for Portobelo.
            world.aiShips -= bound
            trade.inPort += ShipInPort(bound, port("Havana"), 1f)
            besiege("Portobelo")

            repeat(480) { step() }
            assertTrue(inside !in world.aiShips, "out of a harbour with pirates lying off it")
            assertTrue(bound !in world.aiShips, "off to a town under siege")

            world.raids.active = null
            assertTrue(waitFor(inside) < 20f)
            assertTrue(waitFor(bound) < 20f)
            assertEquals("Portobelo", bound.boundFor)
        }
    }

    @Test
    fun `a trader bound for a besieged town turns back in sight of it and sells its cargo elsewhere`() {
        GameRandom.withSeed(SEED) {
            val bound = trader("Cartagena", hold = Good.SPICES, boundFor = "Portobelo")
            val town = port("Portobelo")
            step()
            besiege("Portobelo")
            var nearest = Float.MAX_VALUE
            var waited = 0f
            while (events.landed.isEmpty() && waited < 400f) {
                step()
                waited += TICK
                if (bound in world.aiShips) nearest = minOf(nearest, bound.position.dst(town.approachPoint))
            }

            assertTrue("Portobelo" !in events.entered, "it slipped in past the pirates")
            assertTrue(nearest in 230f..350f, "it turned back $nearest off, not in sight of the town")
            val (where, what) = events.landed.first()
            assertEquals(Good.SPICES, what)
            assertTrue(where != "Portobelo" && where in events.entered)
        }
    }

    @Test
    fun `a trader already in the harbour's own water when the pirates come goes in`() {
        GameRandom.withSeed(SEED) {
            val town = port("Portobelo")
            val bound = trader("Cartagena", at = "Portobelo", hold = Good.SPICES, boundFor = "Portobelo")
            bound.position.set(waterOff(town, 65f))
            besiege("Portobelo")

            repeat(80) { step() }

            assertEquals(listOf("Portobelo" to Good.SPICES), events.landed)
        }
    }

    @Test
    fun `whichever way it came, a trader that turns back keeps out of the besiegers' water`() {
        for ((index, name) in listOf("Port Royal", "Havana", "Santo Domingo", "Grenada", "Willemstad").withIndex()) {
            GameRandom.withSeed(SEED + index) {
                val town = port(name)
                val bound = (0 until 360 step 30)
                    .map { Vector2(420f, 0f).rotateDeg(it.toFloat()).add(town.approachPoint) }
                    .filter { worldMap.isWater(it.x, it.y) }
                    .map { at -> trader("Cartagena", hold = Good.SPICES, boundFor = name).also { it.position.set(at); it.temper = Temper.EVEN } }
                besiege(name)
                val turned = HashSet<AiShip>()
                val watched = bound.toMutableSet()
                repeat(400) {
                    step()
                    // Until it has made that other port: where it goes from there is another voyage.
                    watched.retainAll(world.aiShips.toSet())
                    for (ship in watched) {
                        if (ship.boundFor != name) turned += ship
                        val off = ship.position.dst(town.approachPoint)
                        // Give or take what she bears away for another who has turned back.
                        assertTrue(off > 225f, "$name: $off off, among the pirates")
                    }
                }
                assertTrue(turned.size >= bound.size / 2, "$name: only ${turned.size} of ${bound.size} turned back")
                world.raids.active = null
                world.aiShips.clear()
                trade.inPort.clear()
            }
        }
    }

    @Test
    fun `one captain in ten does not turn back, and tries to slip through`() {
        GameRandom.withSeed(SEED) {
            val town = port("Port Royal")
            val at = Vector2(420f, 0f).rotateDeg(300f).add(town.approachPoint)
            besiege("Port Royal")
            fun holdsOn(boldness: Float): Boolean {
                world.aiShips.clear()
                val ship = trader("Cartagena", hold = Good.SPICES, boundFor = "Port Royal")
                ship.position.set(at)
                ship.temper = Temper(boldness, 0.5f)
                trade.inPort.clear()
                repeat(400) {
                    if (ship in world.aiShips && ship.boundFor == "Port Royal") step()
                }
                return trade.inPort.any { it.ship === ship && it.port === town }
            }
            assertFalse(holdsOn(0.85f))
            assertTrue(holdsOn(0.95f), "the boldest of them turned back like the rest")
        }
    }

    @Test
    fun `a besieged town is no shelter from the pirates who lie off it`() {
        // A trader sailing past with a pirate after it, and the town the nearest harbour ahead.
        fun hidesIn(besieged: Boolean): List<String> = GameRandom.withSeed(SEED) {
            events.entered.clear()
            world.aiShips.clear()
            val town = port("Portobelo")
            val sea = waterOff(town, 260f)
            val passing = trader("Cartagena", hold = Good.SPICES, boundFor = "Bluefields")
            passing.position.set(Vector2(sea).sub(town.approachPoint).nor().scl(110f).add(town.approachPoint))
            world.aiShips += AiShipFactory.pirate(sea).also {
                it.voyage = PirateVoyage.CRUISING
                it.cruisingGround = sea.cpy()
                it.cruiseSecondsLeft = 600f
                it.quarry = passing
            }
            if (besieged) besiege("Portobelo")
            repeat(160) { step() }
            events.entered.toList()
        }

        assertEquals(listOf("Portobelo"), hidesIn(besieged = false), "the scene proves nothing")
        assertTrue("Portobelo" !in hidesIn(besieged = true), "it hid from the pirates in the town they had come for")
    }

    /** Open water [range] off [town], on the side where there is most of it. */
    private fun waterOff(town: ResolvedPort, range: Float): Vector2 = (0 until 360 step 10)
        .map { Vector2(range, 0f).rotateDeg(it.toFloat()).add(town.worldPos) }
        .filter { worldMap.isWater(it.x, it.y) }
        .maxBy { worldMap.clearanceCellsAt(it.x, it.y) }

    @Test
    fun `no trader chooses a town under siege`() {
        GameRandom.withSeed(SEED) {
            // Everything Havana buys is dear there and dear only there: nobody would go elsewhere.
            repeat(12) { for (good in Good.entries) MarketState.onTraderLoads("Havana", good) }
            fun choices(): List<String> = List(30) {
                val ship = trade.fitOut(port("Santiago de Cuba"))
                trade.inPort += ShipInPort(ship, port("Santiago de Cuba"), 0f)
                world.aiShips.clear()
                waitFor(ship)
                ship.boundFor
            }
            assertTrue("Havana" in choices(), "the sample has nothing to say")
            besiege("Havana")
            assertTrue("Havana" !in choices())
        }
    }

    @Test
    fun `a town that is rebuilding is brought its wood`() {
        GameRandom.withSeed(SEED) {
            world.spawnAiShips()
            MarketState.plunder("Santo Domingo")
            var minutes = 0
            while (MarketState.woodWanted("Santo Domingo") > 0f && minutes < 110) {
                repeat(240) { MarketState.update(TICK); step() }
                minutes++
            }
            assertTrue(minutes < 90, "$minutes minutes, and it would have found the wood by itself in 120")
        }
    }

    @Test
    fun `what a port turns over is counted, and fades`() {
        GameRandom.withSeed(SEED) {
            assertEquals(1f, trade.bustle(port("Havana")), "nothing traded yet, and one port is ahead of the rest")
            trader("Cartagena", at = "Havana", hold = Good.SPICES, boundFor = "Havana")
            step()
            assertEquals(ports.size.toFloat(), trade.bustle(port("Havana")), 0.001f)
            assertEquals(0f, trade.bustle(port("Nassau")))

            val before = trade.turnover.getValue("Havana")
            trade.inPort.clear()
            repeat(30 * 60 * 4) { trade.update(TICK) }
            assertEquals(before / 2.718f, trade.turnover.getValue("Havana"), before * 0.01f)
        }
    }
}
