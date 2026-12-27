package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.economy.Warehouse
import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.ships.ShipTypes
import org.junit.jupiter.api.BeforeAll
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Pirate raids and sinking a ship, run on the real map.
 *
 * Ships do not sail on their own here: moving them is updateAiShips. So a test moves a hull by hand
 * where the story needs it to have got somewhere, and asserts what the raid does about it. Every
 * test fixes the GameRandom seed, so the raid it gets is always the same one.
 */
class RaidsTest {

    companion object {
        private lateinit var worldMap: WorldMap
        private lateinit var ports: List<ResolvedPort>

        /** Once per class: nothing here changes the map, and reading it is the slow part. */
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

        private const val SEED = 21L
        private const val TICK = 0.1f
    }

    private class RecordedEvents : WorldEvents {
        val toasts = mutableListOf<Pair<String, ToastIcon>>()
        override fun toast(message: String, icon: ToastIcon) {
            toasts += message to icon
        }
        override fun offerEncounter(ship: AiShip) = Unit
        override fun arrivedAtPort(port: ResolvedPort) = Unit
        override fun startCombat(ship: AiShip) = Unit
    }

    private lateinit var events: RecordedEvents
    private lateinit var player: Player
    private lateinit var world: GameWorld
    private val raids get() = world.raids

    @BeforeTest
    fun newWorld() {
        MarketState.reset()
        GameClock.reset()
        events = RecordedEvents()
        player = Player()
        world = GameWorld(worldMap, ports, player, events)
        world.spawnAiShips()
    }

    private fun port(name: String) = ports.first { it.port.name == name }

    private fun Vector2.near(other: Vector2) = epsilonEquals(other, 0.01f)

    /** A siege of [town], its band still gathering. */
    private fun siege(town: String = "Portobelo"): PirateRaid {
        raids.besiege(port(town))
        return assertNotNull(raids.active)
    }

    /** A raid on some lane: cowed pirates mostly keep to the sea, and the odd siege is let go. */
    private fun lane(): PirateRaid {
        repeat(60) {
            raids.daring = 0.3f
            raids.quietLeft = 0f
            raids.update(TICK)
            val raid = raids.active ?: return@repeat
            raids.daring = 1f
            if (raid.kind == RaidKind.LANE) return raid
            raid.releaseAll()
            raids.active = null
        }
        fail("sixty raids and not one at sea")
    }

    /** Brings every member of the band to the rally point, which is what sets it out. */
    private fun setOut(raid: PirateRaid) {
        raid.band.forEach { it.position.set(raid.rallyPoint) }
        raids.update(TICK)
        assertEquals(RaidPhase.SAILING, raid.phase)
    }

    /** And from there onto station: the whole band, a ship's length or two apart. */
    private fun onStation(raid: PirateRaid): PirateRaid {
        setOut(raid)
        raid.band.forEachIndexed { i, pirate -> pirate.position.set(raid.centre).add(30f * i, 0f) }
        raids.update(TICK)
        assertEquals(RaidPhase.RAIDING, raid.phase)
        return raid
    }

    /** The world put back to where another raid could begin: nobody hurt, nobody laden, no town
     *  plundered. Cheaper by far than a new one. */
    private fun forgetTheRaid() {
        raids.active?.releaseAll()
        raids.active = null
        raids.walls.clear()
        raids.daring = 1f
        MarketState.reset()
        events.toasts.clear()
        for (ship in world.aiShips) {
            ship.laden = false
            ship.currentHull = ship.maxHull
        }
    }

    // --- when, and where to -------------------------------------------------------------------

    @Test
    fun `a raid comes when the quiet runs out, and says nothing while it gathers`() {
        GameRandom.withSeed(SEED) {
            raids.update(raids.quietLeft * 0.5f)
            assertNull(raids.active, "a raid while the sea should still be quiet")
            raids.update(raids.quietLeft)
            repeat(20) { if (raids.active == null) raids.update(TICK) }
            val raid = assertNotNull(raids.active, "no raid once the quiet ran out")

            assertEquals(RaidPhase.GATHERING, raid.phase)
            assertEquals(if (raid.kind == RaidKind.SIEGE) 5 else 3, raid.band.size, "the wrong number of pirates called up")
            for (pirate in raid.band) {
                assertEquals(AiShipRole.PIRATE, pirate.role)
                assertTrue(pirate.anchor.near(raid.rallyPoint), "${pirate.kind} not sent to the rally point")
            }
            assertTrue(events.toasts.isEmpty(), "a raid still assembling has not happened yet")
        }
    }

    @Test
    fun `bold pirates wear the quiet away sooner than cowed ones`() {
        raids.quietLeft = 100f
        raids.daring = 2f
        raids.update(10f)
        assertEquals(80f, raids.quietLeft, 0.2f)

        raids.quietLeft = 100f
        raids.daring = 0.5f
        raids.update(10f)
        assertEquals(95f, raids.quietLeft, 0.2f)
    }

    @Test
    fun `the pirates' spirits come back to ordinary by themselves`() {
        raids.quietLeft = Float.MAX_VALUE
        raids.daring = 2.5f
        repeat(3 * 60 * 6) { raids.update(10f) }
        assertEquals(1f, raids.daring, 0.05f, "three hours on and still as bold")
    }

    @Test
    fun `bold pirates go for towns and cowed ones keep to the sea`() {
        fun sieges(daring: Float): Int = GameRandom.withSeed(SEED) {
            (1..200).count {
                raids.daring = daring
                raids.quietLeft = 0f
                raids.update(TICK)
                val kind = raids.active?.kind
                forgetTheRaid()
                kind == RaidKind.SIEGE
            }
        }
        assertTrue(sieges(2.5f) > 140, "bold, and ${sieges(2.5f)} towns in 200 raids")
        assertTrue(sieges(0.3f) < 60, "cowed, and ${sieges(0.3f)} towns in 200 raids")
    }

    @Test
    fun `the pirates come where goods have lately changed hands`() {
        GameRandom.withSeed(SEED) {
            world.merchantmen.turnover["Havana"] = 50_000f
            val struck = List(120) {
                raids.daring = 2.5f
                raids.quietLeft = 0f
                raids.update(TICK)
                raids.active?.portA.also { forgetTheRaid() }
            }
            val havana = struck.count { it == "Havana" }
            assertTrue(havana > 70, "all the trade there is goes through Havana, and it was struck $havana times in 120")
        }
    }

    @Test
    fun `the stoutest pirates go for a town and the fastest work a lane`() {
        GameRandom.withSeed(SEED) {
            val pirates = world.aiShips.filter { it.role == AiShipRole.PIRATE }
            val besiegers = siege().band.toSet()
            assertEquals(5, besiegers.size)
            assertTrue(besiegers.minOf { it.currentHull } >= (pirates - besiegers).maxOf { it.currentHull })
            forgetTheRaid()

            val rovers = lane().band.toSet()
            assertEquals(3, rovers.size)
            assertTrue(rovers.minOf { it.speed } >= (pirates - rovers).maxOf { it.speed })
        }
    }

    @Test
    fun `a pirate still carrying the takings of one raid is not called up for the next`() {
        GameRandom.withSeed(SEED) {
            val pirates = world.aiShips.filter { it.role == AiShipRole.PIRATE }
            val richest = pirates.maxBy { it.currentHull }.also { it.laden = true }
            assertFalse(richest in siege().band)
        }
    }

    @Test
    fun `a town still picking itself up is not worth a siege`() {
        GameRandom.withSeed(SEED) {
            for (port in ports) if (port.port.name != "Nassau") MarketState.plunder(port.port.name)
            repeat(60) {
                raids.daring = 2.5f
                raids.quietLeft = 0f
                raids.update(TICK)
                raids.active?.takeIf { it.kind == RaidKind.SIEGE }?.let { assertEquals("Nassau", it.portA) }
                raids.active?.releaseAll()
                raids.active = null
            }
        }
    }

    // --- getting there ------------------------------------------------------------------------

    @Test
    fun `the band sets out only when every member has reached the rally point`() {
        GameRandom.withSeed(SEED) {
            val raid = lane()
            val straggler = raid.band.last()
            raid.band.forEach { it.position.set(raid.rallyPoint) }
            straggler.position.set(ports.maxBy { it.approachPoint.dst(raid.rallyPoint) }.approachPoint)

            raids.update(TICK)
            assertEquals(RaidPhase.GATHERING, raid.phase, "set out without the straggler")

            straggler.position.set(raid.rallyPoint)
            raids.update(TICK)
            assertEquals(RaidPhase.SAILING, raid.phase)
            for (pirate in raid.band) assertTrue(pirate.anchor.near(raid.centre), "${pirate.kind} not bound for the lane")
        }
    }

    @Test
    fun `followers sail in line astern along the water the leader has already crossed`() {
        GameRandom.withSeed(SEED) {
            val raid = lane()
            setOut(raid)
            val leader = assertNotNull(raid.leader(world.aiShips))
            val followers = raid.followers(world.aiShips)
            assertTrue(followers.isNotEmpty())

            world.routeBudget = 1_000
            raids.update(TICK)
            val route = leader.path
            assertTrue(route.isNotEmpty(), "the leader was given no course to the lane")
            // The leader makes some way along its course, a little at a time as a hull does - the
            // route's waypoints can lie hundreds of units apart, and the wake is what it drops on the
            // way between them. The followers are left at the rally point, close enough to the line
            // that they should simply take their places on it.
            var next = 1
            while (leader.position.dst(raid.rallyPoint) < 150f && next <= route.lastIndex) {
                val toGo = Vector2(route[next]).sub(leader.position)
                if (toGo.len() <= 10f) {
                    leader.position.set(route[next])
                    next++
                } else {
                    leader.position.add(toGo.setLength(10f))
                }
                leader.pathIndex = next.coerceAtMost(route.lastIndex)
                raids.update(TICK)
            }
            assertEquals(RaidPhase.SAILING, raid.phase, "still on passage")

            val wake = leader.wake
            for (point in wake) assertTrue(worldMap.isWater(point.x, point.y), "wake on land at $point")
            var ahead = wake.lastIndex
            for (follower in followers) {
                assertEquals(wake, follower.path, "${follower.kind} is not following the wake")
                assertTrue(follower.pathIndex < ahead, "${follower.kind} is not astern of the ship ahead")
                ahead = follower.pathIndex
            }
        }
    }

    /** Put back in line every tick, a follower that met a player too strong for it sailed on past them. */
    @Test
    fun `a follower running from the player is let out of the line, and takes her place again after`() {
        GameRandom.withSeed(SEED) {
            val raid = lane()
            setOut(raid)
            val leader = assertNotNull(raid.leader(world.aiShips))
            val follower = raid.followers(world.aiShips).first { it.tier < 5 }
            // Under way for as long as it takes her to have a place in the line.
            var t = 0f
            while ((leader.wake.size < 2 || follower.path != leader.wake) && t < 120f) {
                world.routeBudget = 6
                world.update(TICK, TICK)
                t += TICK
            }
            assertEquals(leader.wake, follower.path, "never got into line at all")

            player.loadState(0, ShipTypes.GALLEON, emptyMap())
            world.shipPosition.set(follower.position).add(60f, 0f)
            assertTrue(world.runsFromPlayer(follower))
            repeat(10) {
                world.routeBudget = 6
                world.update(TICK, TICK)
            }
            assertTrue(follower.fleeCommitment > 0f, "found no way out at all")
            assertEquals(follower.destination, follower.path.last(), "put back in line with the player alongside")

            world.playerInPort = true
            raids.update(TICK)
            assertEquals(leader.wake, follower.path, "not back in line with the player gone")
        }
    }

    /** A raider on whom time ran out on the way used to turn up, and then leave the shipping be. */
    @Test
    fun `whoever is called up hunts for as long as the raid lasts`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(lane())
            val raider = raid.band.first()
            raider.voyage = PirateVoyage.HOMEBOUND
            raider.cruiseSecondsLeft = 0f

            raids.update(TICK)

            assertEquals(PirateVoyage.CRUISING, raider.voyage)
            assertTrue(raider.cruiseSecondsLeft > 60f)
        }
    }

    @Test
    fun `off a besieged town the band spreads out in the water, not in the harbour`() {
        GameRandom.withSeed(SEED) {
            for (town in ports) {
                val raid = onStation(siege(town.port.name))
                assertTrue(raid.band.all { it.path.isEmpty() }, "still on the course that ends in the harbour of ${town.port.name}")
                val inHarbour = List(20) { assertNotNull(raids.destinationFor(raid.band.first())) }.count { world.isNearAnyPort(it) }
                assertTrue(inHarbour < 4, "$inHarbour stations of 20 off ${town.port.name} are in safe water")
                forgetTheRaid()
            }
        }
    }

    // --- who is told --------------------------------------------------------------------------

    @Test
    fun `a raid near the player is told of when the band gets there and not before`() {
        GameRandom.withSeed(SEED) {
            world.shipPosition.set(port("Portobelo").approachPoint)
            val raid = siege("Portobelo")
            setOut(raid)
            raids.update(TICK)
            assertTrue(events.toasts.isEmpty(), "told of while still on passage")

            raid.band.take(2).forEach { it.position.set(raid.centre) }
            raids.update(TICK)
            assertTrue(events.toasts.isEmpty(), "two sails are no siege yet")
            raid.band[2].position.set(raid.centre)
            raids.update(TICK)

            val (message, icon) = events.toasts.single()
            assertEquals(ToastIcon.Debt, icon)
            assertTrue("Portobelo" in message, message)
        }
    }

    @Test
    fun `a raid that is none of the player's business goes by without a window`() {
        GameRandom.withSeed(SEED) {
            world.shipPosition.set(port("Bridgetown").approachPoint)
            val raid = onStation(siege("Veracruz"))
            raids.update(raid.responseDelay + TICK)
            assertTrue(raid.responseSent)
            for (pirate in raid.band.toList()) world.sinkShip(pirate, "a test")
            raids.update(TICK)

            assertNull(raids.active)
            assertEquals(RaidEnding.DRIVEN_OFF, assertNotNull(raids.latest).ending)
            assertTrue(events.toasts.isEmpty(), "${events.toasts}")
        }
    }

    @Test
    fun `a warehouse in the town or a captain on the route makes a raid the player's business`() {
        GameRandom.withSeed(SEED) {
            world.shipPosition.set(port("Bridgetown").approachPoint)
            player.warehouses["Veracruz"] = Warehouse()
            onStation(siege("Veracruz"))
            assertEquals(1, events.toasts.size, "pirates off a town with the player's goods in it")
            forgetTheRaid()

            player.warehouses.clear()
            player.captains += Captain("A", 0f, 0.5f, shipId = 5, portA = "Havana", portB = "Veracruz", arrivesAtGameMinutes = 1e6f)
            onStation(siege("Veracruz"))
            assertEquals(1, events.toasts.size, "pirates off a town a captain trades with")
        }
    }

    @Test
    fun `a raid the player was told of is told to its end, wherever they are by then`() {
        GameRandom.withSeed(SEED) {
            world.shipPosition.set(port("Portobelo").approachPoint)
            val raid = onStation(siege("Portobelo"))
            events.toasts.clear()
            world.shipPosition.set(port("Bridgetown").approachPoint)
            for (pirate in raid.band.toList()) world.sinkShip(pirate, "a test")

            raids.update(TICK)

            val (message, icon) = events.toasts.single()
            assertEquals("The pirates off Portobelo have been driven off.", message)
            assertEquals(ToastIcon.Property, icon)
        }
    }

    /** REVIEW.md, finding 13: a band that is gone ends its raid in any phase - and a raid nobody was
     *  ever told about ends without a word. */
    @Test
    fun `a raid whose whole band is lost on the way was never heard of`() {
        GameRandom.withSeed(SEED) {
            world.shipPosition.set(port("Portobelo").approachPoint)
            val raid = siege("Portobelo")
            for (pirate in raid.band.toList()) world.sinkShip(pirate, "a test")
            events.toasts.clear()

            raids.update(TICK)

            assertNull(raids.active, "the raid outlived its whole band")
            assertNull(raids.latest)
            assertTrue(events.toasts.isEmpty(), "${events.toasts}")
        }
    }

    // --- the navy -----------------------------------------------------------------------------

    @Test
    fun `after a while the ports' owners send their nearest warships`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(lane())
            raids.update(raid.responseDelay + TICK)

            assertTrue(raid.responseSent)
            val owners = ports.filter { it.port.name in raid.places }.map { it.port.faction }.toSet()
            assertTrue(raid.squadrons.isNotEmpty(), "nobody answered")
            for ((flag, squadron) in raid.squadrons) {
                assertTrue(flag in owners, "$flag owns neither port")
                assertTrue(squadron.isNotEmpty())
                for (warship in squadron) {
                    assertEquals(AiShipRole.MILITARY, warship.role)
                    assertEquals(flag, warship.faction)
                    assertTrue(warship.anchor.near(raid.centre), "${warship.kind} not sent to the trouble")
                }
            }
        }
    }

    @Test
    fun `a town under siege is relieved by its own flag alone, and in strength`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(siege("Port Royal"))
            raids.update(raid.responseDelay + TICK)
            assertEquals(mapOf(Faction.ENGLAND to 2), raid.squadrons.mapValues { it.value.size })
        }
    }

    @Test
    fun `two powers with a stake in the same water share the work`() {
        GameRandom.withSeed(SEED) {
            repeat(40) {
                val raid = onStation(lane())
                raids.update(raid.responseDelay + TICK)
                val owners = ports.filter { it.port.name in raid.places }.map { it.port.faction }.toSet()
                for (squadron in raid.squadrons.values) assertEquals(if (owners.size == 2) 1 else 2, squadron.size, raid.label)
                forgetTheRaid()
            }
        }
    }

    /** They are there for the cargo, and the navy will be along soon enough without being asked. */
    @Test
    fun `a pirate on a raid does not pick a fight with a warship`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(lane())
            val raider = raid.band.first()
            val stranger = world.aiShips.first { it.role == AiShipRole.PIRATE && it !in raid.band }
            val warship = world.aiShips.first { it.role == AiShipRole.MILITARY }
            world.aiShips.retainAll(listOf(raider, warship))
            // So battered that any pirate would fancy its chances.
            warship.currentHull = 1
            warship.position.set(raid.centre).add(60f, 0f)
            raider.position.set(raid.centre)
            raider.huntCheckCooldown = 0f
            warship.huntCheckCooldown = 1e6f
            world.routeBudget = 6
            world.updateAiShips(TICK)
            assertNull(raider.quarry, "a raider off after a warship")

            world.aiShips += stranger
            stranger.position.set(raid.centre)
            stranger.huntCheckCooldown = 0f
            stranger.giveUpCooldown = 0f
            stranger.attackCooldown = 0f
            world.updateAiShips(TICK)
            assertEquals(warship, stranger.quarry, "the sample has nothing to say: nobody would go for this warship")
        }
    }

    // --- how a siege ends ---------------------------------------------------------------------

    @Test
    fun `two pirates left alone give a siege up`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(siege())
            val last = raid.band.last()
            for (pirate in raid.band.take(2)) world.sinkShip(pirate, "a test")
            raids.update(TICK)
            assertEquals(raid, raids.active, "three of them are a siege still")
            world.sinkShip(raid.band[2], "a test")
            raids.daring = 1f

            raids.update(TICK)

            assertNull(raids.active)
            assertEquals(RaidEnding.DRIVEN_OFF, assertNotNull(raids.latest).ending)
            assertEquals(PirateVoyage.HOMEBOUND, last.voyage)
            assertFalse(last.laden)
            assertTrue(raids.daring < 0.6f, "driven off, and their spirits at ${raids.daring}")
            assertEquals(0f, MarketState.woodWanted("Portobelo"), "a town nobody was in is rebuilding")
        }
    }

    @Test
    fun `when the siege has lasted long enough the band goes in and leaves all else alone`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(siege())
            val prey = world.aiShips.first { it.role == AiShipRole.TRADE }
            raid.band.first().quarry = prey
            raid.secondsRemaining = 0f

            raids.update(TICK)

            assertEquals(RaidPhase.STORMING, raid.phase)
            assertEquals("Portobelo", raids.besieged)
            for (pirate in raid.band) {
                assertNull(pirate.quarry, "off after a merchantman")
                assertTrue(assertNotNull(raids.destinationFor(pirate)).dst(port("Portobelo").worldPos) < 80f, "bound elsewhere than for the town")
            }
        }
    }

    @Test
    fun `whoever has not made the harbour in time is not coming`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(siege("Nassau"))
            raid.secondsRemaining = 0f
            raids.update(TICK)
            raid.band.forEach { it.position.set(raid.centre).add(400f, 0f) }
            repeat(100) { if (raids.active != null) raids.update(1f) }

            assertNull(raids.active, "the storm goes on for ever")
            assertEquals(RaidEnding.BEATEN_BACK, assertNotNull(raids.latest).ending, "plundered from out at sea")
        }
    }

    /** A siege of [town] at the point where its walls have come down and the band is alongside. */
    private fun breached(town: String): PirateRaid {
        val raid = onStation(siege(town))
        raid.secondsRemaining = 0f
        raids.update(TICK)
        assertNotNull(raid.fort).left = 0
        raids.update(TICK)
        assertEquals(RaidPhase.LOADING, raid.phase)
        return raid
    }

    @Test
    fun `a plundered town has lost its richest stores and wants wood, and the raiders ride low`() {
        GameRandom.withSeed(SEED) {
            world.shipPosition.set(port("Nassau").approachPoint)
            raids.walls["Nassau"] = 3600f
            val raid = breached("Nassau")
            raids.update(raid.secondsRemaining)
            assertEquals(RaidEnding.PLUNDERED, raids.latest?.ending)

            assertEquals(3, raid.plunder.size)
            for (good in raid.plunder) assertEquals(0f, MarketState.fill("Nassau", good), "$good was left behind")
            assertEquals(15f, MarketState.woodWanted("Nassau"))
            assertFalse("Nassau" in raids.walls, "the new walls have come through it whole")
            assertTrue(raids.daring > 1.5f, "a town plundered, and their spirits at ${raids.daring}")
            for (pirate in raid.band) {
                assertTrue(pirate.laden)
                assertEquals(pirate.worth * 3, pirate.goldReward)
                assertEquals(PirateVoyage.HOMEBOUND, pirate.voyage)
            }
            val (message, icon) = events.toasts.last()
            assertEquals(ToastIcon.Debt, icon)
            for (good in raid.plunder) assertTrue(good.displayName.lowercase() in message, message)
        }
    }

    @Test
    fun `a town that holds sends the raiders home with nothing but its shot in them`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(siege("Havana"))
            raid.secondsRemaining = 0f
            raids.update(TICK)
            raid.band.forEach { it.currentHull -= 20 }
            val hulls = raid.band.map { it.currentHull }
            raids.update(raid.secondsRemaining)
            assertEquals(RaidEnding.BEATEN_BACK, raids.latest?.ending)

            assertEquals(0f, MarketState.woodWanted("Havana"))
            assertTrue(raids.daring < 0.7f)
            assertEquals(hulls, raid.band.map { it.currentHull }, "more shot in them than the fort has fired")
            for (pirate in raid.band) {
                assertFalse(pirate.laden)
                assertEquals(pirate.worth, pirate.goldReward)
            }
        }
    }

    /** A warship of the town's flag, in its harbour. */
    private fun moored(town: String): AiShip {
        val harbour = port(town)
        val ship = world.commission(AiShipFactory.military(harbour.port.faction, harbour.approachPoint.cpy()))
        ship.anchor = harbour.approachPoint.cpy()
        world.merchantmen.inPort += ShipInPort(ship, harbour, 0f)
        return ship
    }

    @Test
    fun `a warship caught in the harbour by a siege does not come out until it is over`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(siege("Portobelo"))
            val warship = moored("Portobelo")
            repeat(200) {
                world.routeBudget = 6
                world.merchantmen.update(TICK)
            }
            assertFalse(warship in world.aiShips, "she came out, one against five")
            raid.releaseAll()
            raids.active = null
            repeat(200) {
                world.routeBudget = 6
                world.merchantmen.update(TICK)
            }
            assertTrue(warship in world.aiShips)
        }
    }

    @Test
    fun `those in other harbours are called out against a raid, but not one that is still being mended`() {
        GameRandom.withSeed(SEED) {
            world.aiShips.removeAll { it.role == AiShipRole.MILITARY }
            val raid = onStation(siege("Portobelo"))
            val here = moored("Portobelo")
            val near = moored("Cartagena")
            val hurt = moored("Cartagena").also { it.currentHull = it.maxHull / 4 }
            world.merchantmen.inPort.forEach { it.secondsLeft = 500f }
            raid.responseDelay = 0f
            raids.update(TICK)
            assertTrue(raid.holds(near), "nobody called her out")
            assertEquals(0f, world.merchantmen.inPort.first { it.ship === near }.secondsLeft)
            assertFalse(raid.holds(hurt) || raid.holds(here))
            // And the raid is not over with her counted as lost before she has left the quay.
            repeat((15f / TICK).toInt()) { // clear water off the harbour is waited for, but not for ever
                world.routeBudget = 6
                if (near !in world.aiShips) world.merchantmen.update(TICK)
            }
            assertTrue(near in world.aiShips)
            assertEquals(1, raid.warships(world.aiShips).size)
        }
    }

    @Test
    fun `a squadron driven off to be mended is a beaten one, and the next is bigger`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(siege("Portobelo"))
            raid.responseDelay = 0f
            raids.update(TICK)
            val squadron = raid.squadrons.getValue(Faction.SPAIN).toList()
            assertTrue(squadron.isNotEmpty())
            for (ship in squadron) raids.leave(ship)
            assertTrue(squadron.all { it in world.aiShips })
            for (pirate in raid.band.toList()) world.sinkShip(pirate, "a test")
            raids.update(TICK)
            assertNull(raids.active)
            assertEquals(3, raids.navalEscalation[Faction.SPAIN])
        }
    }

    @Test
    fun `those who are up for a town wait until there are enough of them, and in the end go to sea`() {
        GameRandom.withSeed(SEED) {
            val pirates = world.aiShips.filter { it.role == AiShipRole.PIRATE }
            for (pirate in pirates.drop(4)) pirate.laden = true
            raids.plan = true
            raids.quietLeft = 0f
            raids.update(TICK)
            assertNull(raids.active, "four of them have gone for a town at once")
            raids.quietLeft = -200f
            raids.update(TICK)
            assertEquals(RaidKind.SIEGE, assertNotNull(raids.active, "they wait for a fifth for ever").kind)
            assertNull(raids.plan)

            // While they gather a fifth comes free.
            raids.active!!.gatherSecondsLeft = 9999f
            pirates.last().laden = false
            raids.update(TICK)
            assertEquals(5, raids.active!!.band.size)
            forgetTheRaid()

            for (pirate in pirates.drop(3)) pirate.laden = true
            raids.plan = true
            raids.quietLeft = -100f
            raids.update(TICK)
            assertNull(raids.active)
            raids.quietLeft = -500f
            raids.update(TICK)
            assertEquals(RaidKind.LANE, assertNotNull(raids.active, "three pirates, and nothing for them to do").kind)
        }
    }

    @Test
    fun `too few who come through for a siege go their ways without a word`() {
        GameRandom.withSeed(SEED) {
            world.shipPosition.set(port("Portobelo").approachPoint)
            val raid = siege()
            setOut(raid)
            raid.band.drop(2).forEach { world.sinkShip(it, "a test") }
            events.toasts.clear()
            raid.band.forEach { it.position.set(raid.centre).add(100f, 0f) }
            raids.update(TICK)
            assertNull(raids.active)
            assertNull(raids.latest)
            assertTrue(events.toasts.isEmpty(), "told of a siege there has not been")
        }
    }

    // --- how a raid at sea ends ---------------------------------------------------------------

    @Test
    fun `a band that has filled its holds goes home with them`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(lane())
            val raider = raid.band.first()
            repeat(3) { raids.countPrize(raider, world.aiShips.first { it.role == AiShipRole.TRADE }) }
            raids.update(TICK)

            assertNull(raids.active, "three prizes and still at it")
            assertEquals(RaidEnding.LADEN, assertNotNull(raids.latest).ending)
            assertTrue(raid.band.all { it.laden })
        }
    }

    @Test
    fun `a raid at sea that has run its time goes home with what it has, or with nothing`() {
        GameRandom.withSeed(SEED) {
            var raid = onStation(lane())
            raid.secondsRemaining = 0f
            raids.update(TICK)
            assertEquals(RaidEnding.EMPTY_HANDED, assertNotNull(raids.latest).ending)
            assertTrue(raid.band.none { it.laden })

            forgetTheRaid()
            raid = onStation(lane())
            raids.countPrize(raid.band.first(), world.aiShips.first { it.role == AiShipRole.TRADE })
            raid.secondsRemaining = 0f
            raids.update(TICK)
            assertEquals(RaidEnding.LADEN, assertNotNull(raids.latest).ending)
        }
    }

    @Test
    fun `only a merchantman taken by the band is a prize`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(lane())
            val trader = world.aiShips.first { it.role == AiShipRole.TRADE }
            val warship = world.aiShips.first { it.role == AiShipRole.MILITARY }
            val stranger = world.aiShips.first { it.role == AiShipRole.PIRATE && it !in raid.band }

            raids.countPrize(stranger, trader)
            raids.countPrize(raid.band.first(), warship)
            assertEquals(0, raid.prizes)
            raids.countPrize(raid.band.first(), trader)
            assertEquals(1, raid.prizes)
        }
    }

    @Test
    fun `what the band takes on its way there does not count, and cannot end a raid as it begins`() {
        GameRandom.withSeed(SEED) {
            val raid = lane()
            val trader = world.aiShips.first { it.role == AiShipRole.TRADE }
            repeat(2) { raids.countPrize(raid.band.first(), trader) }
            setOut(raid)
            repeat(2) { raids.countPrize(raid.band.first(), trader) }
            raid.band.first().position.set(raid.centre)
            repeat(3) { raids.update(TICK) }
            assertEquals(0, raid.prizes)
            assertEquals(RaidPhase.RAIDING, assertNotNull(raids.active, "over before it began").phase)
        }
    }

    @Test
    fun `a raider that has had enough goes home and the raid goes on without it`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(lane())
            val quitter = raid.band.first()

            raids.leave(quitter)

            assertFalse(raid.holds(quitter))
            assertEquals(PirateVoyage.HOMEBOUND, quitter.voyage)
            assertNull(raids.destinationFor(quitter), "the raid still has a place for it")
            raids.update(TICK)
            assertNotNull(raids.active)
        }
    }

    // --- afterwards ---------------------------------------------------------------------------

    @Test
    fun `how a raid came out is talked of for twenty minutes`() {
        GameRandom.withSeed(SEED) {
            val raid = onStation(siege())
            for (pirate in raid.band.toList()) world.sinkShip(pirate, "a test")
            raids.update(TICK)
            assertNotNull(raids.recentOutcome())
            GameClock.update(21 * 60f)
            assertNull(raids.recentOutcome())
        }
    }

    @Test
    fun `a town that has all the wood it wanted has new walls for two hours`() {
        raids.quietLeft = Float.MAX_VALUE
        MarketState.plunder("Nassau")
        raids.update(TICK)
        assertTrue(raids.walls.isEmpty(), "walls before there is any wood")

        repeat(15) { MarketState.onSell("Nassau", Good.WOOD) }
        raids.update(TICK)
        assertEquals(setOf("Nassau"), raids.walls.keys)

        repeat(119) { raids.update(60f) }
        assertEquals(setOf("Nassau"), raids.walls.keys)
        repeat(2) { raids.update(60f) }
        assertTrue(raids.walls.isEmpty(), "the walls are as good as new for ever")
    }

    @Test
    fun `whoever sinks a raider at a town has its owner's thanks`() {
        GameRandom.withSeed(SEED) {
            val raid = siege("Port Royal")
            val raider = raid.band.first()
            assertNull(raids.thanksFor(raider), "thanked for a raid that has not begun")

            onStation(raid)
            assertEquals(Faction.ENGLAND, raids.thanksFor(raider))
            assertEquals(3, player.reputation[Faction.ENGLAND])
            assertEquals(0, player.reputation[Faction.SPAIN], "somebody else has an opinion")

            assertNull(raids.thanksFor(world.aiShips.first { it.role == AiShipRole.PIRATE && it !in raid.band }))
        }
    }

    // --- a ship goes down ---------------------------------------------------------------------

    @Test
    fun `a ship sunk inside a raid leaves a mark on the water, leaves the world and is replaced`() {
        GameRandom.withSeed(SEED) {
            val raid = lane()
            val victim = raid.band.first()
            victim.position.set(raid.centre)
            val hunter = world.aiShips.first { it !in raid.band }
            hunter.quarry = victim
            val fleetSize = world.aiShips.size

            world.sinkShip(victim, "a test")

            assertFalse(world.aiShips.any { it === victim }, "the wreck is still afloat")
            assertEquals(fleetSize - 1, world.aiShips.size, "the loss is made good the same moment")
            assertEquals(AiShipRole.PIRATE, world.newcomers.awaited.single().role)
            val mark = raid.marks.single()
            assertTrue(mark.wasPirate)
            assertTrue(mark.position.near(raid.centre))
            assertFalse(raid.holds(victim), "the raid still counts the wreck")
            assertNull(hunter.quarry, "still chasing a ship that has sunk")
            assertTrue(events.toasts.isEmpty(), "a sinking is logged, never announced")
        }
    }

    @Test
    fun `a ship sunk with no raid running leaves no mark and is still replaced`() {
        GameRandom.withSeed(SEED) {
            val victim = world.aiShips.first { it.role == AiShipRole.TRADE }
            val fleetSize = world.aiShips.size

            world.sinkShip(victim, "a test")

            assertNull(raids.active)
            assertFalse(world.aiShips.any { it === victim })
            assertEquals(fleetSize - 1, world.aiShips.size + world.merchantmen.inPort.size)
            val replacement = world.newcomers.awaited.single()
            assertEquals(AiShipRole.TRADE, replacement.role)
            assertEquals(victim.faction, replacement.faction)
        }
    }
}
