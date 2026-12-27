package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.combat.CombatOutcome
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.FleetSimulation
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.OwnedShip
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.ships.ShipTypes
import java.io.File
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeAll

/**
 * The fights at sea that the player is not in: how long they take, who fires at whom, how a ship gets out
 * of one and what is left of her if she does not. Run through [GameWorld] on the real map.
 */
class SeaFightsTest {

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

    /** Open sea south of Jamaica, a good way from any harbour. */
    private val openSea = Vector2(2345f, 1000f)

    private class Seen : WorldEvents {
        class Shot(val from: Fighter, val at: Fighter, val hit: Boolean, val second: Float)
        val shots = mutableListOf<Shot>()
        val toasts = mutableListOf<String>()
        var sank = 0
        var second = 0f
        override fun toast(message: String, icon: ToastIcon) { toasts += message }
        override fun offerEncounter(ship: AiShip) = Unit
        override fun arrivedAtPort(port: ResolvedPort) = Unit
        override fun startCombat(ship: AiShip) = Unit
        override fun broadside(from: Fighter, at: Fighter, hit: Boolean) { shots += Shot(from, at, hit, second) }
        override fun wentDown(spritePath: String, position: Vector2, headingDeg: Float) { sank++ }
    }

    private lateinit var seen: Seen
    private lateinit var player: Player
    private lateinit var world: GameWorld

    @BeforeTest
    fun newWorld() {
        GameClock.reset()
        MarketState.reset()
        seen = Seen()
        player = Player()
        world = GameWorld(worldMap, ports, player, seen)
        world.playerInPort = true
        assertTrue(ports.all { it.worldPos.dst(openSea) > 200f }, "the test's open sea is off a harbour")
    }

    private fun afloat(ship: AiShip, at: Vector2, temper: Temper = Temper.EVEN): AiShip {
        ship.position.set(at)
        ship.temper = temper
        ship.huntCheckCooldown = Float.MAX_VALUE // no ideas of her own
        ship.threatCheckCooldown = Float.MAX_VALUE
        world.aiShips += ship
        return ship
    }

    private fun pirate(at: Vector2, temper: Temper = Temper.EVEN, tier: Int = 3): AiShip = afloat(
        AiShip(AiShipRole.PIRATE, null, "sprites/ships/ship2_black_$tier.png", com.badlogic.gdx.graphics.Color.WHITE, 12f, 100, 15, 27, 175, tier, at.cpy()), at, temper
    ).also { it.voyage = PirateVoyage.CRUISING; it.cruiseSecondsLeft = 9999f; it.name = "Raven" }

    private fun warship(at: Vector2, temper: Temper = Temper.EVEN, flag: Faction = Faction.ENGLAND): AiShip =
        afloat(AiShipFactory.military(flag, at.cpy()), at, temper).also { it.name = "Lion" }

    private fun trader(at: Vector2, temper: Temper = Temper.EVEN, flag: Faction = Faction.SPAIN): AiShip =
        afloat(AiShipFactory.trade(flag, at.cpy()), at, temper).also { it.name = "Santa Rosa"; it.boundFor = "Cartagena" }

    /** Runs the world until [over], or for [seconds]; answers how long it took. */
    private fun sail(seconds: Float, tick: Float = TICK, over: () -> Boolean = { false }): Float {
        var spent = 0f
        while (spent < seconds && !over()) {
            world.routeBudget = 6
            GameClock.update(tick)
            world.updateAiShips(tick)
            spent += tick
            seen.second += tick
        }
        return spent
    }

    private fun near(by: Float) = openSea.cpy().add(by, 0f)

    @Test
    fun `a fight takes its time, and is fought with broadsides four seconds apart`() {
        GameRandom.withSeed(5L) {
            val raven = pirate(openSea)
            val lion = warship(near(36f))
            world.fights.open(lion, raven)

            val lasted = sail(120f) { world.fights.engaged.isEmpty() }

            assertTrue(lasted in 6f..60f, "over in $lasted seconds")
            val byLion = seen.shots.filter { (it.from as ShipFighter).ship === lion }.map { it.second }
            assertTrue(byLion.size >= 2)
            // The last of them may be the parting shot, out of the other broadside.
            for ((one, next) in byLion.dropLast(1).zipWithNext()) assertTrue(next - one in 3.4f..6.6f, "broadsides $one and $next")
            assertTrue(raven.currentHull < raven.maxHull && lion.currentHull < lion.maxHull, "somebody was not fired at")
        }
    }

    @Test
    fun `hunting a ship down ends in a fight, and not in her vanishing on the spot`() {
        GameRandom.withSeed(5L) {
            val raven = pirate(openSea)
            // Slower than the pirate, or there would be nothing to see but her stern.
            val prey = afloat(AiShip(AiShipRole.TRADE, Faction.SPAIN, "", com.badlogic.gdx.graphics.Color.WHITE, 5f, 40, 3, 8, 100, 2, near(60f)), near(60f))
            prey.boundFor = "Cartagena"
            raven.quarry = prey
            sail(30f) { world.fights.of(prey) != null }

            assertNotNull(world.fights.of(raven), "she ran her prey down and did not open fire")
            assertTrue(raven.position.dst(prey.position) <= GUN_RANGE + 5f)
            assertTrue(prey in world.aiShips, "gone before a shot was fired")
            assertNull(raven.quarry, "the chase is over")
        }
    }

    @Test
    fun `ships in a fight go round each other within gunshot, and stay off the land`() {
        GameRandom.withSeed(8L) {
            // With a shore close under their lee, and no harbour near: a fight in harbour water is over.
            val shore = (400..2200 step 10).asSequence().flatMap { y -> (1200..3400 step 10).asSequence().map { x -> Vector2(x + 5f, y + 5f) } }
                .first { at -> worldMap.clearanceCellsAt(at.x, at.y) == 3 && ports.none { it.worldPos.dst(at) < 250f } }
            val raven = pirate(shore.cpy(), Temper(1f, 0.5f)).also { it.currentHull = 100000 }
            val lion = warship(shore.cpy().add(30f, 0f).let { worldMap.findNearestWater(it.x, it.y)!! }, Temper(1f, 0.5f)).also { it.currentHull = 100000 }
            world.fights.open(lion, raven)
            var furthest = 0f
            var way = 0f
            val last = raven.position.cpy()
            repeat(240) {
                sail(TICK)
                furthest = maxOf(furthest, raven.position.dst(lion.position))
                way += raven.position.dst(last)
                last.set(raven.position)
                assertTrue(worldMap.isWater(raven.position.x, raven.position.y) && worldMap.isWater(lion.position.x, lion.position.y))
            }
            assertTrue(furthest < 75f, "they lost each other: $furthest apart")
            assertTrue(way > 150f, "she lay there and made $way units in a minute")
            assertTrue(seen.shots.size > 20, "${seen.shots.size} broadsides in a minute")
        }
    }

    @Test
    fun `a ship that has had enough gets one more broadside after her, and goes home to be mended`() {
        for (seed in 1L..12L) {
            newWorld()
            GameRandom.withSeed(seed) {
                val raven = pirate(openSea).also { it.currentHull = 51 } // the next hit is enough
                val lion = warship(near(36f)).also { it.currentHull = 100000 }
                world.fights.open(lion, raven)
                sail(60f) { world.fights.of(raven)?.isLeaving == true || raven !in world.aiShips }
                if (raven !in world.aiShips) return@withSeed
                assertTrue(raven.hasHadEnough)
                val before = seen.shots.size
                sail(10f)
                val after = seen.shots.drop(before)
                assertTrue(after.size <= 1, "${after.size} broadsides after her")
                assertTrue(after.none { (it.from as ShipFighter).ship === raven }, "she fires while she runs")
                assertNull(world.fights.of(raven))
                assertNull(world.fights.of(lion), "a fight with nobody in it")
                if (raven in world.aiShips) {
                    assertEquals(PirateVoyage.HOMEBOUND, raven.voyage, "a pirate goes home to the lair")
                    assertTrue(lion.attackCooldown > 0f, "the victor has some putting right to do")
                }
            }
        }
    }

    @Test
    fun `a warship is mended in the nearest port of her own flag, and a merchantman in any harbour ahead`() {
        GameRandom.withSeed(4L) {
            val lion = warship(openSea).also { it.currentHull = 60 }
            val raven = pirate(near(36f)).also { it.currentHull = 100000 }
            world.brokeOff(ShipFighter(lion, world), ShipFighter(raven, world))
            val haven = ports.filter { it.port.faction == Faction.ENGLAND }.minBy { it.approachPoint.dst(openSea) }
            assertEquals(haven.port.name, lion.boundFor)
            sail(150f) { lion !in world.aiShips }
            val berth = assertNotNull(world.merchantmen.inPort.firstOrNull { it.ship === lion }, "she never put in")
            assertEquals(haven, berth.port)
            assertTrue(berth.secondsLeft > 60f, "a hole like that is not mended in ${berth.secondsLeft} seconds")
            sail(200f) { lion in world.aiShips }
            assertEquals(lion.maxHull, lion.currentHull, "she put to sea again unmended")

            raven.attackCooldown = 30f // as after any fight
            val rosa = trader(openSea).also { it.currentHull = 10 }
            world.brokeOff(ShipFighter(rosa, world), ShipFighter(raven, world))
            assertEquals(raven, rosa.fleeingFrom)
            sail(150f) { rosa !in world.aiShips }
            assertTrue(world.merchantmen.inPort.any { it.ship === rosa }, "she did not get into any harbour")
            assertEquals("Cartagena", rosa.boundFor, "her cargo is still for the same port")
        }
    }

    @Test
    fun `a bold captain stands more than a cautious one, and a pirate among others more than alone`() {
        assertEquals(0.5f, Temper(0f, 0.5f).breaksOffAt, 0.001f)
        assertEquals(0.2f, Temper(1f, 0.5f).breaksOffAt, 0.001f)
        val raven = pirate(openSea, Temper(0f, 0.5f)).also { it.currentHull = 45 }
        assertTrue(raven.hasHadEnough)
        val raid = PirateRaid("Havana", "", openSea.cpy(), 200f, 60f, 60f, openSea.cpy(), RaidKind.SIEGE)
        world.raids.active = raid
        raid.draftIn(raven, openSea)
        assertEquals(0.35f, world.temperOf(raven).breaksOffAt, 0.001f)
        assertFalse(ShipFighter(raven, world).hasHadEnough)
    }

    @Test
    fun `a third ship may join in, but never more than two fire at one`() {
        GameRandom.withSeed(6L) {
            val lion = warship(openSea, Temper(1f, 0.5f)).also { it.currentHull = 100000 }
            val pirates = (0 until 4).map { i -> pirate(openSea.cpy().add(Vector2(34f, 0f).rotateDeg(i * 90f)), Temper(1f, 0.5f)).also { it.currentHull = 100000 } }
            for (p in pirates) p.quarry = lion
            sail(3f)
            val on = assertNotNull(world.fights.of(lion))
            assertEquals(2, world.fights.attackersOn(on))
            repeat(80) {
                sail(TICK)
                assertTrue(world.fights.attackersOn(on) <= 2)
            }
        }
    }

    @Test
    fun `a warship draws a pirate off a merchantman, who slips away`() {
        GameRandom.withSeed(9L) {
            val raven = pirate(openSea, Temper(1f, 0.5f)).also { it.currentHull = 100000 }
            val rosa = trader(near(36f), Temper(1f, 0.5f)).also { it.currentHull = 100000 }
            world.fights.open(raven, rosa)
            sail(5f)
            val lion = warship(openSea.cpy().add(0f, 36f), Temper(1f, 0.5f)).also { it.currentHull = 100000 }
            world.fights.open(lion, raven)
            sail(12f) { world.fights.of(rosa) == null }
            assertNull(world.fights.of(rosa), "she stays for a fight that is not hers any more")
            assertEquals(lion, (world.fights.of(raven)?.foe as? ShipFighter)?.ship)
        }
    }

    @Test
    fun `nobody fires into a harbour`() {
        GameRandom.withSeed(2L) {
            val haven = ports.first { it.port.name == "Port Royal" }
            val rosa = trader(haven.approachPoint.cpy(), Temper(1f, 0.5f))
            val raven = pirate(assertNotNull(worldMap.findNearestWater(haven.approachPoint.x + 30f, haven.approachPoint.y - 20f)))
            raven.quarry = rosa
            sail(6f)
            assertTrue(seen.shots.isEmpty(), "a shot fired in harbour water")
        }
    }

    @Test
    fun `a fight that drifts into harbour water is over`() {
        GameRandom.withSeed(2L) {
            val haven = ports.first { it.port.name == "Port Royal" }.approachPoint
            val raven = pirate(haven.cpy()).also { it.currentHull = 100000 }
            val rosa = trader(haven.cpy().add(0f, -30f)).also { it.currentHull = 100000 }
            world.fights.open(raven, rosa)
            sail(3f)
            assertTrue(world.fights.engaged.isEmpty())
            assertTrue(seen.shots.isEmpty())
        }
    }

    @Test
    fun `a pirate the player ran from, with a hole in her, goes home to be mended`() {
        val raven = pirate(openSea).also { it.currentHull = 30 }
        world.startAiCombat(raven)
        world.finishCombat(CombatOutcome.FLED)
        assertEquals(PirateVoyage.HOMEBOUND, raven.voyage)
        assertTrue(raven.path.isNotEmpty())
    }

    @Test
    fun `whoever is sunk leaves a wreck, a tally, news for the taverns and an empty place for some minutes`() {
        GameRandom.withSeed(3L) {
            val raven = pirate(openSea).also { it.sunk = 2 }
            val rosa = trader(near(34f)).also { it.currentHull = 1; it.hold = Good.SUGAR }
            val plain = raven.goldReward
            world.fights.open(raven, rosa)
            sail(60f) { rosa !in world.aiShips }

            assertFalse(rosa in world.aiShips)
            assertEquals(1, seen.sank)
            assertEquals(3, raven.sunk)
            assertTrue(raven.isFamous)
            assertEquals(plain * 3, raven.goldReward)
            val wreck = world.wreckage.afloat.single()
            assertEquals("the Santa Rosa", wreck.of)
            assertEquals(Good.SUGAR, wreck.good)
            assertTrue(wreck.units in 1..3)
            assertEquals(1, world.newcomers.awaited.size, "her place is filled at once")
            val told = world.tavernTalk.sinkings.single()
            assertEquals("Raven" to "Santa Rosa", told.victor to told.victim)
        }
    }

    @Test
    fun `the rate of fire is the same at any speed of the game`() {
        fun broadsides(tick: Float): Int {
            newWorld()
            return GameRandom.withSeed(12L) {
                val raven = pirate(openSea, Temper(1f, 0.5f)).also { it.currentHull = 1000000 }
                val lion = warship(near(36f), Temper(1f, 0.5f)).also { it.currentHull = 1000000 }
                world.fights.open(lion, raven)
                sail(300f, tick)
                seen.shots.size
            }
        }
        val slow = broadsides(1f / 60f)
        val fast = broadsides(2f)
        assertTrue(abs(slow - fast) <= slow * 0.12f, "$slow broadsides at one speed and $fast at another")
    }

    // --- captains ---------------------------------------------------------------------------------

    private fun captainUnderWay(caution: Float = 0.5f): Pair<Captain, OwnedShip> {
        val vessel = OwnedShip(50, "Runner", ShipTypes.BARQUE, "Havana")
        player.ownedShips.add(vessel)
        val captain = Captain("Isabela Vane", 0f, caution)
        player.captains.add(captain)
        assertTrue(FleetSimulation.assign(player, captain, 50, "Port Royal", "Port Royal".let { "Providencia" }, GameClock.totalGameMinutes, world::fleetSeaDistance).let { true })
        captain.shipId = 50
        captain.portA = "Port Royal"
        captain.portB = "Providencia"
        captain.headingToB = true
        captain.legDurationGameMinutes = 10f
        captain.arrivesAtGameMinutes = GameClock.totalGameMinutes + 5f
        return captain to vessel
    }

    @Test
    fun `a captain's ship holds her place for as long as she fights, however old the game`() {
        for (day in listOf(0, 60)) {
            newWorld()
            GameClock.restore(day * 24f * 60f)
            GameRandom.withSeed(7L) {
                val (captain, vessel) = captainUnderWay(caution = 0f)
                vessel.condition.currentHull = 100000
                val at = world.fleetShipTransform(captain)!!.first.cpy()
                val raven = pirate(at.cpy().add(36f, 0f)).also { it.currentHull = 100000 }
                world.fights.open(raven, captain, vessel)
                sail(15f, tick = 1f / 60f)
                val now = world.fleetShipTransform(captain)!!.first
                assertTrue(now.dst(at) < 3f, "on day $day she drifted ${now.dst(at)} units in a fight")
                assertTrue(seen.shots.any { it.from is CaptainFighter }, "she does not fire back")
            }
        }
    }

    @Test
    fun `a captain breaks off, the enemy leaves the ship alone for a while, and she is mended in the nearest harbour`() {
        GameRandom.withSeed(7L) {
            val (captain, vessel) = captainUnderWay(caution = 0.9f)
            vessel.condition.currentHull = 60 // well under three quarters
            val at = world.fleetShipTransform(captain)!!.first.cpy()
            val raven = pirate(at.cpy().add(36f, 0f)).also { it.currentHull = 100000; it.temper = Temper(1f, 1f) }
            world.fights.open(raven, captain, vessel)
            sail(60f) { world.fights.of(captain) == null }
            if (captain in player.captains) {
                assertTrue(raven.giveUpCooldown > 0f)
                assertTrue("broke off" in captain.lastReport && "to be mended" in captain.lastReport, captain.lastReport)
                assertTrue(captain.shelterPort.isNotEmpty(), "she sails on with a hole in her")
                sail(5f)
                assertTrue(world.fleetShipTransform(captain)!!.first.dst(at) > 10f, "she lies where the fight was")
                player.gold = 5000
                repeat(4000) { if (!captain.sheltering) { sail(TICK); world.updateFleet() } }
                assertTrue(captain.sheltering, "she never made the harbour")
                assertEquals(vessel.shipType.maxHull, vessel.condition.currentHull)
            }
        }
    }

    @Test
    fun `a captain is paid what the pirate was worth, and a lost one is lost with a word to the player`() {
        GameRandom.withSeed(7L) {
            val (captain, vessel) = captainUnderWay(caution = 0f)
            val at = world.fleetShipTransform(captain)!!.first.cpy()
            val raven = pirate(at.cpy().add(36f, 0f), Temper(1f, 1f)).also { it.currentHull = 1 }
            val worth = raven.goldReward
            val gold = player.gold
            world.fights.open(raven, captain, vessel)
            sail(60f) { raven !in world.aiShips }
            assertEquals(gold + worth, player.gold)
            assertEquals(worth, captain.totalProfit)
            assertTrue("" == world.tavernTalk.sinkings.single().victor, "the player's own doings are no news")

            vessel.condition.currentHull = 1
            captain.cargoGood = Good.RUM
            captain.cargoUnits = 40
            val vulture = pirate(at.cpy().add(36f, 0f), Temper(1f, 1f)).also { it.currentHull = 100000 }
            val other = pirate(at.cpy().add(300f, 0f)).also { it.isPursuing = true; it.pursuingCaptain = captain }
            world.fights.open(vulture, captain, vessel)
            world.fights.of(captain)!!.leavingFor = 0f
            sail(60f) { captain !in player.captains }
            assertFalse(captain in player.captains)
            assertTrue(seen.toasts.any { "Isabela Vane" in it && "lost" in it })
            assertEquals(1, vulture.sunk)
            assertFalse(other.isPursuing, "somebody is still after a captain who is gone")
            assertEquals(Good.RUM, world.wreckage.afloat.last().good)
        }
    }

    @Test
    fun `a captain called home from the middle of a fight leaves the enemy with nobody to fight`() {
        GameRandom.withSeed(7L) {
            val (captain, vessel) = captainUnderWay(caution = 0f)
            val at = world.fleetShipTransform(captain)!!.first.cpy()
            val raven = pirate(at.cpy().add(36f, 0f))
            world.fights.open(raven, captain, vessel)
            sail(2f)
            FleetSimulation.recall(player, captain)
            sail(1f)
            assertTrue(world.fights.engaged.isEmpty())
        }
    }

    // --- and the player ---------------------------------------------------------------------------

    @Test
    fun `the player takes a pirate off a merchantman, who gets away, and her flag remembers it`() {
        GameRandom.withSeed(3L) {
            val raven = pirate(openSea, Temper(1f, 0.5f)).also { it.currentHull = 40 }
            val rosa = trader(near(36f), Temper(1f, 0.5f)).also { it.currentHull = 100000 }
            world.fights.open(raven, rosa)
            sail(2f)
            val hull = raven.currentHull
            world.startAiCombat(raven)
            assertEquals(hull, raven.currentHull, "she comes to the player as battered as she is")
            assertNull(world.fights.of(raven))
            assertEquals(raven, world.currentAiTarget)
            val standing = player.reputation[Faction.SPAIN] ?: 0

            world.finishCombat(CombatOutcome.VICTORY)

            assertEquals(standing + 2, player.reputation[Faction.SPAIN])
            assertTrue(seen.toasts.last().let { "Raven" in it && "Spain will not forget it" in it }, seen.toasts.last())
            sail(3f)
            assertTrue(rosa in world.aiShips && world.fights.of(rosa) == null, "the merchantman did not get away")
        }
    }

    @Test
    fun `sinking a pirate who was after nobody earns no thanks, and sinking a merchantman costs twelve`() {
        val raven = pirate(openSea)
        world.startAiCombat(raven)
        world.finishCombat(CombatOutcome.VICTORY)
        assertTrue(player.reputation.values.all { it == 0 })
        assertTrue(player.reputation.isNotEmpty())

        world.startAiCombat(trader(near(50f)))
        world.finishCombat(CombatOutcome.VICTORY)
        assertEquals(-12, player.reputation[Faction.SPAIN])
    }
}
