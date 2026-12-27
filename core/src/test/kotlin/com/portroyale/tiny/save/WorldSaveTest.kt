package com.portroyale.tiny.save

import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.FleetSimulation
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.ships.ShipTypes
import com.portroyale.tiny.world.AiShip
import com.portroyale.tiny.world.AiShipRole
import com.portroyale.tiny.world.FleetPathEntry
import com.portroyale.tiny.world.GameClock
import com.portroyale.tiny.world.GameWorld
import com.portroyale.tiny.world.LostCargo
import com.portroyale.tiny.world.MapProjection
import com.portroyale.tiny.world.RaidEnding
import com.portroyale.tiny.world.RaidKind
import com.portroyale.tiny.world.RaidOutcome
import com.portroyale.tiny.world.RaidPhase
import com.portroyale.tiny.world.ResolvedPort
import com.portroyale.tiny.world.ShipInPort
import com.portroyale.tiny.world.TavernTalk
import com.portroyale.tiny.world.ToastIcon
import com.portroyale.tiny.world.WorldEvents
import com.portroyale.tiny.world.WorldMap
import com.portroyale.tiny.world.resolvePorts
import org.junit.jupiter.api.AfterEach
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

/**
 * The full save (Project design/decisions/full-save.md): a world saved mid-game - ships under
 * way and in a chase, a raid on its clock, sea events in the water, a captain on a detour, the
 * player on a course - goes through the same JSON the game writes and comes back as the same
 * world, which then carries on exactly as the saved one would have.
 */
class WorldSaveTest {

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

        private const val SEED = 61L
        private const val TICK = 0.25f
    }

    private object Silent : WorldEvents {
        override fun toast(message: String, icon: ToastIcon) = Unit
        override fun offerEncounter(ship: AiShip) = Unit
        override fun startCombat(ship: AiShip) = Unit
        override fun arrivedAtPort(port: ResolvedPort) = Unit
    }

    private lateinit var player: Player
    private lateinit var captain: Captain

    @BeforeTest
    fun setUp() {
        GameClock.reset()
        MarketState.reset()
        player = Player(100_000)
    }

    @AfterEach
    fun tearDown() {
        GameClock.reset()
    }

    private fun port(name: String) = ports.first { it.port.name == name }

    private fun step(world: GameWorld, ticks: Int) = repeat(ticks) {
        world.routeBudget = 6
        world.updateAiShips(TICK)
        world.raids.update(TICK)
    }

    /** A world well into a game, with every kind of state a save has to carry. */
    private fun busyWorld(): GameWorld {
        val world = GameWorld(worldMap, ports, player, Silent)
        world.shipPosition.set(port("Port Royal").approachPoint)
        world.spawnAiShips()

        val sloopId = player.activeShipId
        player.buyShip(ShipTypes.CUTTER, "Runner", "Havana")
        captain = Captain(name = "Test Captain", tradeSense = 0f, caution = 0.5f)
        assertTrue(FleetSimulation.hire(player, captain, sloopId, "Havana", "Portobelo", GameClock.totalGameMinutes, world::fleetSeaDistance))

        step(world, 120)
        world.raids.quietLeft = 0f
        step(world, 1)
        assertNotNull(world.raids.active, "no raid to save")
        step(world, 40)

        // Every reference kind, set outright so the test never depends on one happening.
        val s = world.aiShips
        s[0].quarry = s[1]
        s[2].fleeingFrom = s[3]
        s[4].isPursuing = true
        s[4].pursuingCaptain = captain
        s[6].avoidedThreat = s[7]
        s[8].currentHull = s[8].maxHull / 2
        world.raids.navalEscalation[Faction.SPAIN] = 2
        assertTrue(world.setCourse(port("Havana").approachPoint, port("Havana")))
        world.huntedShip = s[9]
        world.huntLostFor = 12f
        world.fleetShipTransform(captain)
        val drawn = world.fleetPaths.getValue(captain)
        world.fleetPaths[captain] = FleetPathEntry(drawn.origin, drawn.dest, drawn.path, s[10])
        return world
    }

    /** Saved through the very JSON the game writes, and loaded into a new world. */
    private fun roundTrip(world: GameWorld): GameWorld {
        val saved = GameSaveData().also { it.world = WorldSave.capture(world, player) }
        val data = SaveManager.fromJson(SaveManager.toJson(saved))
        val back = GameWorld(worldMap, ports, player, Silent)
        back.shipPosition.set(world.shipPosition)
        assertTrue(WorldSave.restore(assertNotNull(data.world, "the world was not in the save"), back, player))
        return back
    }

    /** Everything about a ship that decides what it does next. */
    private fun fingerprint(ship: AiShip): Map<String, Any?> = linkedMapOf(
        "id" to ship.id, "role" to ship.role, "faction" to ship.faction, "sprite" to ship.spritePath,
        "tint" to Color.rgba8888(ship.tint), "speed" to ship.speed, "maxHull" to ship.maxHull,
        "minDamage" to ship.minDamage, "maxDamage" to ship.maxDamage, "goldReward" to ship.goldReward,
        "tier" to ship.tier, "maneuverability" to ship.maneuverability, "position" to ship.position,
        "headingDeg" to ship.headingDeg, "path" to ship.path, "pathIndex" to ship.pathIndex,
        "trackedWaypoint" to ship.trackedWaypoint, "closestApproach" to ship.closestApproach,
        "stalledFor" to ship.stalledFor, "currentHull" to ship.currentHull, "repairProgress" to ship.repairProgress,
        "quarry" to ship.quarry?.id, "chaseSeconds" to ship.chaseSeconds, "chaseBestRange" to ship.chaseBestRange,
        "chaseStalledFor" to ship.chaseStalledFor, "repathCooldown" to ship.repathCooldown,
        "retargetCooldown" to ship.retargetCooldown, "fleeingFrom" to ship.fleeingFrom?.id,
        "fleeCommitment" to ship.fleeCommitment, "voyage" to ship.voyage, "cruisingGround" to ship.cruisingGround,
        "cruiseSecondsLeft" to ship.cruiseSecondsLeft, "huntCheckCooldown" to ship.huntCheckCooldown,
        "wake" to ship.wake.toList(), "groundCovered" to ship.groundCovered, "odometerMark" to ship.odometerMark,
        "destination" to ship.destination, "routeRelays" to ship.routeRelays, "anchor" to ship.anchor,
        "outbound" to ship.outbound, "attackCooldown" to ship.attackCooldown, "avoidedThreat" to ship.avoidedThreat?.id,
        "threatCheckCooldown" to ship.threatCheckCooldown, "giveUpCooldown" to ship.giveUpCooldown,
        "isPursuing" to ship.isPursuing, "pursuingCaptain" to ship.pursuingCaptain?.name,
        "pursuitSeconds" to ship.pursuitSeconds, "name" to ship.name, "temper" to ship.temper, "sunk" to ship.sunk, "hold" to ship.hold, "boundFor" to ship.boundFor,
        "laden" to ship.laden, "berthMark" to ship.berthMark, "berthedFor" to ship.berthedFor,
        "flightBearing" to ship.flightBearing
    )

    /** The fields where two fleets differ, ship by ship - readable where a whole-list diff is not. */
    private fun differences(a: List<AiShip>, b: List<AiShip>): List<String> {
        if (a.size != b.size) return listOf("fleet of ${a.size} against ${b.size}")
        return a.zip(b).flatMap { (x, y) ->
            val fx = fingerprint(x)
            val fy = fingerprint(y)
            fx.keys.filter { fx[it] != fy[it] }.map { "ship #${x.id}/#${y.id} $it: ${fx[it]} against ${fy[it]}" }
        }
    }

    @Test
    fun `every AI ship comes back where it was, doing what it was doing`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()

            val back = roundTrip(world)

            val diff = differences(world.aiShips, back.aiShips)
            assertTrue(diff.isEmpty(), diff.take(12).joinToString("\n"))
            assertSame(back.aiShips[1], back.aiShips[0].quarry, "the chase points at a copy, not at the ship in the world")
            assertSame(captain, back.aiShips[4].pursuingCaptain)
        }
    }

    @Test
    fun `traders in port, lost cargoes and the talk of the taverns come back too`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()
            val trade = world.merchantmen
            val havana = ports.first { it.port.name == "Havana" }
            val moored = trade.fitOut(havana).also {
                it.hold = Good.TOBACCO
                it.boundFor = "Santo Domingo"
            }
            trade.inPort += ShipInPort(moored, havana, 12.5f)
            trade.lostCargoes += LostCargo(Good.RUM, "San Juan", 40f)
            world.tavernTalk.told = listOf(TavernTalk.News(TavernTalk.Kind.SHORTAGE, "Oranjestad", Good.SUGAR, true))
            world.tavernTalk.toldAt = 30f
            world.tavernTalk.lastCalls["Nassau"] = 20f
            world.pendingEncounter = world.aiShips.first()

            val back = roundTrip(world)

            val berth = back.merchantmen.inPort.last()
            assertEquals("Havana" to 12.5f, berth.port.port.name to berth.secondsLeft)
            assertEquals(fingerprint(moored), fingerprint(berth.ship))
            assertTrue(AiShip.nextId > berth.ship.id, "a ship launched after the load would take the id of one in port")
            val lost = back.merchantmen.lostCargoes.last()
            assertEquals(Triple(Good.RUM, "San Juan", 40f), Triple(lost.good, lost.port, lost.atGameMinutes))
            assertEquals(world.tavernTalk.told, back.tavernTalk.told)
            assertEquals(30f, back.tavernTalk.toldAt)
            assertEquals(20f, back.tavernTalk.lastCalls["Nassau"])
            assertSame(back.aiShips.first(), back.pendingEncounter)
        }
    }

    @Test
    fun `a save from before traders carried cargo keeps its sea and is given what it lacks`() {
        GameRandom.withSeed(SEED) {
            val world = GameWorld(worldMap, ports, player, Silent)
            world.spawnAiShips()
            val old = WorldSave.capture(world, player)
            old.knowsTrade = false
            // As it was: a handful of traders, none with a cargo or a port to their name.
            val traders = old.ships.filter { it.role == "TRADE" }
            old.ships.removeAll(traders.drop(16))
            old.ships.forEach { it.hold = ""; it.boundFor = "" }

            val back = GameWorld(worldMap, ports, player, Silent)
            assertTrue(WorldSave.restore(old, back, player))

            assertEquals(old.ships.map { it.id }, back.aiShips.map { it.id }, "the sea is not the one that was saved")
            val atSea = back.aiShips.filter { it.role == AiShipRole.TRADE }
            assertTrue(atSea.all { it.boundFor.isNotEmpty() }, "a trader under way and bound for nowhere")
            for (port in ports) {
                val own = (atSea + back.merchantmen.inPort.map { it.ship }).filter { it.anchor.epsilonEquals(port.approachPoint, 0.01f) }
                assertTrue(own.isNotEmpty(), "${port.port.name} has no trader")
            }
        }
    }

    @Test
    fun `a raid comes back at the same stage, on the same clock, with the same ships`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()
            val raid = world.raids.active!!

            val back = roundTrip(world)
            val again = assertNotNull(back.raids.active, "the raid was lost")

            assertEquals(raid.kind, again.kind)
            assertEquals(raid.label, again.label)
            assertEquals(raid.phase, again.phase)
            assertEquals(raid.secondsRemaining, again.secondsRemaining)
            assertEquals(raid.responseDelay, again.responseDelay)
            assertEquals(raid.gatherSecondsLeft, again.gatherSecondsLeft)
            assertEquals(raid.announced, again.announced)
            assertEquals(raid.responseSent, again.responseSent)
            assertEquals(raid.centre, again.centre)
            assertEquals(raid.rallyPoint, again.rallyPoint)
            // Whoever has gone down since the band was called up is on its list still, and not at sea.
            assertEquals(raid.band.filter { it in world.aiShips }.map { it.id }, again.band.map { it.id })
            assertEquals(raid.displacedAnchors.mapKeys { it.key.id }, again.displacedAnchors.mapKeys { it.key.id })
            assertTrue(again.band.all { member -> back.aiShips.any { it === member } }, "the band is made of copies")
            assertEquals(world.raids.quietLeft, back.raids.quietLeft)
            assertEquals(mapOf(Faction.SPAIN to 2), back.raids.navalEscalation.toMap())
        }
    }

    /** Written by the build of 0.4.6.2 itself, in the middle of a siege: any other "old save" in these tests is
     *  made of today's classes, and would not notice that a field has been dropped. */
    @Test
    fun `a save that 0-4-6-2 wrote opens, and its ships are given names and tempers for good`() {
        val text = checkNotNull(javaClass.getResource("/save-0.4.6.2.json")).readText()
        assertTrue("pursuitBlockedFor" in text && "seaEvents" in text && "\"name\": \"Raven\"" !in text)
        GameRandom.withSeed(SEED) {
            val data = SaveManager.fromJson(text)
            val saved = assertNotNull(data.world)
            val captainsBefore = data.captains.size
            player.ownedShips.clear()
            player.ownedShips.addAll(SaveManager.resolveOwnedShips(data))
            player.captains.clear()
            player.captains.addAll(SaveManager.resolveCaptains(data))
            assertEquals(captainsBefore, player.captains.size)
            val world = GameWorld(worldMap, ports, player, Silent)
            assertTrue(WorldSave.restore(saved, world, player))

            val everybody = world.aiShips + world.merchantmen.inPort.map { it.ship }
            assertEquals(saved.ships.size + saved.inPort.size, everybody.size)
            assertEquals(everybody.size, everybody.map { it.name }.toSet().size, "a name given twice, or not at all")
            assertTrue(everybody.none { it.name.isEmpty() } && everybody.map { it.temper }.toSet().size > 30)
            assertNotNull(world.raids.active)

            val again = roundTrip(world)
            assertEquals(world.aiShips.map { it.name to it.temper }, again.aiShips.map { it.name to it.temper })
            step(again, 200)
        }
    }

    @Test
    fun `fights, wrecks and ships still to come load as they were, and go on the same`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()
            stageFight(world)
            val back = roundTrip(world)
            assertEquals(aftermath(world), aftermath(back))

            fun goOn(of: GameWorld) = GameRandom.withSeed(77L) {
                repeat(60) {
                    of.routeBudget = 6
                    of.updateAiShips(0.25f)
                }
                aftermath(of) + of.aiShips.map { it.name to it.currentHull }.toString()
            }
            com.portroyale.tiny.economy.MarketState.reset()
            val here = goOn(world)
            com.portroyale.tiny.economy.MarketState.reset()
            assertEquals(here, goOn(back))
        }
    }

    /** A siege as it is at this moment: who lies where, the squadron, the walls, and who fires at whom. */
    private fun siegeOf(world: GameWorld): String {
        val raid = world.raids.active ?: return "over: ${world.raids.latest?.ending}"
        return buildString {
            append("${raid.phase} ${raid.secondsRemaining} ${raid.lookCooldown} ${raid.muster} ${raid.musterPatience} ${raid.reliefUnderWay} ${raid.relieved}\n")
            for ((ship, post) in raid.posts) append("${ship.name} for $post at ${ship.position} ${ship.currentHull} ${ship.headingDeg}\n")
            for ((flag, ships) in raid.squadrons) append("$flag ${ships.map { "${it.name} at ${it.position} ${raid.holds(it)}" }}\n")
            raid.fort?.let { append("${it.town.port.name} ${it.left}/${it.walls} ${it.guns}\n") }
            for (f in world.fights.engaged) append("${f.called} ${f.kind} ${f.reload} at ${f.foe?.called} ${f.foe?.position}\n")
        }
    }

    @Test
    fun `a siege, a squadron and a storm load as they were, and go on the same`() {
        for (storming in listOf(false, true)) GameRandom.withSeed(SEED) {
            MarketState.openForTrade()
            val world = busyWorld()
            world.raids.active!!.releaseAll()
            world.raids.active = null
            for (ship in world.aiShips) if (ship.role == AiShipRole.PIRATE) ship.currentHull = ship.maxHull
            val town = port("Santo Domingo")
            world.raids.besiege(town)
            val raid = world.raids.active!!
            raid.band.forEach { it.position.set(raid.rallyPoint) }
            world.raids.update(TICK)
            raid.band.forEach { it.position.set(town.approachPoint) }
            world.raids.update(TICK)
            assertEquals(RaidPhase.RAIDING, raid.phase)
            raid.posts.forEach { (pirate, post) -> pirate.position.set(post) }
            // Without a squadron in the storm, which waits for a fight at sea to be over.
            raid.responseDelay = if (storming) 9999f else 0f
            step(world, 20)
            assertEquals(!storming, raid.squadrons.isNotEmpty() && raid.muster != null)
            if (storming) {
                world.aiShips.removeAll { it.role == AiShipRole.MILITARY }
                raid.secondsRemaining = 0f
                step(world, 1)
                raid.posts.forEach { (pirate, place) -> pirate.position.set(place) }
                step(world, (12f / TICK).toInt())
                assertTrue(raid.fort!!.left < raid.fort!!.walls && world.fights.engaged.size > 4, siegeOf(world))
            }

            val back = roundTrip(world)
            assertEquals(siegeOf(world), siegeOf(back))

            val idsFrom = AiShip.nextId
            val stores = MarketState.snapshot()
            val demand = MarketState.demandSnapshot()
            val swings = MarketState.swingSnapshot()
            GameRandom.withSeed(SEED + 2) { step(world, 100) }
            AiShip.nextId = idsFrom
            MarketState.restore(stores, demand, swings)
            GameRandom.withSeed(SEED + 2) { step(back, 100) }
            assertEquals(siegeOf(world), siegeOf(back), "storming: $storming")
        }
    }

    @Test
    fun `a siege from before the pirates had posts is given them, and a storm from then begins anew`() {
        GameRandom.withSeed(SEED) {
            val text = checkNotNull(javaClass.getResource("/save-0.4.6.2.json")).readText()
            val world = GameWorld(worldMap, ports, player, Silent)
            assertTrue(WorldSave.restore(assertNotNull(SaveManager.fromJson(text).world), world, player))
            val raid = assertNotNull(world.raids.active)
            assertTrue(raid.posts.isEmpty())
            // There were four in a siege then, and some of these four are gone. A siege takes three now.
            for (pirate in world.aiShips.filter { it.role == AiShipRole.PIRATE && !raid.holds(it) }) {
                if (raid.pirates(world.aiShips).size >= 4) break
                raid.draftIn(pirate, raid.centre)
                raid.band += pirate
            }
            assertEquals(4, raid.pirates(world.aiShips).size)
            raid.phase = RaidPhase.RAIDING
            raid.secondsRemaining = 600f
            world.fights.engaged.clear()
            step(world, 2)
            assertEquals(raid.pirates(world.aiShips).toSet(), raid.posts.keys.toSet())
            assertEquals(4, raid.posts.size)

            raid.phase = RaidPhase.STORMING
            raid.posts.clear()
            val back = roundTrip(world)
            step(back, 3)
            assertEquals(RaidPhase.STORMING, back.raids.active?.phase, siegeOf(back))
            assertNotNull(back.raids.active?.fort, "stormed without a shot from the fort")
        }
    }

    @Test
    fun `a squadron called out by an older build goes in, and does not wait for ever to be told where to gather`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()
            world.raids.active!!.releaseAll()
            world.raids.active = null
            val town = port("Santo Domingo")
            world.raids.besiege(town)
            val raid = world.raids.active!!
            raid.phase = RaidPhase.RAIDING
            raid.markAnnounced()
            raid.markResponseSent()
            val lion = world.aiShips.first { it.role == AiShipRole.MILITARY && it.faction == town.port.faction }
            raid.draftIn(lion, raid.centre)
            raid.squadrons[town.port.faction] = mutableListOf(lion)
            assertEquals(null, raid.muster, "as a save from before M17d has it")

            val again = assertNotNull(roundTrip(world).raids.active)
            assertTrue(again.reliefUnderWay && again.muster != null)
            assertEquals(1, again.squadrons.getValue(town.port.faction).size)
        }
    }

    /** Three ships in a fight and one of them making off, a wreck with nobody's room for its cargo, a
     *  warship in port, somebody still to come, and a ship lately sunk. */
    private fun stageFight(world: GameWorld) {
        val at = Vector2(2345f, 1120f)
        val (raven, vulture) = world.aiShips.filter { it.role == com.portroyale.tiny.world.AiShipRole.PIRATE }
        val lion = world.aiShips.first { it.role == com.portroyale.tiny.world.AiShipRole.MILITARY }
        raven.position.set(at)
        lion.position.set(at.x + 36f, at.y)
        vulture.position.set(at.x, at.y + 34f)
        world.fights.open(lion, raven)
        world.fights.open(vulture, lion)
        world.fights.engaged.first { it.position === vulture.position }.leavingFor = 2.5f
        world.fights.engaged.first { it.position === lion.position }.reload = -0.4f
        world.wreckage.afloat += com.portroyale.tiny.world.Wreck(Vector2(2500f, 1100f), "the Belle Etoile", com.portroyale.tiny.economy.Good.SILVER, 2, "Havana", 7, 200f, true)
        world.newcomers.awaited += com.portroyale.tiny.world.Newcomer(com.portroyale.tiny.world.AiShipRole.TRADE, com.portroyale.tiny.factions.Faction.SPAIN, port("Havana").approachPoint.cpy(), 2f)
        val moored = world.aiShips.last { it.role == com.portroyale.tiny.world.AiShipRole.MILITARY && it !== lion }
        world.aiShips.remove(moored)
        world.merchantmen.inPort += com.portroyale.tiny.world.ShipInPort(moored, port("Havana"), 9f)
        world.tavernTalk.sinkings.entries += com.portroyale.tiny.world.Sinking("Raven", "pirate sloop", "Belle Etoile", "French trader", "Havana", 3f)
    }

    private fun aftermath(world: GameWorld): String = buildString {
        val engaged = world.fights.engaged
        for (f in engaged) append("${f.called} at ${f.foe?.called} ${f.reload} ${f.side} ${f.leavingFor} ${f.hull} ${f.position}; ")
        for (w in world.wreckage.afloat) append("${w.of} ${w.good} ${w.units} ${w.sailorFor} ${w.sunkBy} ${w.secondsLeft} ${w.refused} ${w.position}; ")
        for (n in world.newcomers.awaited) append("${n.role} ${n.faction} ${n.home} ${n.secondsLeft}; ")
        for (b in world.merchantmen.inPort) append("${b.ship.name} in ${b.port.port.name} ${b.secondsLeft} ${b.ship.currentHull}; ")
        for (s in world.tavernTalk.sinkings) append("${s.victor} ${s.victorKind} ${s.victim} ${s.victimKind} ${s.near} ${s.atGameMinutes}; ")
    }

    @Test
    fun `the player's course and hunt and the captain's detour come back`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()

            val back = roundTrip(world)

            assertEquals(world.navMode, back.navMode)
            assertEquals(world.path, back.path)
            assertEquals(world.pathIndex, back.pathIndex)
            assertSame(port("Havana"), back.destinationPort)
            assertEquals(world.shipHeadingDeg, back.shipHeadingDeg)
            assertEquals(world.huntedShip?.id, back.huntedShip?.id)
            assertEquals(12f, back.huntLostFor)
            val detour = assertNotNull(back.fleetPaths[captain], "the captain's course was lost")
            assertEquals(world.fleetPaths.getValue(captain).path, detour.path)
            assertEquals(world.aiShips[10].id, detour.avoidedThreat?.id)
            assertTrue(AiShip.nextId > back.aiShips.maxOf { it.id }, "a new ship could take the id of one already at sea")
        }
    }

    @Test
    fun `the loaded world carries on exactly as the saved one would have`() {
        GameRandom.withSeed(SEED) {
            MarketState.openForTrade()
            val world = busyWorld()
            val back = roundTrip(world)
            val idsFrom = AiShip.nextId
            // The markets are one for both worlds, and a trader that puts to sea moves them.
            val stores = MarketState.snapshot()
            val demand = MarketState.demandSnapshot()
            val swings = MarketState.swingSnapshot()

            GameRandom.withSeed(SEED + 1) { step(world, 40) }
            AiShip.nextId = idsFrom
            MarketState.restore(stores, demand, swings)
            GameRandom.withSeed(SEED + 1) { step(back, 40) }

            val diff = differences(world.aiShips, back.aiShips)
            assertTrue(diff.isEmpty(), diff.take(12).joinToString("\n"))
            assertEquals(world.raids.active?.phase, back.raids.active?.phase)
            assertEquals(world.raids.active?.secondsRemaining, back.raids.active?.secondsRemaining)
        }
    }

    @Test
    fun `a siege, the pirates' spirits, new walls and what became of the last raid come back`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()
            world.raids.active!!.releaseAll()
            world.raids.besiege(port("Nassau"))
            val raid = world.raids.active!!
            raid.phase = RaidPhase.STORMING
            raid.markAnnounced()
            raid.told = true
            raid.prizes = 2
            world.raids.daring = 1.75f
            world.raids.walls["Cartagena"] = 1234f
            world.raids.rebuilding += "Campeche"
            world.raids.latest = RaidOutcome(RaidKind.LANE, "Havana", "Nassau", RaidEnding.LADEN, 17f)
            world.merchantmen.turnover["Havana"] = 640f
            val laden = world.aiShips.first { it.role == AiShipRole.PIRATE && it !in raid.band }.also { it.laden = true }
            world.tavernTalk.told = listOf(TavernTalk.News(TavernTalk.Kind.GLUT, "Veracruz", Good.SILVER, lasting = true))

            val back = roundTrip(world)

            val again = assertNotNull(back.raids.active, "the siege was lifted by a save")
            assertEquals("Nassau", back.raids.besieged)
            assertEquals(listOf<Any>(RaidKind.SIEGE, "Nassau", 2, true), listOf<Any>(again.kind, again.label, again.prizes, again.told))
            assertEquals(1.75f, back.raids.daring)
            assertEquals(mapOf("Cartagena" to 1234f), back.raids.walls.toMap())
            assertEquals(setOf("Campeche"), back.raids.rebuilding.toSet())
            val past = assertNotNull(back.raids.latest)
            assertEquals(
                listOf<Any>(RaidKind.LANE, "Havana", "Nassau", RaidEnding.LADEN, 17f),
                listOf<Any>(past.kind, past.portA, past.portB, past.ending, past.atGameMinutes)
            )
            assertEquals(world.merchantmen.turnover.toMap(), back.merchantmen.turnover.toMap())
            val rider = back.aiShips.first { it.id == laden.id }
            assertEquals(laden.goldReward, rider.goldReward)
            assertEquals(laden.worth, rider.worth, "three times as much again")
            assertTrue(back.tavernTalk.told.single().lasting)
        }
    }

    @Test
    fun `a save from before raids had causes goes on with its raid and pirates in ordinary spirits`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()
            val json = SaveManager.toJson(GameSaveData().also { it.world = WorldSave.capture(world, player) })
            // What such a save looks like: none of the names M17b brought.
            val old = SaveManager.fromJson(json).world!!
            old.raid.kind = RaidSaveEntry().kind
            old.raid.portB = "Havana"
            old.pirateDaring = WorldSaveData().pirateDaring
            old.latestRaid = WorldSaveData().latestRaid
            old.turnover = WorldSaveData().turnover

            val back = GameWorld(worldMap, ports, player, Silent)
            assertTrue(WorldSave.restore(old, back, player))

            assertEquals(RaidKind.LANE, assertNotNull(back.raids.active).kind)
            assertEquals(1f, back.raids.daring)
            assertNull(back.raids.latest)
            assertEquals(1f, back.merchantmen.bustle(port("Havana")))
        }
    }

    @Test
    fun `the clock of a hunt that is losing its prey goes on where it was`() {
        GameRandom.withSeed(SEED) {
            val world = GameWorld(worldMap, ports, player, Silent)
            world.shipPosition.set(port("Port Royal").approachPoint)
            world.spawnAiShips()
            val prey = world.aiShips.maxBy { it.position.dst(world.shipPosition) }
            world.huntShip(prey)
            repeat(3) { world.updateShipHunt(TICK) }
            // Out of sight, and the player's ship held where it is: nothing is gained.
            player.condition.fouling = 1f
            val here = world.shipPosition.cpy()
            repeat(20) { world.updateShipHunt(TICK); world.shipPosition.set(here) }
            assertTrue(world.huntLostFor > 4f, "the clock never ran: ${world.huntLostFor}")

            val back = roundTrip(world)
            for (w in listOf(world, back)) w.updateShipHunt(TICK)

            assertEquals(world.huntLostFor, back.huntLostFor, 0.001f)
        }
    }

    @Test
    fun `a captain's course that leads over what is land now is laid again, from where the ship is`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()
            val drawn = world.fleetPaths.getValue(captain)
            val straight = listOf(drawn.path.first(), drawn.path.last()) // over the land between the two
            world.fleetPaths[captain] = FleetPathEntry(drawn.origin, drawn.dest, straight, null)
            // A little way out of Havana, which on that line is still over Cuba.
            GameClock.restore(captain.arrivesAtGameMinutes - captain.legDurationGameMinutes * 0.97f)
            val before = world.fleetShipTransform(captain)!!.first
            assertFalse(worldMap.openRun(straight[0], straight[1], inshore = true), "there is no land between them")

            val back = roundTrip(world)

            val course = back.fleetPaths.getValue(captain).path
            assertTrue(course.size > 3, "it was not laid again")
            // Behind the ship lies what she has sailed; from the first point after her it is sea all the way.
            val ahead = course.drop(2)
            assertTrue(ahead.zipWithNext().all { (a, b) -> worldMap.openRun(a, b, inshore = true) }, "and still leads over land")
            assertEquals(port(drawn.dest).approachPoint, course.last())
            assertTrue(course[1].dst(before) < 1f, "laid from ${course[1]}, and the ship was at $before")
        }
    }

    @Test
    fun `a siege saved with an older chart is off the harbour where the harbour is now`() {
        GameRandom.withSeed(SEED) {
            val town = ports.first { !worldMap.isWater(it.worldPos.x, it.worldPos.y) }
            val world = GameWorld(worldMap, ports, player, Silent)
            world.shipPosition.set(port("Port Royal").approachPoint)
            world.spawnAiShips()
            world.raids.besiege(town)
            val old = WorldSave.capture(world, player)
            old.raid.centre = floatArrayOf(town.worldPos.x, town.worldPos.y) // dry land

            val back = GameWorld(worldMap, ports, player, Silent)
            back.shipPosition.set(world.shipPosition)
            assertTrue(WorldSave.restore(old, back, player))

            assertEquals(town.approachPoint, back.raids.active?.centre)
        }
    }

    @Test
    fun `a save without a world, or with one this build cannot read, restores nothing`() {
        GameRandom.withSeed(SEED) {
            val old = SaveManager.fromJson(SaveManager.toJson(SaveManager.snapshot("T", player, com.badlogic.gdx.math.Vector2(), null)))
            assertNull(old.world, "a player-only save grew a world")

            val world = busyWorld()
            val future = WorldSave.capture(world, player).also { it.version = WORLD_SAVE_VERSION + 1 }
            val target = GameWorld(worldMap, ports, player, Silent)
            target.spawnAiShips()
            val before = target.aiShips.toList()

            assertFalse(WorldSave.restore(future, target, player))
            assertEquals(before, target.aiShips, "an unreadable world was half-loaded")
        }
    }

    @Test
    fun `references to ships, captains and ports that are gone come back empty`() {
        GameRandom.withSeed(SEED) {
            val world = busyWorld()
            val data = SaveManager.fromJson(SaveManager.toJson(GameSaveData().also { it.world = WorldSave.capture(world, player) })).world!!
            val quarryId = world.aiShips[1].id
            data.ships.removeAll { it.id == quarryId }
            data.ships.first { it.id == world.aiShips[4].id }.pursuingCaptain = 99
            data.raid.band = data.raid.band + quarryId
            data.destinationPort = "Atlantis"

            val back = GameWorld(worldMap, ports, player, Silent)
            assertTrue(WorldSave.restore(data, back, player))

            val chaser = back.aiShips.first { it.id == world.aiShips[0].id }
            assertNull(chaser.quarry, "a chase after a ship that is not there")
            val pursuer = back.aiShips.first { it.id == world.aiShips[4].id }
            assertNull(pursuer.pursuingCaptain)
            assertFalse(pursuer.isPursuing, "pursuing a captain who is not in the roster")
            assertTrue(back.raids.active!!.band.none { it.id == quarryId })
            assertNull(back.destinationPort)
        }
    }
}
