package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.ships.ShipTypes
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeAll

/** Names and tempers, and what a temper makes of a chase, a meeting with the player and a talk in a tavern. */
class TempersTest {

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

    private fun pirate(at: Vector2, tier: Int, temper: Temper, speed: Float = 12f): AiShip = AiShip(
        AiShipRole.PIRATE, null, "", Color.WHITE, speed, 100, 15, 27, 175, tier, at.cpy()
    ).also {
        it.name = "Raven"
        it.temper = temper
        it.voyage = PirateVoyage.CRUISING
        it.cruiseSecondsLeft = 9999f
        world.aiShips += it
    }

    private fun sail(seconds: Float, over: () -> Boolean): Float {
        var spent = 0f
        while (spent < seconds && !over()) {
            world.routeBudget = 6
            world.updateAiShips(TICK)
            world.checkAiEncounters()
            spent += TICK
        }
        return spent
    }

    @Test
    fun `no name is in two lists, and all of them are written in plain letters`() {
        val all = ShipNames.ALL
        assertEquals(all.size, all.toSet().size, "twice: ${all.groupBy { it }.filter { it.value.size > 1 }.keys}")
        assertTrue(all.all { name -> name.all { it in ' '..'~' } }, "a letter the font of the chart may not have")
        assertTrue(all.none { it.startsWith("The ") || it.startsWith("La ") || it.startsWith("Le ") || it.startsWith("De ") })
        assertTrue(all.none { name -> ports.any { it.port.name == name } }, "a ship named like a harbour")
    }

    @Test
    fun `a name is not given twice, not even when every one of them is taken`() {
        GameRandom.withSeed(4L) {
            val taken = HashSet<String>()
            repeat(120) { assertTrue(taken.add(ShipNames.pick(AiShipRole.PIRATE, null, taken)), "a name given twice") }
            assertTrue("Raven II" in taken)
        }
    }

    @Test
    fun `every ship of a new world has a name of her own, and the name of one just sunk is not given again`() {
        GameRandom.withSeed(4L) {
            world.spawnAiShips()
            assertEquals(world.aiShips.size, world.aiShips.map { it.name }.toSet().size)
            assertTrue(world.aiShips.map { it.temper }.toSet().size > 40, "they are all alike")
            val gone = world.aiShips.first { it.role == AiShipRole.PIRATE }
            world.sinkShip(gone, GameWorld.PLAYER_AS_VICTOR)
            repeat(60) { assertNotEquals(gone.name, world.commission(AiShipFactory.pirate(Vector2())).name) }
        }
    }

    @Test
    fun `one tires of a chase in half a minute, another in two`() {
        assertEquals(30f, Temper(0.5f, 0f).chaseSeconds, 0.01f)
        assertEquals(120f, Temper(0.5f, 1f).chaseSeconds, 0.01f)
        val at = Vector2(2345f, 1000f)
        fun chaseOf(persistence: Float): Float {
            newWorld()
            return GameRandom.withSeed(5L) {
                world.shipPosition.set(at)
                val raven = pirate(at.cpy().add(170f, 0f), 5, Temper(1f, persistence), speed = 6f)
                sail(1f) { raven.isPursuing }
                assertTrue(raven.isPursuing, "she did not go after the player")
                // The player keeps his distance.
                sail(200f) {
                    world.shipPosition.set(raven.position.x - 150f, at.y)
                    !raven.isPursuing
                }.also { assertTrue(raven.giveUpCooldown > 0f, "she gave up and may start again at once") }
            }
        }
        assertEquals(30f, chaseOf(0f), 2f)
        assertEquals(120f, chaseOf(1f), 2f)
    }

    @Test
    fun `a pirate comes round a headland after the player instead of lying off it`() {
        GameRandom.withSeed(5L) {
            val (here, there) = eitherSideOfSomeLand()
            world.shipPosition.set(there)
            val raven = pirate(here, 5, Temper(1f, 1f))
            sail(60f) { told.fought.isNotEmpty() }
            assertEquals(raven, told.fought.singleOrNull(), "at ${raven.position}, the player at $there")
        }
    }

    /** Two places within sight of each other, clear of every harbour, with land between and a way round it
     *  that is not too long. */
    private fun eitherSideOfSomeLand(): Pair<Vector2, Vector2> {
        fun clear(at: Vector2) = worldMap.isWater(at.x, at.y) && worldMap.clearanceCellsAt(at.x, at.y) >= 3 &&
            ports.none { it.worldPos.dst(at) < WorldScale.PORT_SAFE_RADIUS * 1.5f }
        for (x in 1000..3500 step 40) for (y in 400..2200 step 40) {
            val here = Vector2(x.toFloat(), y.toFloat())
            if (!clear(here)) continue
            for (angle in 0 until 360 step 45) {
                val there = Vector2(150f, 0f).rotateDeg(angle.toFloat()).add(here)
                if (!clear(there) || worldMap.openRun(here, there)) continue
                val way = worldMap.findPath(here, there) ?: continue
                if ((listOf(here) + way).zipWithNext { a, b -> a.dst(b) }.sum() in 190f..320f) return here to there
            }
        }
        throw AssertionError("no such place on the chart")
    }

    @Test
    fun `a cautious pirate of the player's own class comes up and asks, and a bold one does not`() {
        val at = Vector2(2345f, 1000f)
        player.loadState(player.gold, ShipTypes.BARQUE, emptyMap())
        fun meet(tier: Int, boldness: Float) {
            newWorld()
            player.loadState(player.gold, ShipTypes.BARQUE, emptyMap())
            world.shipPosition.set(at)
            pirate(at.cpy().add(90f, 0f), tier, Temper(boldness, 1f))
            sail(40f) { told.fought.isNotEmpty() || told.offered.isNotEmpty() }
        }
        meet(tier = 3, boldness = 0.1f)
        assertEquals(1, told.offered.size)
        assertTrue(told.fought.isEmpty())
        val asking = told.offered.single()
        assertTrue(asking.position.dst(world.shipPosition) > Encounters.CONTACT_RADIUS, "she is alongside already")
        world.declineEncounter(asking)
        assertTrue(asking.giveUpCooldown > 0f)

        meet(tier = 3, boldness = 0.9f)
        assertEquals(1, told.fought.size, "a bold one asked first")
        meet(tier = 5, boldness = 0.1f)
        assertEquals(1, told.fought.size, "nobody is afraid of a smaller ship")
    }

    @Test
    fun `a pirate with a hole in her attacks nobody and runs from everybody, except from a boat`() {
        val at = Vector2(2345f, 1000f)
        player.loadState(player.gold, ShipTypes.SLOOP, emptyMap())
        world.shipPosition.set(at)
        val raven = pirate(at.cpy().add(100f, 0f), 5, Temper(0f, 1f))
        assertTrue(world.isHostile(raven, 1))
        assertFalse(world.runsFromPlayer(raven))
        raven.currentHull = 50
        assertFalse(world.isHostile(raven, 1))
        assertTrue(world.runsFromPlayer(raven))
        player.castAdrift()
        assertFalse(world.runsFromPlayer(raven))
    }

    @Test
    fun `a beaten pirate rides at the lair until she has been mended`() {
        GameRandom.withSeed(5L) {
            world.shipPosition.set(port("Havana").approachPoint)
            val raven = pirate(world.pirateLairAnchor(), 3, Temper.EVEN).also { it.currentHull = 20; it.voyage = PirateVoyage.HOMEBOUND }
            sail(60f) { false }
            assertEquals(PirateVoyage.HOMEBOUND, raven.voyage, "out again with ${raven.currentHull} of ${raven.maxHull}")
            sail(120f) { raven.voyage != PirateVoyage.HOMEBOUND }
            assertTrue(raven.currentHull >= 90)
        }
    }

    // --- in the taverns ----------------------------------------------------------------------------

    @Test
    fun `the taverns name a pirate everybody knows, say what she is like and where she is`() {
        val raven = pirate(port("Cartagena").approachPoint.cpy().add(0f, 120f), 4, Temper(0.9f, 0.9f)).also { it.sunk = 3 }
        val news = world.tavernTalk.tell("Havana").first()
        assertEquals(
            "They talk of the Raven, a pirate brigantine: three ships sunk, and ${raven.goldReward}g to whoever sinks her. " +
                "She falls on anything that sails, and never gives up a chase. She was last seen off Cartagena.", news
        )
        raven.sunk = 2
        assertFalse(world.tavernTalk.tell("Havana").any { "Raven" in it })
    }

    @Test
    fun `failing that they tell who sank whom, but not what the player did, nor what is long past`() {
        val at = port("Cartagena").approachPoint.cpy().add(0f, 120f)
        val raven = pirate(at, 4, Temper.EVEN)
        val rosa = AiShipFactory.trade(Faction.SPAIN, at).also { it.name = "Santa Rosa" }
        world.tavernTalk.sinkings.record(rosa, raven)
        val line = "The Raven, a pirate brigantine, has sunk the Santa Rosa, a Spanish trader, off Cartagena."
        assertTrue(line in world.tavernTalk.tell("Havana"))
        world.tavernTalk.sinkings.record(rosa, null)
        assertTrue(line in world.tavernTalk.tell("Havana"), "the player's own doings are told back to them")
        GameClock.restore(21 * 10f)
        assertFalse(line in world.tavernTalk.tell("Havana"))
    }
}
