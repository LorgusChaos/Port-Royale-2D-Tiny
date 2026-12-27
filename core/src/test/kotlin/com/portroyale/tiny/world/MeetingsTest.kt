package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.combat.CombatOutcome
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import org.junit.jupiter.api.BeforeAll
import java.io.File
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What ships of the world do when they meet: enemies fight or get out of each other's way, and nobody shoves
 *  anybody aside. */
class MeetingsTest {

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

        private const val TICK = 0.1f
    }

    private object Silent : WorldEvents {
        override fun toast(message: String, icon: ToastIcon) = Unit
        override fun offerEncounter(ship: AiShip) = Unit
        override fun arrivedAtPort(port: ResolvedPort) = Unit
        override fun startCombat(ship: AiShip) = Unit
    }

    /** Open sea south of Jamaica, a good way from any harbour. */
    private val openSea = Vector2(2345f, 1000f)
    private lateinit var world: GameWorld

    @BeforeTest
    fun newWorld() {
        GameClock.reset()
        MarketState.reset()
        world = GameWorld(worldMap, ports, Player(), Silent)
        world.playerInPort = true
        world.raids.quietLeft = 1e9f
    }

    private fun afloat(ship: AiShip, at: Vector2): AiShip {
        ship.position.set(at)
        ship.temper = Temper.EVEN
        ship.huntCheckCooldown = Float.MAX_VALUE // no ideas of her own
        world.aiShips += ship
        return ship
    }

    private fun pirate(at: Vector2, hull: Int = 100): AiShip = afloat(
        AiShip(AiShipRole.PIRATE, null, "sprites/ships/ship2_black_3.png", com.badlogic.gdx.graphics.Color.WHITE, 12f, 100, 15, 27, 175, 3, at.cpy(), 30), at
    ).also { it.voyage = PirateVoyage.CRUISING; it.cruiseSecondsLeft = 9999f; it.currentHull = hull; it.name = "Raven" }

    private fun warship(at: Vector2, flag: Faction = Faction.ENGLAND): AiShip = afloat(AiShipFactory.military(flag, at.cpy()), at).also { it.name = "Lion" }

    private fun trader(at: Vector2): AiShip = afloat(AiShipFactory.trade(Faction.SPAIN, at.cpy()), at).also { it.name = "Santa Rosa"; it.boundFor = "Cartagena" }

    private fun off(by: Float, up: Float = 0f) = openSea.cpy().add(by, up)

    /** Sets [ship] on a straight course for [to]. */
    private fun bound(ship: AiShip, to: Vector2) {
        ship.path = listOf(to.cpy())
        ship.pathIndex = 0
        ship.destination = to.cpy()
        ship.headingDeg = Vector2(to).sub(ship.position).angleDeg()
    }

    private fun sail(seconds: Float, each: () -> Unit = {}) {
        repeat((seconds / TICK).toInt()) {
            world.routeBudget = 6
            world.updateAiShips(TICK)
            each()
        }
    }

    private fun fight(a: AiShip, b: AiShip): Boolean = world.fights.areFoes(a, b)

    // --- enemies ------------------------------------------------------------------------------

    @Test
    fun `enemies who come alongside each other fight, even if both are resting`() {
        GameRandom.withSeed(1L) {
            val raven = pirate(openSea)
            val lion = warship(off(60f))
            for (ship in listOf(raven, lion)) {
                ship.giveUpCooldown = 60f
                ship.attackCooldown = 60f
            }
            sail(TICK * 2)
            assertNull(world.fights.of(raven), "sixty units is not alongside")
            lion.position.set(off(35f))
            sail(TICK * 2)
            assertTrue(fight(raven, lion), "they have sailed past each other without a word")
        }
    }

    @Test
    fun `a pirate on his way home with his takings does not pass a warship by either`() {
        GameRandom.withSeed(2L) {
            val raven = pirate(openSea).also { it.voyage = PirateVoyage.HOMEBOUND; it.laden = true }
            val lion = warship(off(35f))
            sail(TICK * 2)
            assertTrue(fight(raven, lion))
        }
    }

    @Test
    fun `whoever makes off with a hole in her is let go by those who made it, and by nobody else`() {
        GameRandom.withSeed(3L) {
            val raven = pirate(openSea, hull = 10)
            val lion = warship(off(35f)).also { it.attackCooldown = 30f }
            sail(TICK * 2)
            assertNull(world.fights.of(raven), "the fight is over, and begins again")
            lion.position.set(off(400f))
            val tiger = warship(Vector2(raven.position).add(35f, 0f))
            sail(TICK * 2)
            assertTrue(fight(raven, tiger))
        }
    }

    @Test
    fun `a merchantman alongside is safe from a pirate who is resting or on his way home, and from no other`() {
        fun falls(change: AiShip.() -> Unit): Boolean = GameRandom.withSeed(4L) {
            world.aiShips.clear()
            world.fights.engaged.clear()
            val raven = pirate(openSea).also(change)
            val rosa = trader(off(35f))
            sail(TICK * 2)
            fight(raven, rosa)
        }
        assertTrue(falls { })
        assertEquals(false, falls { giveUpCooldown = 60f })
        assertEquals(false, falls { attackCooldown = 60f })
        assertEquals(false, falls { voyage = PirateVoyage.HOMEBOUND })
    }

    @Test
    fun `nobody opens fire in the water of a harbour`() {
        GameRandom.withSeed(5L) {
            val quay = ports.first { it.port.name == "Port Royal" }.approachPoint
            val raven = pirate(quay)
            warship(Vector2(quay).add(20f, 0f))
            sail(TICK * 2)
            assertNull(world.fights.of(raven))
        }
    }

    @Test
    fun `a warship with a hole in her goes round a pirate, and a whole one does not`() {
        fun nearest(hull: Int): Float = GameRandom.withSeed(6L) {
            world.aiShips.clear()
            val raven = pirate(off(170f, 10f))
            val lion = warship(openSea).also { it.currentHull = hull }
            bound(lion, off(330f))
            var nearest = Float.MAX_VALUE
            sail(24f) {
                raven.position.set(off(170f, 10f))
                nearest = minOf(nearest, lion.position.dst(raven.position))
            }
            nearest
        }
        assertTrue(nearest(hull = 160) < 60f, "a whole warship has gone round one pirate")
        assertTrue(nearest(hull = 50) > 90f, "a battered one has gone ${nearest(hull = 50)} from her")
    }

    @Test
    fun `one warship does not go for a pirate among four others as she would for one alone`() {
        fun attacks(others: Int): Int = GameRandom.withSeed(7L) {
            (1..100).count {
                world.aiShips.clear()
                pirate(off(100f))
                repeat(others) { i -> pirate(off(130f, 50f * (i - 1.5f))) }
                val lion = warship(openSea).also { it.huntCheckCooldown = 0f; it.threatCheckCooldown = Float.MAX_VALUE }
                sail(TICK)
                lion.quarry != null
            }
        }
        val alone = attacks(0)
        val five = attacks(4)
        assertTrue(alone > 60, "she lets one pirate go $alone times in a hundred")
        assertEquals(0, five, "she goes for five of them $five times")
    }

    // --- the player slips away ----------------------------------------------------------------

    /** The player at [at] has just got away from a fight with a pirate whose bowsprit is over their stern. */
    private fun slippedAwayFrom(pirate: AiShip, at: Vector2) {
        world.playerInPort = false
        world.shipPosition.set(at)
        world.startAiCombat(pirate)
        world.finishCombat(CombatOutcome.FLED)
    }

    private fun play(seconds: Float) = repeat((seconds / TICK).toInt()) {
        world.routeBudget = 6
        world.update(TICK, TICK)
    }

    @Test
    fun `whoever slips away from a fight leaves the enemy some hulls astern, and she does not follow at once`() {
        GameRandom.withSeed(11L) {
            val raven = pirate(openSea)
            slippedAwayFrom(raven, off(22f))
            val lay = raven.position.cpy()
            play(4.5f)
            assertTrue(raven.position.dst(lay) < 1f, "she has gone ${raven.position.dst(lay)} already")
            assertTrue(world.shipPosition.x > off(22f).x + 40f, "the player's ship lies where she was")
            assertTrue(world.shipPosition.dst(raven.position) > 2f * WorldScale.TYPICAL_SHIP_LENGTH)
            play(20f)
            assertTrue(raven.position.dst(lay) > 30f, "and there she lies for ever")
            assertEquals(NavMode.MANUAL, world.navMode, "nobody has been given the helm back")
        }
    }

    @Test
    fun `the course the player had goes on after it, to the same port`() {
        GameRandom.withSeed(12L) {
            val havana = ports.first { it.port.name == "Havana" }
            // The pirate lies right across the way there.
            world.playerInPort = false
            world.shipPosition.set(openSea)
            assertTrue(world.setCourse(havana.approachPoint, havana))
            val next = world.path.first { it.dst(openSea) > 5f }
            val raven = pirate(Vector2(next).sub(openSea).nor().scl(22f).add(openSea))
            slippedAwayFrom(raven, openSea)
            assertEquals(havana, world.destinationPort)
            play(5f)
            assertTrue(world.shipPosition.dst(raven.position) > 50f, "${world.shipPosition.dst(raven.position)} from her")
            play(10f)
            assertEquals(NavMode.AUTOPILOT, world.navMode)
            assertEquals(havana.approachPoint, world.path.last())
        }
    }

    @Test
    fun `with a shore on that side she makes off along it`() {
        GameRandom.withSeed(13L) {
            val quay = ports.first { it.port.name == "Port Royal" }
            // Off the south coast of Jamaica, the pirate to seaward.
            val inshore = assertNotNull(worldMap.findNearestWater(quay.worldPos.x - 70f, quay.worldPos.y - 45f))
            val raven = pirate(Vector2(inshore).add(0f, -22f))
            slippedAwayFrom(raven, inshore)
            play(6f)
            assertTrue(worldMap.isWater(world.shipPosition.x, world.shipPosition.y))
            assertTrue(world.shipPosition.dst(inshore) > 35f, "she has got no further than ${world.shipPosition.dst(inshore)}")
        }
    }

    @Test
    fun `the player may take the helm at once`() {
        GameRandom.withSeed(14L) {
            slippedAwayFrom(pirate(openSea), off(22f))
            world.sailByHand(0f, 1f, 1f)
            assertEquals(NavMode.MANUAL, world.navMode)
            assertTrue(world.path.isEmpty())
        }
    }

    // --- giving way ---------------------------------------------------------------------------

    @Test
    fun `a ship at anchor is gone round and not pushed aside`() {
        GameRandom.withSeed(8L) {
            val still = warship(off(150f))
            still.path = emptyList()
            still.retargetCooldown = Float.MAX_VALUE
            val rosa = trader(openSea)
            bound(rosa, off(320f))
            val at = still.position.cpy()
            var nearest = Float.MAX_VALUE
            sail(16f) {
                still.position.dst(at).let { assertTrue(it < 30f) }
                nearest = minOf(nearest, rosa.position.dst(still.position))
            }
            assertTrue(rosa.position.x > openSea.x + 200f, "she did not get past")
            assertTrue(nearest > 20f, "she went right through her, $nearest off")
        }
    }

    @Test
    fun `two who meet head on each bear away to the same hand`() {
        GameRandom.withSeed(9L) {
            val one = trader(openSea)
            val two = trader(off(260f))
            bound(one, off(260f))
            bound(two, openSea)
            var nearest = Float.MAX_VALUE
            var aside = 0f
            sail(12f) {
                nearest = minOf(nearest, one.position.dst(two.position))
                aside = maxOf(aside, abs(one.position.y - openSea.y))
            }
            assertTrue(nearest > 24f, "they ran into each other, $nearest off")
            assertTrue(aside in 8f..60f, "one of them went $aside out of her way")
            assertTrue(one.position.x - openSea.x > 150f && openSea.x + 260f - two.position.x > 150f, "neither got past the other")
        }
    }

    @Test
    fun `where a headland would come between a ship and her course she does not bear away`() {
        // The strait out of the bay of Port-au-Prince: ships that gave way there used to be left on the
        // wrong side of a point, and lie against it.
        GameRandom.withSeed(10L) {
            val from = ports.first { it.port.name == "Port-au-Prince" }
            val out = assertNotNull(worldMap.findPath(from.approachPoint, Vector2(2300f, 1190f)))
            val back = assertNotNull(worldMap.findPath(Vector2(2300f, 1190f), from.approachPoint))
            val ships = List(3) { i -> trader(if (i % 2 == 0) from.approachPoint else Vector2(2300f, 1190f)).also { it.path = if (i % 2 == 0) out else back; it.pathIndex = 0 } }
            val was = ships.map { it.position.cpy() }
            for (ship in ships) ship.boundFor = "Havana"
            sail(20f)
            ships.forEachIndexed { i, ship -> assertTrue(ship.position.dst(was[i]) > 90f, "${ship.position} is as far as she got from ${was[i]}") }
        }
    }
}
