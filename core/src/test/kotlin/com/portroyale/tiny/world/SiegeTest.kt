package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import org.junit.jupiter.api.BeforeAll
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The siege of a town, sailed on the real map: where the pirates lie, whom they go out for, the squadron
 * that comes, and the storm. How a raid is called together and what follows from it is in [RaidsTest].
 */
class SiegeTest {

    companion object {
        private lateinit var worldMap: WorldMap
        private lateinit var ports: List<ResolvedPort>
        private lateinit var cordons: Map<ResolvedPort, List<Vector2>>

        @JvmStatic
        @BeforeAll
        fun loadRealMap() {
            GdxNativesLoader.load()
            val bytes = File("../assets/maps/caribbean_mask.png").readBytes()
            val pixmap = Pixmap(bytes, 0, bytes.size)
            worldMap = WorldMap(pixmap, MapProjection.MAP_WIDTH, MapProjection.MAP_HEIGHT, 10f)
            pixmap.dispose()
            ports = resolvePorts(worldMap)
            cordons = ports.associateWith { Cordon.posts(it, ports, worldMap, 5) }
        }

        private const val TICK = 0.25f
        private const val STOUT = 100000
    }

    private class Seen : WorldEvents {
        var fought: AiShip? = null
        var fromTheFort = 0
        override fun toast(message: String, icon: ToastIcon) = Unit
        override fun offerEncounter(ship: AiShip) = Unit
        override fun arrivedAtPort(port: ResolvedPort) = Unit
        override fun startCombat(ship: AiShip) { fought = ship }
        override fun broadside(from: Fighter, at: Fighter, hit: Boolean) { if (from is Battery) fromTheFort++ }
    }

    private lateinit var seen: Seen
    private lateinit var world: GameWorld
    private val raids get() = world.raids

    @BeforeTest
    fun newWorld() {
        GameClock.reset()
        MarketState.reset()
        seen = Seen()
        world = GameWorld(worldMap, ports, Player(), seen)
        world.playerInPort = true
        world.shipPosition.set(port("Veracruz").approachPoint)
        raids.quietLeft = 1e9f
    }

    private fun port(name: String) = ports.first { it.port.name == name }

    private fun afloat(ship: AiShip, at: Vector2, called: String): AiShip {
        ship.position.set(at)
        ship.temper = Temper.EVEN
        ship.name = called
        ship.voyage = PirateVoyage.CRUISING
        ship.cruiseSecondsLeft = 9999f
        world.aiShips += ship
        return ship
    }

    private fun pirate(at: Vector2, called: String = "Raven", tier: Int = 4): AiShip = afloat(
        AiShip(AiShipRole.PIRATE, null, "sprites/ships/ship2_black_4.png", com.badlogic.gdx.graphics.Color.WHITE, 11f, 125, 19, 34, 200, tier, at.cpy(), 20),
        at, called
    )

    private fun warship(at: Vector2, flag: Faction, called: String = "Lion"): AiShip = afloat(AiShipFactory.military(flag, at.cpy()), at, called)

    private fun trader(at: Vector2, called: String = "Santa Rosa"): AiShip = afloat(AiShipFactory.trade(Faction.SPAIN, at.cpy()), at, called)

    /** Five pirates off [town], all of a size unless [tiers] says otherwise, each lying at her post, and nobody else at sea. */
    private fun besieged(town: String, tiers: List<Int> = List(5) { 4 }): PirateRaid {
        tiers.forEachIndexed { number, tier -> pirate(world.pirateLairAnchor(), "Pirate $number", tier) }
        raids.besiege(port(town))
        val raid = assertNotNull(raids.active)
        raids.update(TICK)
        assertEquals(RaidPhase.SAILING, raid.phase)
        raid.band.forEach { it.position.set(cordons.getValue(port(town)).first()) }
        raids.update(TICK)
        assertEquals(RaidPhase.RAIDING, raid.phase)
        raid.secondsRemaining = 9999f
        raid.responseDelay = 9999f
        for ((pirate, post) in raid.posts) pirate.position.set(post)
        return raid
    }

    private fun sail(seconds: Float, over: () -> Boolean = { false }): Float {
        var spent = 0f
        while (spent < seconds && !over()) {
            world.routeBudget = 6
            world.update(TICK, TICK)
            spent += TICK
        }
        return spent
    }

    private fun PirateRaid.offPost(pirate: AiShip) = posts.getValue(pirate).dst(pirate.position)

    // --- where they lie -----------------------------------------------------------------------

    @Test
    fun `off every town there are five posts, out of every harbour and clear of one another`() {
        for ((town, posts) in cordons) {
            assertEquals(5, posts.size, "not enough posts off ${town.port.name}")
            for ((i, post) in posts.withIndex()) {
                assertTrue(worldMap.clearanceCellsAt(post.x, post.y) >= 2, "a post off ${town.port.name} is hard by the shore")
                assertTrue(ports.none { it.worldPos.dst(post) < WorldScale.PORT_SAFE_RADIUS }, "a post off ${town.port.name} is in a harbour")
                for (other in posts.drop(i + 1)) assertTrue(post.dst(other) >= WorldScale.HULL_CLEARANCE, "two posts off ${town.port.name} are one")
            }
        }
    }

    @Test
    fun `whichever way a ship comes in, one of them sees her`() {
        for ((town, posts) in cordons) for (from in ports) {
            if (from === town) continue
            val way = listOf(from.approachPoint) + assertNotNull(worldMap.findPath(from.approachPoint, town.approachPoint))
            val nearest = way.zipWithNext().filter { (a, b) -> a.dst(b) > 0.1f }.minOf { (a, b) ->
                (0..(a.dst(b) / 5f).toInt() + 1).minOf { step ->
                    val at = Vector2(a).lerp(b, (step * 5f / a.dst(b)).coerceAtMost(1f))
                    posts.minOf { it.dst(at) }
                }
            }
            assertTrue(nearest < 110f, "from ${from.port.name} into ${town.port.name} no nearer than $nearest to a post")
        }
    }

    @Test
    fun `off a coast they lie across the way in, and round a small island on every side of it`() {
        /** The widest gap between them as seen from the town, in degrees. */
        fun gap(name: String): Float {
            val town = port(name)
            val bearings = cordons.getValue(town).map { (MathUtils.atan2(it.y - town.worldPos.y, it.x - town.worldPos.x) * MathUtils.radDeg + 360f) % 360f }.sorted()
            return (bearings.zipWithNext { a, b -> b - a } + (bearings.first() + 360f - bearings.last())).max()
        }
        assertTrue(gap("Port Royal") > 180f, "they lie all round Port Royal, on land as well: ${gap("Port Royal")}")
        assertTrue(gap("Providencia") < 120f, "a way open into Providencia: ${gap("Providencia")}")
    }

    @Test
    fun `round an island they lie near enough to come to each other's help`() {
        for (name in listOf("Providencia", "Nassau", "Grenada", "St John's")) {
            val posts = cordons.getValue(port(name))
            for (post in posts) {
                assertTrue(post.dst(port(name).worldPos) < 105f, "$name: a post ${post.dst(port(name).worldPos)} off")
                for (other in posts) assertTrue(post.dst(other) < 200f, "$name: two of them are ${post.dst(other)} apart")
            }
        }
    }

    @Test
    fun `whoever is attacked off an island has two others at her side before long`() {
        GameRandom.withSeed(18L) {
            val raid = besieged("Providencia")
            raid.band.forEach { it.currentHull = STOUT }
            val alone = raid.band.maxByOrNull { one -> raid.band.filter { it !== one }.minOf { it.position.dst(one.position) } }!!
            val out = Vector2(alone.position).sub(port("Providencia").worldPos).nor()
            val enemies = List(2) { i -> warship(Vector2(alone.position).mulAdd(out, 34f).add(0f, 24f * i), Faction.ENGLAND, "Lion $i").also { it.currentHull = STOUT } }
            enemies.forEach { raid.draftIn(it, raid.centre) }
            raid.squadrons[Faction.ENGLAND] = enemies.toMutableList()
            raid.muster = enemies.first().position.cpy()
            raid.reliefUnderWay = true
            sail(45f) { raid.band.count { world.fights.of(it) != null } >= 3 }
            assertTrue(raid.band.count { world.fights.of(it) != null } >= 3, "the others look on from their posts")
            var furthest = 0f
            sail(40f) { furthest = maxOf(furthest, raid.offPost(alone)); false }
            assertTrue(furthest < 170f, "the fight has gone off $furthest from her post")
        }
    }

    @Test
    fun `before every town there is room for them to draw up and fire on it`() {
        for (town in ports) {
            val line = Cordon.line(town, worldMap, 5)
            assertTrue(line.size >= 3, "room for ${line.size} before ${town.port.name}")
            for ((i, place) in line.withIndex()) {
                assertTrue(worldMap.isWater(place.x, place.y))
                assertTrue(place.dst(town.worldPos) < 80f, "out of range of ${town.port.name}")
                for (other in line.drop(i + 1)) assertTrue(place.dst(other) > 20f)
            }
        }
    }

    // --- the cordon ---------------------------------------------------------------------------

    @Test
    fun `the besiegers make for their posts and lie there`() {
        GameRandom.withSeed(1L) {
            val raid = besieged("Port Royal")
            for (pirate in raid.band) pirate.position.set(raid.posts.values.first())
            sail(90f)
            for (pirate in raid.band) assertTrue(raid.offPost(pirate) < 12f, "${pirate.name} is ${raid.offPost(pirate)} off her post")
            val at = raid.band.map { it.position.cpy() }
            sail(20f)
            raid.band.forEachIndexed { i, pirate -> assertTrue(at[i].dst(pirate.position) < 2f, "${pirate.name} does not lie still") }
        }
    }

    @Test
    fun `whichever way she comes to her post she gets into it, and does not go round and round it`() {
        GameRandom.withSeed(17L) {
            val raid = besieged("Port Royal")
            val pirate = raid.band.first()
            val post = raid.posts.getValue(pirate)
            for (from in 0 until 360 step 45) for (heading in 0 until 360 step 90) {
                pirate.position.set(post).add(Vector2(26f, 0f).rotateDeg(from.toFloat()))
                pirate.headingDeg = heading.toFloat()
                sail(20f)
                assertTrue(raid.offPost(pirate) < 8f, "${raid.offPost(pirate)} off it, from $from and heading $heading")
            }
        }
    }

    @Test
    fun `one of them goes out after a ship that comes too near, and then back to her post`() {
        GameRandom.withSeed(2L) {
            val raid = besieged("Port Royal")
            val nearest = raid.band.first()
            val out = Vector2(raid.posts.getValue(nearest)).sub(raid.centre).nor()
            val rosa = trader(Vector2(raid.posts.getValue(nearest)).mulAdd(out, 100f)).also { it.currentHull = STOUT }
            sail(1f)
            assertEquals(listOf(rosa), raid.band.mapNotNull { it.quarry }, "not one, and only one, went out")
            rosa.position.mulAdd(out, 400f)
            sail(60f)
            assertTrue(raid.band.all { it.quarry == null })
            for (pirate in raid.band) {
                assertTrue(raid.offPost(pirate) < 12f, "${pirate.name} has not come back")
                assertEquals(0f, pirate.giveUpCooldown, "resting, at her post")
            }
        }
    }

    @Test
    fun `none of them goes far after a prize`() {
        GameRandom.withSeed(3L) {
            val raid = besieged("Port Royal")
            val first = raid.band.first()
            val out = Vector2(raid.posts.getValue(first)).sub(raid.centre).nor()
            val rosa = trader(Vector2(raid.posts.getValue(first)).mulAdd(out, 90f)).also { it.currentHull = STOUT }
            var furthest = 0f
            repeat(240) {
                rosa.position.mulAdd(out, 10f * TICK) // a little slower than they are, and never quite caught
                sail(TICK)
                for (pirate in raid.band) furthest = maxOf(furthest, raid.offPost(pirate))
            }
            assertTrue(furthest > 15f, "nobody so much as tried")
            assertTrue(furthest < 175f, "$furthest from her post after one merchantman")
        }
    }

    @Test
    fun `the player is met by one of them as well, who does not go far either`() {
        GameRandom.withSeed(16L) {
            val raid = besieged("Port Royal")
            val first = raid.band.first()
            val post = raid.posts.getValue(first)
            val out = Vector2(post).sub(raid.centre).nor()
            world.playerInPort = false
            world.shipPosition.set(post).mulAdd(out, 140f)
            sail(3f)
            assertTrue(raid.band.none { it.isPursuing }, "gone out after somebody who only looks on")

            world.shipPosition.set(post).mulAdd(out, 100f)
            var furthest = 0f
            var most = 0
            repeat(200) {
                sail(TICK)
                most = maxOf(most, raid.band.count { it.isPursuing })
                for (pirate in raid.band) furthest = maxOf(furthest, raid.offPost(pirate))
                if (raid.band.any { it.isPursuing }) world.shipPosition.mulAdd(out, 10f * TICK) // running, a little slower than she is
            }
            assertEquals(1, most, "so many of them went out at once")
            assertTrue(furthest in 15f..150f, "$furthest from her post after the player")
            world.shipPosition.set(post).mulAdd(out, 600f)
            sail(60f)
            assertTrue(raid.band.all { raid.offPost(it) < 12f }, "somebody has not come back to her post")
        }
    }

    /** The two of [raid] whose posts are nearest to each other, and the player off the first of them, a little nearer to her. */
    private fun besideTwo(raid: PirateRaid, first: (AiShip) -> Boolean = { true }): Pair<AiShip, AiShip> {
        val (one, other) = raid.band.filter(first).flatMap { a -> raid.band.filter { it !== a && !first(it) || it !== a && raid.band.all(first) }.map { a to it } }
            .minBy { (a, b) -> raid.posts.getValue(a).dst(raid.posts.getValue(b)) }
        world.playerInPort = false
        world.shipPosition.set(raid.posts.getValue(one)).lerp(raid.posts.getValue(other), 0.45f)
        return one to other
    }

    @Test
    fun `one who has just let the player go does not keep the others from them`() {
        GameRandom.withSeed(17L) {
            val raid = besieged("Port Royal")
            val (near, next) = besideTwo(raid)
            near.giveUpCooldown = 100f
            sail(2f)
            assertFalse(near.isPursuing)
            assertTrue(next.isPursuing, "with one of them tired of it the way in is open")
        }
    }

    @Test
    fun `one who is no match for the player does not keep a stouter one from them`() {
        GameRandom.withSeed(18L) {
            val raid = besieged("Port Royal", tiers = listOf(1, 4, 4, 4, 4))
            world.player.gold = STOUT
            assertTrue(world.player.buyShip(com.portroyale.tiny.ships.ShipTypes.ALL[2], "Santa Maria", "Havana"))
            val (small, stout) = besideTwo(raid) { it.tier == 1 }
            sail(2f)
            assertFalse(small.isPursuing)
            assertTrue(stout.isPursuing, "the smallest of them has kept the others in")
        }
    }

    @Test
    fun `when one of them is lost the others close the gap, and hold the posts that matter most`() {
        GameRandom.withSeed(19L) {
            val raid = besieged("Port Royal")
            val best = cordons.getValue(port("Port Royal"))
            fun atHerPost(post: Vector2) = raid.pirates(world.aiShips).firstOrNull { it.position.dst(post) < 12f }
            val lost = assertNotNull(atHerPost(best.first()))
            val rosa = trader(Vector2(0f, 0f)).also { world.aiShips -= it } // somebody to be after, a long way from here
            val busy = raid.band.first { it !== lost }
            busy.quarry = rosa
            world.sinkShip(lost, "a test")
            raids.update(TICK)
            assertTrue(raid.posts.values.none { it.epsilonEquals(best.first(), 1f) }, "they moved with one of them out after a prize")

            busy.quarry = null
            sail(45f)
            assertEquals(4, raid.pirates(world.aiShips).size)
            for (post in best.take(4)) assertNotNull(atHerPost(post), "nobody at $post")
            val held = raid.posts.toMap()
            sail(10f)
            assertEquals(held, raid.posts.toMap(), "and they go on changing places")
        }
    }

    @Test
    fun `a warship that comes too near is met, whatever her flag, and the neighbour comes to help`() {
        GameRandom.withSeed(4L) {
            val raid = besieged("Port Royal")
            raid.band.forEach { it.currentHull = STOUT }
            val first = raid.band.first()
            val post = raid.posts.getValue(first)
            val stranger = warship(Vector2(post).add(100f, -10f), Faction.FRANCE).also {
                it.currentHull = STOUT
                it.threatCheckCooldown = Float.MAX_VALUE // she has business on the other side of them, and no eyes for them
                it.huntCheckCooldown = Float.MAX_VALUE
                it.path = listOf(Vector2(post).add(-160f, 10f))
                it.pathIndex = 0
            }
            sail(45f) { world.fights.of(stranger)?.let(world.fights::attackersOn) == 2 }
            assertEquals(2, world.fights.attackersOn(assertNotNull(world.fights.of(stranger), "nobody touched her")))
            assertEquals(3, raid.band.count { world.fights.of(it) == null && raid.offPost(it) < 40f }, "the rest have left the way in open")
        }
    }

    @Test
    fun `those who are not in it keep out of the water off the town`() {
        GameRandom.withSeed(5L) {
            val raid = besieged("Port Royal")
            for (stranger in listOf(pirate(Vector2(2700f, 1000f), "Stranger"), warship(Vector2(2700f, 1000f), Faction.SPAIN))) {
                assertEquals(raid, raids.givesWideBerth(stranger))
                repeat(20) {
                    stranger.path = emptyList()
                    stranger.boundFor = ""
                    stranger.voyage = PirateVoyage.TRANSIT
                    stranger.cruisingGround = null
                    world.routeBudget = 20
                    world.retargetAiShip(stranger)
                    if (raid.contains(assertNotNull(stranger.destination))) return@repeat // the north coast is no further off
                    val way = listOf(stranger.position) + stranger.path
                    for ((a, b) in way.zipWithNext()) for (step in 0..20) {
                        val off = Vector2(a).lerp(b, step / 20f).dst(raid.centre)
                        assertTrue(off > raid.radius - 20f, "${stranger.kind} bound for ${stranger.destination} passes $off off the town")
                    }
                }
            }
            assertNull(raids.givesWideBerth(raid.band.first()))
            assertNull(raids.givesWideBerth(trader(Vector2(2700f, 1000f))), "merchantmen have a rule of their own")
        }
    }

    // --- the squadron -------------------------------------------------------------------------

    @Test
    fun `the squadron gathers some way off and goes in together, straight for the nearest of them`() {
        GameRandom.withSeed(6L) {
            val raid = besieged("Port Royal")
            val near = warship(Vector2(2500f, 1050f), Faction.ENGLAND, "Lion")
            val far = warship(Vector2(3000f, 900f), Faction.ENGLAND, "Tiger")
            val other = warship(Vector2(2450f, 900f), Faction.SPAIN, "Leon")
            raid.responseDelay = 0f
            sail(TICK)
            assertEquals(setOf(near, far), raid.squadrons.getValue(Faction.ENGLAND).toSet())
            assertFalse(raid.holds(other), "somebody else's warship has been called out")
            val muster = assertNotNull(raid.muster)
            assertTrue(muster.dst(raid.centre) > 150f, "they gather in the middle of the pirates")

            sail(200f) { raid.reliefUnderWay }
            assertTrue(raid.reliefUnderWay, "they are waiting still")
            assertTrue(listOf(near, far).all { it.position.dst(muster) < 80f }, "one of them has gone in alone")
            sail(60f) { listOf(near, far).any { world.fights.of(it) != null } }
            assertTrue(listOf(near, far).any { world.fights.of(it) != null }, "and nothing came of it")
        }
    }

    /** A warship on her way to the relief of [raid]'s town, whose power is at war with the player. */
    private fun relieving(raid: PirateRaid, at: Vector2): AiShip {
        world.player.reputation[Faction.ENGLAND] = com.portroyale.tiny.factions.REPUTATION_MIN
        val lion = warship(at, Faction.ENGLAND)
        raid.draftIn(lion, raid.centre)
        raid.squadrons[Faction.ENGLAND] = mutableListOf(lion)
        raid.muster = at.cpy()
        raid.reliefUnderWay = true
        world.playerInPort = false
        return lion
    }

    @Test
    fun `a squadron on its way in turns aside for nobody, but meets an enemy who comes alongside`() {
        GameRandom.withSeed(20L) {
            val raid = besieged("Port Royal")
            val lion = relieving(raid, Vector2(raid.centre).add(0f, -420f))
            world.shipPosition.set(lion.position).add(90f, 0f)
            raid.release(lion)
            sail(1f)
            assertTrue(lion.isPursuing, "until she is sent for she is like any other")

            raid.draftIn(lion, raid.centre)
            repeat(12) {
                world.shipPosition.set(lion.position).add(90f, 0f)
                sail(TICK)
                assertFalse(lion.isPursuing, "she has left the others to go after the player")
            }
            world.shipPosition.set(lion.position).add(5f, 0f)
            world.checkAiEncounters()
            assertEquals(lion, world.pendingEncounter, "they passed through each other")
        }
    }

    @Test
    fun `nobody fights the squadron in a harbour that has no part in it`() {
        GameRandom.withSeed(21L) {
            val raid = besieged("Port Royal")
            val lion = relieving(raid, port("Santiago de Cuba").approachPoint)
            world.shipPosition.set(lion.position).add(5f, 0f)
            world.huntedShip = lion
            world.checkAiEncounters()
            assertNull(seen.fought)
            assertTrue(raids.hasNoRefuge(lion) && !raids.isInTheThick(lion))

            lion.position.set(raid.centre)
            world.shipPosition.set(lion.position).add(5f, 0f)
            world.checkAiEncounters()
            assertEquals(lion, seen.fought, "but before the town itself it is another matter")
        }
    }

    @Test
    fun `a beaten warship is mended in another port of her flag, and has done with this siege`() {
        GameRandom.withSeed(7L) {
            val raid = besieged("Port Royal")
            val lion = warship(Vector2(2500f, 1050f), Faction.ENGLAND)
            raid.responseDelay = 0f
            sail(TICK)
            assertTrue(raid.holds(lion))
            lion.currentHull = 20
            world.brokeOff(ShipFighter(lion, world), ShipFighter(raid.band.first(), world))
            assertFalse(raid.holds(lion))
            assertTrue(lion.boundFor.isNotEmpty() && lion.boundFor != "Port Royal", "bound for ${lion.boundFor}")
            assertEquals(Faction.ENGLAND, port(lion.boundFor).port.faction)
        }
    }

    @Test
    fun `the last warship does not fight on against three`() {
        GameRandom.withSeed(8L) {
            val raid = besieged("Port Royal")
            raid.band.forEach { it.currentHull = STOUT }
            val lion = warship(Vector2(raid.posts.getValue(raid.band.first())).add(50f, 0f), Faction.ENGLAND)
            val tiger = warship(Vector2(lion.position), Faction.ENGLAND, "Tiger")
            raid.responseDelay = 0f
            sail(60f) { world.fights.of(lion) != null && world.fights.of(tiger) != null }
            assertTrue(raid.holds(lion) && raid.holds(tiger), "two of them, and one has gone already")
            world.sinkShip(tiger, "a test")
            sail(20f) { !raid.holds(lion) }
            assertFalse(raid.holds(lion), "she is waiting to be sunk")
            assertTrue(lion in world.aiShips)
        }
    }

    // --- the storm ----------------------------------------------------------------------------

    /** The band of [besieged], sent in. */
    private fun stormed(town: String, stout: Boolean = false): PirateRaid {
        val raid = besieged(town)
        if (stout) raid.band.forEach { it.currentHull = STOUT }
        raid.secondsRemaining = 0f
        sail(TICK)
        assertEquals(RaidPhase.STORMING, raid.phase)
        return raid
    }

    @Test
    fun `when its time comes the band draws up before the town and they fire on each other`() {
        GameRandom.withSeed(9L) {
            val raid = stormed("Port Royal", stout = true)
            val fort = assertNotNull(raid.fort)
            sail(28f)
            assertTrue(raid.band.all { it.position.dst(port("Port Royal").worldPos) < 90f }, "somebody hangs back")
            assertTrue(fort.left < fort.walls, "not a scratch on the walls")
            assertTrue(seen.fromTheFort > 5, "the fort has fired ${seen.fromTheFort} times")
            assertTrue(raid.band.any { it.currentHull < STOUT })
        }
    }

    @Test
    fun `a storm waits until a fight is over, but not for ever`() {
        GameRandom.withSeed(10L) {
            val raid = besieged("Port Royal")
            raid.band.forEach { it.currentHull = STOUT }
            val stubborn = warship(Vector2(raid.posts.getValue(raid.band.first())).add(36f, 0f), Faction.FRANCE).also { it.currentHull = STOUT }
            world.fights.open(stubborn, raid.band.first())
            raid.secondsRemaining = 0f
            sail(20f)
            assertEquals(RaidPhase.RAIDING, raid.phase, "gone in from the middle of a fight")
            sail(50f)
            assertEquals(RaidPhase.STORMING, raid.phase, "one stubborn warship holds up a siege")
        }
    }

    @Test
    fun `when the walls are down they load the best of what is in store and go home with it`() {
        GameRandom.withSeed(11L) {
            val raid = stormed("Port Royal", stout = true)
            sail(90f) { raid.phase == RaidPhase.LOADING }
            assertEquals(RaidPhase.LOADING, raid.phase)
            assertEquals(0f, MarketState.woodWanted("Port Royal"), "plundered before they were alongside")
            val loading = sail(30f) { raids.active == null }
            assertTrue(loading in 8f..12f, "loaded in $loading seconds")
            assertEquals(RaidEnding.PLUNDERED, raids.latest?.ending)
            assertEquals(3, raid.plunder.size)
            assertTrue(MarketState.woodWanted("Port Royal") > 0f)
            assertTrue(raid.band.all { it.laden && it.voyage == PirateVoyage.HOMEBOUND })
        }
    }

    @Test
    fun `a town holds when fewer than three can fight on, or when a minute has got them nowhere`() {
        GameRandom.withSeed(12L) {
            val raid = stormed("Havana")
            raid.band.drop(2).forEach { world.sinkShip(it, "a test") }
            sail(TICK)
            assertEquals(RaidEnding.BEATEN_BACK, raids.latest?.ending)
            assertEquals(0f, MarketState.woodWanted("Havana"))
            assertTrue(raid.band.take(2).none { it.laden })
        }
        newWorld()
        GameRandom.withSeed(13L) {
            val raid = stormed("Havana", stout = true)
            raid.fort!!.left = STOUT
            val lasted = sail(200f) { raids.active == null }
            assertEquals(RaidEnding.BEATEN_BACK, raids.latest?.ending)
            assertTrue(lasted in 55f..80f, "they kept at it for $lasted seconds")
        }
    }

    @Test
    fun `if a squadron had a hand in it, they were driven off`() {
        GameRandom.withSeed(14L) {
            val raid = stormed("Port Royal", stout = true)
            sail(20f)
            val lion = warship(raid.band.first().position.cpy().add(45f, 0f), Faction.ENGLAND).also { it.currentHull = STOUT }
            raid.responseDelay = 0f
            raid.draftIn(lion, raid.centre)
            raid.squadrons.getOrPut(Faction.ENGLAND) { mutableListOf() }.add(lion)
            raid.muster = lion.position.cpy()
            sail(15f) { raid.relieved }
            assertTrue(raid.relieved, "she sailed into a harbour under fire and touched nobody")
            fun turnedOnHer() = raid.band.any { (world.fights.of(it)?.foe as? ShipFighter)?.ship === lion }
            sail(15f) { turnedOnHer() }
            assertTrue(turnedOnHer(), "they went on firing at the walls")
            raid.band.drop(2).forEach { world.sinkShip(it, "a test") }
            sail(TICK)
            assertEquals(RaidEnding.DRIVEN_OFF, raids.latest?.ending)
        }
    }

    @Test
    fun `the walls are as strong as the town is big, and stronger once it has rebuilt`() {
        val small = Fort.of(port("Nassau"), newWalls = false, warships = 0)
        val large = Fort.of(port("Havana"), newWalls = false, warships = 0)
        assertEquals(500 to 1, small.walls to small.guns)
        assertEquals(600 to 3, large.walls to large.guns)
        val rebuilt = Fort.of(port("Nassau"), newWalls = true, warships = 2)
        assertEquals(750, rebuilt.walls)
        assertEquals(4, rebuilt.guns, "a battery more for the new walls, and one for each warship in the harbour")
        assertEquals(4, rebuilt.batteries.map { it.position }.toSet().size)
    }

    @Test
    fun `the harbour of a stormed town is no refuge for those who fight there, and is one for everybody else`() {
        GameRandom.withSeed(15L) {
            val raid = stormed("Port Royal", stout = true)
            val rosa = trader(raid.centre)
            sail(25f)
            assertTrue(raid.band.count(raids::isInTheThick) >= 3)
            assertTrue(raid.band.all { raids.isInTheThick(it) || !world.isNearAnyPort(it.position) }, "one of them is safe")
            assertFalse(raids.isInTheThick(rosa))
            assertNull(world.fights.of(rosa), "a merchantman at the quay was drawn into it")

            // The player lies off the quay, and nothing happens until they go after one of them.
            world.playerInPort = false
            val foe = raid.band.first(raids::isInTheThick)
            world.shipPosition.set(foe.position).add(10f, 0f)
            world.checkAiEncounters()
            assertNull(seen.fought, "attacked in a harbour")
            world.huntedShip = foe
            world.checkAiEncounters()
            assertEquals(foe, seen.fought)
        }
    }
}
