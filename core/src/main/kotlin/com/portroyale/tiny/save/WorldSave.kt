package com.portroyale.tiny.save

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.diagnostics.GameLog
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.world.AiShip
import com.portroyale.tiny.world.AiShipRole
import com.portroyale.tiny.world.Battery
import com.portroyale.tiny.world.CaptainFighter
import com.portroyale.tiny.world.Fighter
import com.portroyale.tiny.world.FleetPathEntry
import com.portroyale.tiny.world.Fort
import com.portroyale.tiny.world.GameWorld
import com.portroyale.tiny.world.LostCargo
import com.portroyale.tiny.world.NavMode
import com.portroyale.tiny.world.Newcomer
import com.portroyale.tiny.world.PirateRaid
import com.portroyale.tiny.world.PirateVoyage
import com.portroyale.tiny.world.RaidEnding
import com.portroyale.tiny.world.RaidKind
import com.portroyale.tiny.world.RaidOutcome
import com.portroyale.tiny.world.RaidPhase
import com.portroyale.tiny.world.ShipFighter
import com.portroyale.tiny.world.ShipInPort
import com.portroyale.tiny.world.SinkMark
import com.portroyale.tiny.world.Sinking
import com.portroyale.tiny.world.TavernTalk
import com.portroyale.tiny.world.Temper
import com.portroyale.tiny.world.Wreck

/*
 * The world in a save (Project design/decisions/full-save.md; REVIEW.md, finding 12 as revised by
 * the author): every AI ship with everything it was doing, the fights as they stood, the raid at its
 * stage and on its clock, what floated on the water, the player's course and hunt, the captains'
 * detours. A load puts the player back in the same sea, not a fresh one.
 *
 * Plain no-arg POJOs for libGDX's reflection-based Json, like the rest of the save. Points are
 * float arrays - [x, y], a path as x0, y0, x1, y1... - and an absent point is an empty array.
 * Ships refer to one another by id, captains by their place in the player's roster.
 *
 * A field nobody needs any more stays in its class, and is read and dropped: this Json throws on a
 * name it does not know, and with it goes the whole of an old save.
 */

/** Bumped when the shape below changes in a way older code cannot read; an unknown version
 *  loads as a fresh world rather than as a wrong one. */
const val WORLD_SAVE_VERSION = 1

class WorldSaveData {
    var version: Int = 0
    var nextShipId: Int = 1
    var ships: MutableList<AiShipSaveEntry> = mutableListOf()
    var hasRaid: Boolean = false
    var raid: RaidSaveEntry = RaidSaveEntry()
    var secondsUntilNextRaid: Float = 0f
    /** What the raid that is due is to be: 1 a town, 0 the ships at sea, -1 nothing is due. */
    var raidPlan: Int = -1
    var navalEscalation: MutableMap<String, Int> = mutableMapOf()
    /** What the pirates are in the mood for, and the towns with new walls. Absent from a save from
     *  before raids had causes, which goes on with pirates in ordinary spirits. */
    var pirateDaring: Float = 1f
    var walls: MutableMap<String, Float> = mutableMapOf()
    var rebuilding: Array<String> = emptyArray()
    /** How the latest raid came out; [RaidOutcomeSaveEntry.ending] is "" when there has been none. */
    var latestRaid: RaidOutcomeSaveEntry = RaidOutcomeSaveEntry()
    /** The random finds there were before M17c: read out of an old save, and dropped. */
    var seaEvents: MutableList<SeaEventSaveEntry> = mutableListOf()
    var fighters: MutableList<FighterSaveEntry> = mutableListOf()
    var wrecks: MutableList<WreckSaveEntry> = mutableListOf()
    var newcomers: MutableList<NewcomerSaveEntry> = mutableListOf()
    var sinkings: MutableList<SinkingSaveEntry> = mutableListOf()
    var huntedShipId: Int = -1
    var huntLostFor: Float = 0f
    var huntMark: Float = Float.MAX_VALUE
    var navMode: String = NavMode.MANUAL.name
    var path: FloatArray = FloatArray(0)
    var pathIndex: Int = 0
    var destinationPort: String = ""
    var shipHeadingDeg: Float = 0f
    var fleetScanOffset: Int = 0
    var fleetPaths: MutableList<FleetPathSaveEntry> = mutableListOf()
    /** False in a save from before traders carried cargo and went into port, whose traders are
     *  given what they lack on the way in - see WorldSave.restore. */
    var knowsTrade: Boolean = false
    var inPort: MutableList<ShipInPortSaveEntry> = mutableListOf()
    var lostCargoes: MutableList<LostCargoSaveEntry> = mutableListOf()
    var turnover: MutableMap<String, Float> = mutableMapOf()
    var tavernNews: MutableList<TavernNewsSaveEntry> = mutableListOf()
    /** When that news was heard, in game minutes; -1 before anyone asked. */
    var tavernToldAt: Float = -1f
    var lastCalls: MutableMap<String, Float> = mutableMapOf()
    var pendingEncounterId: Int = -1
}

/** A ship in a fight, or just clear of one: one of the world's by [shipId], or a captain's by [captain]; or
 *  the [battery] of the fort that is being stormed.
 *  [foe] is the place of her enemy in the same list. */
class FighterSaveEntry {
    var shipId: Int = -1
    var captain: Int = -1
    var battery: Int = -1
    var foe: Int = -1
    var reload: Float = 0f
    var side: Int = 1
    var leavingFor: Float = 0f
}

class WreckSaveEntry {
    var point: FloatArray = FloatArray(0)
    var of: String = ""
    var good: String = ""
    var units: Int = 0
    var sailorFor: String = ""
    var sunkBy: Int = 0
    var secondsLeft: Float = 0f
    var refused: Boolean = false
}

class NewcomerSaveEntry {
    var role: String = ""
    var faction: String = ""
    var home: FloatArray = FloatArray(0)
    var secondsLeft: Float = 0f
}

class SinkingSaveEntry {
    var victor: String = ""
    var victorKind: String = ""
    var victim: String = ""
    var victimKind: String = ""
    var near: String = ""
    var atGameMinutes: Float = 0f
}

/** A ship in port - not among [WorldSaveData.ships], as it is not at sea. */
class ShipInPortSaveEntry {
    var ship: AiShipSaveEntry = AiShipSaveEntry()
    var port: String = ""
    var secondsLeft: Float = 0f
}

class LostCargoSaveEntry {
    var good: String = ""
    var port: String = ""
    var atGameMinutes: Float = 0f
}

class TavernNewsSaveEntry {
    var kind: String = ""
    var port: String = ""
    var good: String = ""
    var utmost: Boolean = false
    var lasting: Boolean = false
}

class RaidOutcomeSaveEntry {
    var kind: String = ""
    var portA: String = ""
    var portB: String = ""
    var ending: String = ""
    var atGameMinutes: Float = 0f
}

class AiShipSaveEntry {
    var id: Int = 0
    var role: String = AiShipRole.TRADE.name
    var faction: String = ""
    var spritePath: String = ""
    var tint: Int = -1
    var speed: Float = 0f
    var maxHull: Int = 0
    var minDamage: Int = 0
    var maxDamage: Int = 0
    var goldReward: Int = 0
    var tier: Int = 1
    var maneuverability: Int = 50
    var position: FloatArray = FloatArray(0)
    var headingDeg: Float = 0f
    var path: FloatArray = FloatArray(0)
    var pathIndex: Int = 0
    var trackedWaypoint: FloatArray = FloatArray(0)
    var closestApproach: Float = Float.MAX_VALUE
    var stalledFor: Float = 0f
    var currentHull: Int = 0
    var repairProgress: Float = 0f
    var quarryId: Int = -1
    var chaseSeconds: Float = 0f
    var chaseBestRange: Float = Float.MAX_VALUE
    var chaseStalledFor: Float = 0f
    var repathCooldown: Float = 0f
    var retargetCooldown: Float = 0f
    var fleeingFromId: Int = -1
    var fleeCommitment: Float = 0f
    var voyage: String = PirateVoyage.TRANSIT.name
    var cruisingGround: FloatArray = FloatArray(0)
    var cruiseSecondsLeft: Float = 0f
    var huntCheckCooldown: Float = 0f
    var wake: FloatArray = FloatArray(0)
    var groundCovered: Float = 0f
    var odometerMark: FloatArray = FloatArray(0)
    var destination: FloatArray = FloatArray(0)
    var routeRelays: Int = 0
    var anchor: FloatArray = FloatArray(0)
    var outbound: Boolean = true
    var attackCooldown: Float = 0f
    var lyingFor: Float = 0f
    var avoidedThreatId: Int = -1
    var threatCheckCooldown: Float = 0f
    var giveUpCooldown: Float = 0f
    var isPursuing: Boolean = false
    var pursuingCaptain: Int = -1
    var pursuitSeconds: Float = 0f
    /** Counted before a pursuer could go round the land: read and dropped. */
    var pursuitBlockedFor: Float = 0f
    /** "" and below zero in a save from before ships had names and tempers: she is given both. */
    var name: String = ""
    var boldness: Float = -1f
    var persistence: Float = -1f
    var sunk: Int = 0
    /** What a trader has aboard and the port it is for; "" for neither. */
    var hold: String = ""
    var boundFor: String = ""
    var laden: Boolean = false
    var berthMark: FloatArray = FloatArray(0)
    var berthedFor: Float = 0f
    var flightBearing: Int = 0
}

class RaidSaveEntry {
    /** Every raid was one on a lane before towns were besieged. */
    var kind: String = RaidKind.LANE.name
    var prizes: Int = 0
    var told: Boolean = false
    var portA: String = ""
    var portB: String = ""
    var centre: FloatArray = FloatArray(0)
    var radius: Float = 0f
    var secondsRemaining: Float = 0f
    var responseDelay: Float = 0f
    var rallyPoint: FloatArray = FloatArray(0)
    var phase: String = RaidPhase.GATHERING.name
    var announced: Boolean = false
    var responseSent: Boolean = false
    var gatherSecondsLeft: Float = 0f
    var band: IntArray = IntArray(0)
    var displacedIds: IntArray = IntArray(0)
    var displacedAnchors: FloatArray = FloatArray(0)
    var marks: FloatArray = FloatArray(0)
    var markWasPirate: BooleanArray = BooleanArray(0)
    var squadrons: MutableList<SquadronSaveEntry> = mutableListOf()
    /** A siege since M17d: the besiegers' posts by ship, the squadron's gathering place, and the walls of the
     *  town while they are being stormed (0 when they are not). */
    var postIds: IntArray = IntArray(0)
    var posts: FloatArray = FloatArray(0)
    var lookCooldown: Float = 0f
    var muster: FloatArray = FloatArray(0)
    var musterPatience: Float = 0f
    var reliefUnderWay: Boolean = false
    var fortWalls: Int = 0
    var fortGuns: Int = 0
    var fortLeft: Int = 0
    var relieved: Boolean = false
}

class SquadronSaveEntry {
    var faction: String = ""
    var ships: IntArray = IntArray(0)
}

class SeaEventSaveEntry {
    var point: FloatArray = FloatArray(0)
    var type: String = ""
    var respawnTimer: Float = 0f
}

class FleetPathSaveEntry {
    var captain: Int = -1
    var origin: String = ""
    var dest: String = ""
    var path: FloatArray = FloatArray(0)
    var avoidedThreatId: Int = -1
}

object WorldSave {

    fun capture(world: GameWorld, player: Player): WorldSaveData {
        val data = WorldSaveData()
        data.version = WORLD_SAVE_VERSION
        data.nextShipId = AiShip.nextId
        data.ships = world.aiShips.map { capture(it, player) }.toMutableList()
        val raids = world.raids
        raids.active?.let { raid ->
            data.hasRaid = true
            data.raid = capture(raid)
        }
        data.secondsUntilNextRaid = raids.quietLeft
        data.raidPlan = raids.plan?.let { if (it) 1 else 0 } ?: -1
        data.navalEscalation = raids.navalEscalation.entries.associate { it.key.name to it.value }.toMutableMap()
        data.pirateDaring = raids.daring
        data.walls = raids.walls.toMutableMap()
        data.rebuilding = raids.rebuilding.toTypedArray()
        raids.latest?.let { past ->
            data.latestRaid = RaidOutcomeSaveEntry().apply {
                kind = past.kind.name
                portA = past.portA
                portB = past.portB
                ending = past.ending.name
                atGameMinutes = past.atGameMinutes
            }
        }
        captureFights(world, player, data)
        data.wrecks = world.wreckage.afloat.map { wreck ->
            WreckSaveEntry().apply {
                point = point(wreck.position)
                of = wreck.of
                good = wreck.good?.name ?: ""
                units = wreck.units
                sailorFor = wreck.sailorFor
                sunkBy = wreck.sunkBy
                secondsLeft = wreck.secondsLeft
                refused = wreck.refused
            }
        }.toMutableList()
        data.newcomers = world.newcomers.awaited.map { newcomer ->
            NewcomerSaveEntry().apply {
                role = newcomer.role.name
                faction = newcomer.faction?.name ?: ""
                home = point(newcomer.home)
                secondsLeft = newcomer.secondsLeft
            }
        }.toMutableList()
        data.sinkings = world.tavernTalk.sinkings.entries.map { sinking ->
            SinkingSaveEntry().apply {
                victor = sinking.victor
                victorKind = sinking.victorKind
                victim = sinking.victim
                victimKind = sinking.victimKind
                near = sinking.near
                atGameMinutes = sinking.atGameMinutes
            }
        }.toMutableList()
        data.huntedShipId = world.huntedShip?.id ?: -1
        data.huntLostFor = world.huntLostFor
        data.huntMark = world.huntMark
        data.navMode = world.navMode.name
        data.path = path(world.path)
        data.pathIndex = world.pathIndex
        data.destinationPort = world.destinationPort?.port?.name ?: ""
        data.shipHeadingDeg = world.shipHeadingDeg
        data.fleetScanOffset = world.fleetScanOffset
        data.fleetPaths = world.fleetPaths.mapNotNull { (captain, entry) ->
            val index = player.captains.indexOf(captain)
            if (index < 0) return@mapNotNull null
            FleetPathSaveEntry().apply {
                this.captain = index
                origin = entry.origin
                dest = entry.dest
                path = path(entry.path)
                avoidedThreatId = entry.avoidedThreat?.id ?: -1
            }
        }.toMutableList()
        captureTrade(world, player, data)
        data.pendingEncounterId = world.pendingEncounter?.id ?: -1
        return data
    }

    /**
     * Puts the saved sea into [world], replacing whatever it held; [player] must already hold the
     * saved roster, since captains are found by their place in it. False - and [world] untouched -
     * for a version this code does not know, so the caller can build a fresh world instead.
     * A reference to a ship, captain or port that is no longer there comes back empty.
     */
    fun restore(data: WorldSaveData, world: GameWorld, player: Player): Boolean {
        if (data.version != WORLD_SAVE_VERSION) return false

        val ships = data.ships.mapNotNull(::restoreShip)
        val byId = ships.associateBy { it.id }
        for ((ship, entry) in ships.zip(data.ships.filter { e -> ships.any { it.id == e.id } })) {
            ship.quarry = byId[entry.quarryId]
            ship.fleeingFrom = byId[entry.fleeingFromId]
            ship.avoidedThreat = byId[entry.avoidedThreatId]
            ship.pursuingCaptain = player.captains.getOrNull(entry.pursuingCaptain)
            // A pursuit of a captain who is not in the roster is no pursuit at all.
            if (ship.isPursuing && entry.pursuingCaptain >= 0 && ship.pursuingCaptain == null) ship.isPursuing = false
        }
        world.aiShips.clear()
        world.aiShips.addAll(ships)
        AiShip.nextId = maxOf(data.nextShipId, (ships.maxOfOrNull { it.id } ?: 0) + 1)
        restoreTrade(data, world)
        world.pendingEncounter = byId[data.pendingEncounterId]

        // A warship of a squadron may be lying in port, called out and not yet under way.
        restoreRaids(data, world, byId + world.merchantmen.inPort.associate { it.ship.id to it.ship })
        restoreWhatIsLeft(data, world)
        // Names last, when all that are taken are known.
        for (ship in world.aiShips + world.merchantmen.inPort.map { it.ship }) if (ship.name.isEmpty()) world.commission(ship)

        world.huntedShip = byId[data.huntedShipId]
        world.huntLostFor = data.huntLostFor
        world.huntMark = data.huntMark
        world.navMode = NavMode.entries.firstOrNull { it.name == data.navMode } ?: NavMode.MANUAL
        world.path = pathOf(data.path)
        world.pathIndex = data.pathIndex.coerceIn(0, maxOf(0, world.path.size))
        world.destinationPort = world.ports.firstOrNull { it.port.name == data.destinationPort }
        // A course that has lost its way (a path gone empty) is no course.
        if (world.navMode == NavMode.AUTOPILOT && world.pathIndex >= world.path.size) {
            world.navMode = NavMode.MANUAL
            world.path = emptyList()
            world.destinationPort = null
        }
        world.mendCourse()
        world.shipHeadingDeg = data.shipHeadingDeg
        world.fleetScanOffset = data.fleetScanOffset

        world.fleetPaths.clear()
        for (entry in data.fleetPaths) {
            val captain = player.captains.getOrNull(entry.captain) ?: continue
            val course = world.mendedFleetPath(captain, pathOf(entry.path), entry.dest)
            world.fleetPaths[captain] = FleetPathEntry(entry.origin, entry.dest, course, byId[entry.avoidedThreatId])
        }
        // After the captains' courses: it is by them that a captain in a fight is found.
        restoreFights(data, world, player, byId)
        return true
    }

    // --- fights, and what is left of them -------------------------------------------------------

    private fun captureFights(world: GameWorld, player: Player, data: WorldSaveData) {
        val engaged = world.fights.engaged
        data.fighters = engaged.map { fighter ->
            FighterSaveEntry().apply {
                when (fighter) {
                    is ShipFighter -> shipId = fighter.ship.id
                    is CaptainFighter -> captain = player.captains.indexOf(fighter.captain)
                    is Battery -> battery = fighter.fort.batteries.indexOf(fighter)
                }
                foe = engaged.indexOf(fighter.foe)
                reload = fighter.reload
                side = fighter.side
                leavingFor = fighter.leavingFor
            }
        }.toMutableList()
    }

    /** The fights back as they stood. One whose ship or captain is gone is left out, and whoever was
     *  fighting her looks about for another enemy, as at any other time. */
    private fun restoreFights(data: WorldSaveData, world: GameWorld, player: Player, byId: Map<Int, AiShip>) {
        val fighters: List<Fighter?> = data.fighters.map { entry ->
            val captain = player.captains.getOrNull(entry.captain)
            val vessel = captain?.let { player.ownedShips.find { ship -> ship.id == it.shipId } }
            when {
                entry.battery >= 0 -> world.raids.active?.fort?.batteries?.getOrNull(entry.battery)
                captain != null && vessel != null -> CaptainFighter(captain, vessel, world)
                else -> byId[entry.shipId]?.let { ShipFighter(it, world) }
            }
        }
        world.fights.engaged.clear()
        fighters.zip(data.fighters).forEach { (fighter, entry) ->
            if (fighter == null) return@forEach
            fighter.foe = fighters.getOrNull(entry.foe)
            fighter.reload = entry.reload
            fighter.side = if (entry.side < 0) -1 else 1
            fighter.leavingFor = entry.leavingFor
            world.fights.engaged += fighter
        }
    }

    private fun restoreWhatIsLeft(data: WorldSaveData, world: GameWorld) {
        world.wreckage.afloat.clear()
        for (entry in data.wrecks) {
            world.wreckage.afloat += Wreck(
                pointOf(entry.point) ?: continue, entry.of, goodNamed(entry.good), entry.units, entry.sailorFor,
                entry.sunkBy, entry.secondsLeft, entry.refused
            )
        }
        world.newcomers.awaited.clear()
        for (entry in data.newcomers) {
            val role = AiShipRole.entries.firstOrNull { it.name == entry.role } ?: continue
            world.newcomers.awaited += Newcomer(role, factionNamed(entry.faction), pointOf(entry.home) ?: continue, entry.secondsLeft)
        }
        world.tavernTalk.sinkings.entries.clear()
        for (entry in data.sinkings) {
            world.tavernTalk.sinkings.entries +=
                Sinking(entry.victor, entry.victorKind, entry.victim, entry.victimKind, entry.near, entry.atGameMinutes)
        }
    }

    private fun factionNamed(name: String): Faction? = Faction.entries.firstOrNull { it.name == name }

    // --- the world's trade --------------------------------------------------------------------

    private fun captureTrade(world: GameWorld, player: Player, data: WorldSaveData) {
        data.knowsTrade = true
        data.inPort = world.merchantmen.inPort.map { berth ->
            ShipInPortSaveEntry().apply {
                ship = capture(berth.ship, player)
                port = berth.port.port.name
                secondsLeft = berth.secondsLeft
            }
        }.toMutableList()
        data.lostCargoes = world.merchantmen.lostCargoes.map { lost ->
            LostCargoSaveEntry().apply {
                good = lost.good.name
                port = lost.port
                atGameMinutes = lost.atGameMinutes
            }
        }.toMutableList()
        data.turnover = world.merchantmen.turnover.toMutableMap()
        data.tavernNews = world.tavernTalk.told.map { news ->
            TavernNewsSaveEntry().apply {
                kind = news.kind.name
                port = news.port
                good = news.good.name
                utmost = news.utmost
                lasting = news.lasting
            }
        }.toMutableList()
        data.tavernToldAt = world.tavernTalk.toldAt ?: -1f
        data.lastCalls = world.tavernTalk.lastCalls.toMutableMap()
    }

    private fun restoreTrade(data: WorldSaveData, world: GameWorld) {
        val trade = world.merchantmen
        trade.inPort.clear()
        trade.lostCargoes.clear()
        trade.turnover.clear()
        trade.turnover.putAll(data.turnover)
        for (entry in data.inPort) {
            val ship = restoreShip(entry.ship) ?: continue
            val port = world.ports.firstOrNull { it.port.name == entry.port } ?: continue
            trade.inPort += ShipInPort(ship, port, entry.secondsLeft)
            AiShip.nextId = maxOf(AiShip.nextId, ship.id + 1)
        }
        for (entry in data.lostCargoes) {
            goodNamed(entry.good)?.let { trade.lostCargoes += LostCargo(it, entry.port, entry.atGameMinutes) }
        }
        world.tavernTalk.told = data.tavernNews.mapNotNull { entry ->
            val kind = TavernTalk.Kind.entries.firstOrNull { it.name == entry.kind } ?: return@mapNotNull null
            goodNamed(entry.good)?.let { TavernTalk.News(kind, entry.port, it, entry.utmost, entry.lasting) }
        }
        world.tavernTalk.toldAt = data.tavernToldAt.takeIf { it >= 0f }
        world.tavernTalk.lastCalls.clear()
        world.tavernTalk.lastCalls.putAll(data.lastCalls)
        if (data.knowsTrade) return
        // From before traders carried cargo. The port each was making for is now the port it is
        // bound for, with an empty hold this once; and every port without a trader of its own gets
        // one, which comes out over the next while.
        for (ship in world.aiShips) {
            val to = ship.destination ?: continue
            if (ship.role != AiShipRole.TRADE) continue
            world.ports.firstOrNull { it.approachPoint.epsilonEquals(to, 1f) }?.let { ship.boundFor = it.port.name }
        }
        trade.fillRoster()
    }

    private fun goodNamed(name: String): Good? = Good.entries.firstOrNull { it.name == name }

    // --- one ship -----------------------------------------------------------------------------

    private fun capture(ship: AiShip, player: Player) = AiShipSaveEntry().apply {
        id = ship.id
        role = ship.role.name
        faction = ship.faction?.name ?: ""
        spritePath = ship.spritePath
        tint = Color.rgba8888(ship.tint)
        speed = ship.speed
        maxHull = ship.maxHull
        minDamage = ship.minDamage
        maxDamage = ship.maxDamage
        goldReward = ship.worth
        laden = ship.laden
        berthMark = point(ship.berthMark)
        berthedFor = ship.berthedFor
        flightBearing = ship.flightBearing
        tier = ship.tier
        maneuverability = ship.maneuverability
        position = point(ship.position)
        headingDeg = ship.headingDeg
        path = path(ship.path)
        pathIndex = ship.pathIndex
        trackedWaypoint = point(ship.trackedWaypoint)
        closestApproach = ship.closestApproach
        stalledFor = ship.stalledFor
        currentHull = ship.currentHull
        repairProgress = ship.repairProgress
        quarryId = ship.quarry?.id ?: -1
        chaseSeconds = ship.chaseSeconds
        chaseBestRange = ship.chaseBestRange
        chaseStalledFor = ship.chaseStalledFor
        repathCooldown = ship.repathCooldown
        retargetCooldown = ship.retargetCooldown
        fleeingFromId = ship.fleeingFrom?.id ?: -1
        fleeCommitment = ship.fleeCommitment
        voyage = ship.voyage.name
        cruisingGround = point(ship.cruisingGround)
        cruiseSecondsLeft = ship.cruiseSecondsLeft
        huntCheckCooldown = ship.huntCheckCooldown
        wake = path(ship.wake)
        groundCovered = ship.groundCovered
        odometerMark = point(ship.odometerMark)
        destination = point(ship.destination)
        routeRelays = ship.routeRelays
        anchor = point(ship.anchor)
        outbound = ship.outbound
        attackCooldown = ship.attackCooldown
        lyingFor = ship.lyingFor
        avoidedThreatId = ship.avoidedThreat?.id ?: -1
        threatCheckCooldown = ship.threatCheckCooldown
        giveUpCooldown = ship.giveUpCooldown
        isPursuing = ship.isPursuing
        pursuingCaptain = ship.pursuingCaptain?.let { player.captains.indexOf(it) } ?: -1
        pursuitSeconds = ship.pursuitSeconds
        name = ship.name
        boldness = ship.temper.boldness
        persistence = ship.temper.persistence
        sunk = ship.sunk
        hold = ship.hold?.name ?: ""
        boundFor = ship.boundFor
    }

    /** One ship back, references left for [restore] to wire up; null for a ship whose role or
     *  position cannot be read, which is dropped rather than guessed at. */
    private fun restoreShip(entry: AiShipSaveEntry): AiShip? {
        val role = AiShipRole.entries.firstOrNull { it.name == entry.role } ?: return dropped(entry, "role ${entry.role}")
        val at = pointOf(entry.position) ?: return dropped(entry, "no position")
        val ship = AiShip(
            role = role,
            faction = factionNamed(entry.faction),
            spritePath = entry.spritePath,
            tint = Color(entry.tint),
            speed = entry.speed,
            maxHull = entry.maxHull,
            minDamage = entry.minDamage,
            maxDamage = entry.maxDamage,
            goldReward = entry.goldReward,
            tier = entry.tier,
            position = at,
            maneuverability = entry.maneuverability,
            id = entry.id
        )
        ship.headingDeg = entry.headingDeg
        ship.path = pathOf(entry.path)
        ship.pathIndex = entry.pathIndex.coerceIn(0, ship.path.size)
        // Pilot knows the waypoint it is watching by identity, not by value (Pilot.follow), so the
        // watch is pointed at the very object in the restored path - a fresh copy would make every
        // load restart each ship's stall clock.
        val tracked = pointOf(entry.trackedWaypoint)
        ship.trackedWaypoint = tracked?.let { t ->
            ship.path.getOrNull(ship.pathIndex)?.takeIf { it == t } ?: ship.path.firstOrNull { it == t } ?: t
        }
        ship.closestApproach = entry.closestApproach
        ship.stalledFor = entry.stalledFor
        ship.currentHull = entry.currentHull.coerceIn(1, maxOf(1, entry.maxHull))
        ship.repairProgress = entry.repairProgress
        ship.chaseSeconds = entry.chaseSeconds
        ship.chaseBestRange = entry.chaseBestRange
        ship.chaseStalledFor = entry.chaseStalledFor
        ship.repathCooldown = entry.repathCooldown
        ship.retargetCooldown = entry.retargetCooldown
        ship.fleeCommitment = entry.fleeCommitment
        ship.voyage = PirateVoyage.entries.firstOrNull { it.name == entry.voyage } ?: PirateVoyage.TRANSIT
        ship.cruisingGround = pointOf(entry.cruisingGround)
        ship.cruiseSecondsLeft = entry.cruiseSecondsLeft
        ship.huntCheckCooldown = entry.huntCheckCooldown
        ship.wake.clear()
        ship.wake.addAll(pathOf(entry.wake))
        ship.groundCovered = entry.groundCovered
        pointOf(entry.odometerMark)?.let { ship.odometerMark.set(it) }
        ship.destination = pointOf(entry.destination)
        ship.routeRelays = entry.routeRelays
        ship.anchor = pointOf(entry.anchor) ?: at.cpy()
        ship.outbound = entry.outbound
        ship.attackCooldown = entry.attackCooldown
        ship.lyingFor = entry.lyingFor
        ship.threatCheckCooldown = entry.threatCheckCooldown
        ship.giveUpCooldown = entry.giveUpCooldown
        ship.isPursuing = entry.isPursuing
        ship.pursuitSeconds = entry.pursuitSeconds
        ship.name = entry.name
        if (entry.boldness >= 0f && entry.persistence >= 0f) ship.temper = Temper(entry.boldness, entry.persistence)
        ship.sunk = entry.sunk
        ship.hold = goodNamed(entry.hold)
        ship.boundFor = entry.boundFor
        ship.laden = entry.laden
        pointOf(entry.berthMark)?.let { ship.berthMark.set(it) }
        ship.berthedFor = entry.berthedFor
        ship.flightBearing = entry.flightBearing
        return ship
    }

    private fun dropped(entry: AiShipSaveEntry, why: String): AiShip? {
        GameLog.log(GameLog.Category.SAVE, "saved ship #${entry.id} dropped on load: $why")
        return null
    }

    // --- the raids ----------------------------------------------------------------------------

    private fun restoreRaids(data: WorldSaveData, world: GameWorld, byId: Map<Int, AiShip>) {
        val raids = world.raids
        raids.active = if (data.hasRaid) restoreRaid(data.raid, world, byId) else null
        raids.quietLeft = data.secondsUntilNextRaid
        raids.plan = data.raidPlan.takeIf { it >= 0 }?.let { it == 1 }
        raids.daring = data.pirateDaring
        raids.navalEscalation.clear()
        for ((name, level) in data.navalEscalation) {
            Faction.entries.firstOrNull { it.name == name }?.let { raids.navalEscalation[it] = level }
        }
        raids.walls.clear()
        raids.walls.putAll(data.walls)
        raids.rebuilding.clear()
        raids.rebuilding.addAll(data.rebuilding)
        val past = data.latestRaid
        val ending = RaidEnding.entries.firstOrNull { it.name == past.ending }
        val kind = RaidKind.entries.firstOrNull { it.name == past.kind }
        raids.latest = if (ending == null || kind == null) null
        else RaidOutcome(kind, past.portA, past.portB, ending, past.atGameMinutes)
    }

    private fun capture(raid: PirateRaid) = RaidSaveEntry().apply {
        kind = raid.kind.name
        prizes = raid.prizes
        told = raid.told
        portA = raid.portA
        portB = raid.portB
        centre = point(raid.centre)
        radius = raid.radius
        secondsRemaining = raid.secondsRemaining
        responseDelay = raid.responseDelay
        rallyPoint = point(raid.rallyPoint)
        phase = raid.phase.name
        announced = raid.announced
        responseSent = raid.responseSent
        gatherSecondsLeft = raid.gatherSecondsLeft
        band = raid.band.map { it.id }.toIntArray()
        displacedIds = raid.displacedAnchors.keys.map { it.id }.toIntArray()
        displacedAnchors = path(raid.displacedAnchors.values.toList())
        marks = path(raid.marks.map { it.position })
        markWasPirate = raid.marks.map { it.wasPirate }.toBooleanArray()
        squadrons = raid.squadrons.map { (faction, ships) ->
            SquadronSaveEntry().apply {
                this.faction = faction.name
                this.ships = ships.map { it.id }.toIntArray()
            }
        }.toMutableList()
        postIds = raid.posts.keys.map { it.id }.toIntArray()
        posts = path(raid.posts.values.toList())
        lookCooldown = raid.lookCooldown
        muster = point(raid.muster)
        musterPatience = raid.musterPatience
        reliefUnderWay = raid.reliefUnderWay
        relieved = raid.relieved
        raid.fort?.let { fort ->
            fortWalls = fort.walls
            fortGuns = fort.guns
            fortLeft = fort.left
        }
    }

    /** The raid back with the ships it holds; members that did not come back are simply not in
     *  it - a raid left with no pirates ends by its own rules on the next tick. */
    private fun restoreRaid(entry: RaidSaveEntry, world: GameWorld, byId: Map<Int, AiShip>): PirateRaid? {
        val saved = pointOf(entry.centre) ?: return null
        val rally = pointOf(entry.rallyPoint) ?: return null
        // Where the harbour is on today's chart, which may be newer than the save: pirates sent to
        // storm a point on dry land would never get there.
        val centre = saved.takeIf { world.worldMap.isWater(it.x, it.y) }
            ?: world.ports.firstOrNull { it.port.name == entry.portA && entry.portB.isEmpty() }?.approachPoint?.cpy()
            ?: world.worldMap.findNearestWater(saved.x, saved.y)
            ?: saved
        val raid = PirateRaid(
            portA = entry.portA,
            portB = entry.portB,
            centre = centre,
            radius = entry.radius,
            secondsRemaining = entry.secondsRemaining,
            responseDelay = entry.responseDelay,
            rallyPoint = rally,
            kind = RaidKind.entries.firstOrNull { it.name == entry.kind } ?: RaidKind.LANE
        )
        raid.prizes = entry.prizes
        raid.told = entry.told
        raid.phase = RaidPhase.entries.firstOrNull { it.name == entry.phase } ?: RaidPhase.GATHERING
        if (entry.announced) raid.markAnnounced()
        if (entry.responseSent) raid.markResponseSent()
        raid.gatherSecondsLeft = entry.gatherSecondsLeft
        entry.band.asList().mapNotNullTo(raid.band) { byId[it] }
        val anchors = pathOf(entry.displacedAnchors)
        entry.displacedIds.forEachIndexed { index, shipId ->
            val ship = byId[shipId] ?: return@forEachIndexed
            val anchor = anchors.getOrNull(index) ?: return@forEachIndexed
            raid.displacedAnchors[ship] = anchor
        }
        pathOf(entry.marks).forEachIndexed { index, at ->
            raid.marks += SinkMark(at, entry.markWasPirate.getOrElse(index) { true })
        }
        for (squadron in entry.squadrons) {
            val faction = Faction.entries.firstOrNull { it.name == squadron.faction } ?: continue
            raid.squadrons[faction] = squadron.ships.asList().mapNotNull { byId[it] }.toMutableList()
        }
        val posts = pathOf(entry.posts)
        entry.postIds.forEachIndexed { index, shipId -> byId[shipId]?.let { raid.posts[it] = posts.getOrNull(index) ?: return@let } }
        raid.lookCooldown = entry.lookCooldown
        raid.muster = pointOf(entry.muster)
        raid.musterPatience = entry.musterPatience
        raid.reliefUnderWay = entry.reliefUnderWay
        raid.relieved = entry.relieved
        if (raid.kind == RaidKind.SIEGE && raid.responseSent && raid.muster == null && raid.squadrons.values.any { it.isNotEmpty() }) {
            // Called out by a build that had no gathering place for them: they are on their way in.
            raid.muster = raid.centre.cpy()
            raid.reliefUnderWay = true
        }
        val town = world.ports.firstOrNull { it.port.name == entry.portA }
        if (entry.fortWalls > 0 && town != null) raid.fort = Fort(town, entry.fortWalls, entry.fortGuns, entry.fortLeft)
        if (raid.phase == RaidPhase.STORMING && raid.fort == null) {
            // Saved in the middle of a storm as they were before M17d. They draw up for it anew.
            raid.phase = RaidPhase.RAIDING
            raid.secondsRemaining = 0f
        }
        return raid
    }

    // --- points -------------------------------------------------------------------------------

    private fun point(v: Vector2?): FloatArray = if (v == null) FloatArray(0) else floatArrayOf(v.x, v.y)

    private fun pointOf(a: FloatArray): Vector2? = if (a.size >= 2) Vector2(a[0], a[1]) else null

    private fun path(points: List<Vector2>): FloatArray {
        val out = FloatArray(points.size * 2)
        points.forEachIndexed { i, p ->
            out[i * 2] = p.x
            out[i * 2 + 1] = p.y
        }
        return out
    }

    private fun pathOf(a: FloatArray): List<Vector2> = (0 until a.size / 2).map { Vector2(a[it * 2], a[it * 2 + 1]) }
}
