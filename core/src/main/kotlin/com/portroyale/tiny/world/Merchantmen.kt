package com.portroyale.tiny.world

import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.Market
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.factions.Faction
import kotlin.math.exp

/** How near a trader has to come to a port's approach to have made it. Wider than a turning circle,
 *  so that a hull that fetched up beside the mark does not go round again for the last few units. */
private const val HARBOUR_REACH = 60f
/** How many of the best ventures open to a trader it draws one from. Always the very best, and
 *  the whole fleet would fall on the same town at once and make its price jump. */
private const val VENTURES_WEIGHED = 4
/** How much longer than the straight line a passage usually is. */
private const val PASSAGE_DETOUR = 1.25f
/** A usual stay in port, for reckoning what a voyage takes. */
private const val USUAL_STAY_SECONDS = (PortStay.MIN_SECONDS + PortStay.MAX_SECONDS) / 2f
/** How long a ship waits for clear water off a busy harbour before it comes out regardless. */
private const val HARBOUR_MOUTH_PATIENCE = 10f
/** The wait before asking again for a course that was refused. */
private const val COURSE_RETRY_SECONDS = 0.5f
/** How many lost cargoes are remembered, for the taverns to talk about. */
private const val LOST_CARGOES_KEPT = 8
/** How long a bargain counts towards what a port has lately turned over: it fades over this. */
private const val TURNOVER_MEMORY_SECONDS = 30 * 60f
/** One merchant captain in ten does not turn back from a cordon, and tries to slip through it. */
private const val RUNS_THE_CORDON = 0.9f
/** The water the besiegers of a town keep to; the berth a trader gives it, a turning circle and a bit
 *  wider; and how far off it makes the besiegers out, with room to put about. */
private const val SIEGE_WATER = WorldScale.PORT_SAFE_RADIUS * 3f
private const val SIEGE_BERTH = SIEGE_WATER + 30f
private const val SIEGE_SIGHTED = SIEGE_WATER + 110f
/** How much better a venture wood is where a town is rebuilding. The cheapest good there is never
 *  pays like silver, and without this the traders would leave the town in ruins. */
private const val BUILDING_CALL = 3f

/** A ship lying in port, a merchantman or a warship, and how much longer. Below zero it is ready and waiting
 *  for clear water. */
class ShipInPort(val ship: AiShip, val port: ResolvedPort, var secondsLeft: Float)

/** A cargo that went down on its way to [port], by name. */
class LostCargo(val good: Good, val port: String, val atGameMinutes: Float)

/**
 * The trade of the world: every merchantman carries one good from a port where it is cheap to one
 * where it is dear, and both bargains move the prices there.
 *
 * There is one trader to a port, and that port is its home: it looks for business near it first.
 *
 * A trader that makes port goes *in*: it leaves the sea altogether, and comes out some seconds
 * later with something else aboard. A ship in port is on [inPort] and not among the ships at sea,
 * so nothing that looks over the sea - a pirate, a lookout, the crowding of hulls, the picture -
 * has to be told to leave it alone. A trader chased into any harbour goes in just the same, and
 * comes out with the cargo it had, still for the port it had it for.
 *
 * The harbours are for warships too. They come in at either end of their rounds, and like everybody else
 * stay until they have been put right.
 */
class Merchantmen(private val world: GameWorld, private val events: WorldEvents) {

    val inPort = mutableListOf<ShipInPort>()

    /** The latest cargoes to go down, oldest first. */
    val lostCargoes = mutableListOf<LostCargo>()

    /** What the merchantmen have landed and loaded at each port of late, in gold, by port. */
    val turnover = mutableMapOf<String, Float>()

    /** How much of the world's trade goes through [port] just now, 1 for an even share of it. It is
     *  what draws the pirates - see [Raids]. */
    fun bustle(port: ResolvedPort): Float {
        val all = turnover.values.sum()
        return if (all <= 0f) 1f else (turnover[port.port.name] ?: 0f) / all * world.ports.size
    }

    private fun count(port: ResolvedPort, good: Good) {
        turnover.merge(port.port.name, MarketState.lotSellPrice(port.port.name, good), Float::plus)
    }

    /** Traders that made port this tick. They go in once every ship has had its turn: taking one
     *  off the list of ships in the middle of walking it would skip the next. */
    private val arrivals = mutableListOf<Pair<AiShip, ResolvedPort>>()

    private class Venture(val to: ResolvedPort, val good: Good, val worth: Float)

    private fun portNamed(name: String): ResolvedPort? = world.ports.firstOrNull { it.port.name == name }

    /** A new trader for [home], lying off it. */
    fun fitOut(home: ResolvedPort): AiShip =
        world.commission(AiShipFactory.trade(home.port.faction, home.approachPoint.cpy())).also { it.anchor = home.approachPoint.cpy() }

    /** Whoever takes the place of a trader of [flag] fits out in the port that was home to the lost one,
     *  nearest to [home], and comes out of it like any other ship. */
    fun fitOutAgain(flag: Faction?, home: Vector2) {
        val homes = world.ports.filter { it.port.faction == flag }
        val port = homes.minByOrNull { it.approachPoint.dst(home) } ?: return
        inPort.add(ShipInPort(fitOut(port), port, PortStay.roll()))
    }

    /** A home port for every trader and a trader for every port: what a save from before that was
     *  so is short of is added, in port, to come out over the next while. */
    fun fillRoster() {
        val traders = world.aiShips.filter { it.role == AiShipRole.TRADE } + inPort.map { it.ship }
        val homes = traders.mapNotNull { ship -> world.ports.minByOrNull { it.approachPoint.dst(ship.anchor) } }
        for (port in world.ports) {
            if (homes.none { it === port }) inPort.add(ShipInPort(fitOut(port), port, PortStay.roll()))
        }
    }

    /** Remembers what a sunk trader had aboard. What the player sinks is no news to the player. */
    fun lost(ship: AiShip, victor: String) {
        val good = ship.hold ?: return
        if (victor == GameWorld.PLAYER_AS_VICTOR || ship.boundFor.isEmpty()) return
        lostCargoes.add(LostCargo(good, ship.boundFor, GameClock.totalGameMinutes))
        while (lostCargoes.size > LOST_CARGOES_KEPT) lostCargoes.removeAt(0)
    }

    /** A trader that has run out of course: it has made port, or needs a course to where it is
     *  bound, or - new to the sea, or out of a save that did not know - a voyage to begin with. */
    fun retarget(ship: AiShip) {
        val bound = portNamed(ship.boundFor)
        val made = harbourMade(ship, bound)
        when {
            made != null -> if (arrivals.none { it.first === ship }) arrivals.add(ship to made)
            bound != null -> layCourse(ship, bound)
            else -> {
                val near = world.ports.minByOrNull { it.approachPoint.dst(ship.position) } ?: return
                setOut(ship, near)
            }
        }
    }

    /** Whether [ship] has made [port], and if so takes her in, once every ship has had her turn. */
    fun putIn(ship: AiShip, port: ResolvedPort): Boolean {
        if (port.approachPoint.dst(ship.position) > HARBOUR_REACH) return false
        if (arrivals.none { it.first === ship }) arrivals.add(ship to port)
        return true
    }

    /** The port [ship] has fetched up in: the one it is bound for, or any it ran to from a pirate, or with a
     *  hole in her. */
    private fun harbourMade(ship: AiShip, bound: ResolvedPort?): ResolvedPort? {
        if (bound == null) return null
        if (bound.approachPoint.dst(ship.position) <= HARBOUR_REACH) return bound
        if (ship.fleeingFrom == null && ship.avoidedThreat == null && !ship.hasHadEnough) return null
        return world.ports.firstOrNull { it.approachPoint.dst(ship.position) <= AI_SHIP_ARRIVE_THRESHOLD * 2 }
    }

    /** Takes this tick's arrivals into port. */
    fun berthArrivals() {
        for ((ship, port) in arrivals) berth(ship, port)
        arrivals.clear()
    }

    private fun berth(ship: AiShip, port: ResolvedPort) {
        if (!world.aiShips.remove(ship)) return
        world.forget(ship, "has got into ${port.port.name} and is safe there")
        world.dropEverything(ship)
        ship.fleeingFrom = null
        ship.fleeCommitment = 0f
        ship.avoidedThreat = null
        ship.path = emptyList()
        ship.pathIndex = 0
        ship.destination = null
        events.shipEnteredPort(ship, port)
        if (ship.boundFor == port.port.name) {
            ship.hold?.let { good ->
                count(port, good)
                MarketState.onTraderLands(port.port.name, good)
                events.cargoLanded(port, good)
            }
            ship.hold = null
            ship.boundFor = ""
        }
        if (ship.role == AiShipRole.MILITARY) ship.boundFor = ""
        // However pressed for time, nobody puts to sea again with a hole in her.
        inPort.add(ShipInPort(ship, port, maxOf(PortStay.roll(), world.secondsToMend(ship))))
    }

    /** One tick for the ships in port: those that have done their business put to sea, one at a
     *  time through the harbour mouth. While pirates lie off a town, whoever is in it stays in it,
     *  whoever is bound for it stays where they are, and whoever is on the way there already turns
     *  back. */
    fun update(delta: Float) {
        world.raids.besieged?.let(::portNamed)?.let(::turnBackFrom)
        val fades = exp(-delta / TURNOVER_MEMORY_SECONDS)
        turnover.replaceAll { _, gold -> gold * fades }
        val each = inPort.iterator()
        while (each.hasNext()) {
            val berth = each.next()
            val ship = berth.ship
            berth.secondsLeft -= delta
            ship.position.set(berth.port.approachPoint)
            world.mend(ship, delta)
            if (berth.secondsLeft > 0f) continue
            if (world.raids.holdsUp(berth.port.port.name, ship.boundFor)) {
                berth.secondsLeft = 0f
                continue
            }
            val busy = world.aiShips.any { it.position.dst(ship.position) < WorldScale.HULL_CLEARANCE }
            if (busy && berth.secondsLeft > -HARBOUR_MOUTH_PATIENCE) continue
            if (ship.retargetCooldown > 0f) {
                ship.retargetCooldown -= delta
                continue
            }
            val underWay = if (ship.role == AiShipRole.MILITARY) goesOnPatrol(ship)
                else portNamed(ship.boundFor)?.let { layCourse(ship, it) } ?: setOut(ship, berth.port)
            if (!underWay) {
                // Refused on the merits, not for want of allowance: ask again, but not every tick.
                if (world.routeBudget > 0) ship.retargetCooldown = COURSE_RETRY_SECONDS
                continue
            }
            each.remove()
            ship.odometerMark.set(ship.position)
            ship.berthMark.set(ship.position)
            ship.berthedFor = 0f
            ship.retargetCooldown = 0f
            world.aiShips.add(ship)
            events.shipLeftPort(ship)
        }
    }

    /** A warship puts out: where a raid needs her, or on her rounds. */
    private fun goesOnPatrol(ship: AiShip): Boolean {
        world.retargetAiShip(ship)
        val ahead = ship.path.firstOrNull { it.dst(ship.position) > AI_SHIP_ARRIVE_THRESHOLD } ?: return false
        ship.headingDeg = MathUtils.atan2(ahead.y - ship.position.y, ahead.x - ship.position.x) * MathUtils.radDeg
        return true
    }

    /**
     * Those bound for [shut], which has pirates lying off it, take their cargo somewhere else: each
     * as it comes in sight of them, so that a ship is seen to sail up, think better of it and put
     * about. One that is in the harbour's own water by then goes in, and one that is running for its
     * life has other things on its mind and turns back once it is not.
     */
    private fun turnBackFrom(shut: ResolvedPort) {
        for (ship in world.aiShips) {
            if (ship.role != AiShipRole.TRADE || ship.boundFor != shut.port.name || ship.fleeingFrom != null) continue
            if (shut.approachPoint.dst(ship.position) > SIEGE_SIGHTED) continue
            if (shut.worldPos.dst(ship.position) < WorldScale.PORT_SAFE_RADIUS) continue
            if (world.temperOf(ship).boldness > RUNS_THE_CORDON) continue
            val elsewhere = otherOutlet(ship, shut) ?: continue
            if (!layCourse(ship, elsewhere, clearOf = shut)) continue
            ship.boundFor = elsewhere.port.name
            // Whatever it was steering round, it is on another course now, and looks about it again.
            ship.avoidedThreat = null
        }
    }

    /** Where else to go with what is aboard: one of the few ports that pay best for it, for the time
     *  it takes to get there from here. */
    private fun otherOutlet(ship: AiShip, shut: ResolvedPort): ResolvedPort? {
        val good = ship.hold ?: return world.weightedPort(ship)?.takeIf { it !== shut }
        fun worth(to: ResolvedPort): Float =
            MarketState.lotSellPrice(to.port.name, good) * Market.townSize(to.port.name).scale /
                (to.approachPoint.dst(ship.position) * PASSAGE_DETOUR / ship.speed + USUAL_STAY_SECONDS)
        val outlets = world.ports.filter { it.approachPoint.dst(shut.approachPoint) > SIEGE_BERTH }
            .sortedByDescending(::worth).take(VENTURES_WEIGHED)
        return if (outlets.isEmpty()) null else GameRandom.pickWeighted(outlets, ::worth)
    }

    /** Begins a new voyage from [from]: a venture chosen, its cargo bought, the course laid. The
     *  buying comes last, so that a course refused leaves nothing half done. */
    private fun setOut(ship: AiShip, from: ResolvedPort): Boolean {
        if (world.routeBudget <= 0) return false
        val venture = pickVenture(ship, from)
        val to = venture?.to ?: world.weightedPort(ship)?.takeIf { it.port.name != world.raids.besieged } ?: return false
        if (!layCourse(ship, to)) return false
        ship.boundFor = to.port.name
        ship.hold = venture?.good
        venture?.let {
            count(from, it.good)
            MarketState.onTraderLoads(from.port.name, it.good)
        }
        return true
    }

    /** [clearOf] is a town with pirates off it, to be given a wide berth. */
    private fun layCourse(ship: AiShip, to: ResolvedPort, clearOf: ResolvedPort? = null): Boolean {
        val route = if (clearOf == null) world.routeTo(ship.position, to.approachPoint)
            else world.routeAvoiding(ship.position, to.approachPoint, clearOf.approachPoint, SIEGE_BERTH)
        if (route.isNullOrEmpty()) return false
        ship.path = route
        ship.pathIndex = 0
        ship.destination = to.approachPoint.cpy()
        ship.routeRelays++
        // A ship comes out of port with her bow already the way she is going.
        val ahead = route.firstOrNull { it.dst(ship.position) > AI_SHIP_ARRIVE_THRESHOLD } ?: to.approachPoint
        if (inPort.any { it.ship === ship }) {
            ship.headingDeg = MathUtils.atan2(ahead.y - ship.position.y, ahead.x - ship.position.x) * MathUtils.radDeg
        }
        return true
    }

    /**
     * What to carry, and where: one of the few best ventures open to this ship, drawn by worth.
     *
     * Worth is the margin on a lot for the time the voyage takes, less for ports far from home and
     * more for a big town, which draws trade for its own sake. Mostly under the ship's own flag;
     * now and then anywhere at all, by the same chance that takes a warship into foreign waters.
     * Nobody sets out for a town with pirates lying off it, and one that is rebuilding calls for
     * wood louder than the price alone would.
     */
    private fun pickVenture(ship: AiShip, from: ResolvedPort): Venture? {
        val own = ship.faction?.takeIf { GameRandom.nextFloat() >= FOREIGN_PORT_CHANCE }
            ?.let { flag -> world.ports.filter { it.port.faction == flag } }
            ?.takeIf { it.size > 1 }
        val ventures = ArrayList<Venture>()
        for (to in own ?: world.ports) {
            if (to === from || to.port.name == world.raids.besieged) continue
            val passage = to.approachPoint.dst(from.approachPoint) * PASSAGE_DETOUR / ship.speed + USUAL_STAY_SECONDS
            val fromHome = 1f + to.approachPoint.dst(ship.anchor) / HOME_WATERS_SCALE
            val draw = Market.townSize(to.port.name).scale / (passage * fromHome * fromHome)
            val building = MarketState.woodWanted(to.port.name) > 0f
            for (good in Good.entries) {
                val margin = MarketState.lotSellPrice(to.port.name, good) - MarketState.lotBuyPrice(from.port.name, good)
                val call = if (building && good == Good.WOOD) BUILDING_CALL else 1f
                if (margin > 0f && MarketState.sells(from.port.name, good)) ventures.add(Venture(to, good, margin * draw * call))
            }
        }
        if (ventures.isEmpty()) return null
        return GameRandom.pickWeighted(ventures.sortedByDescending { it.worth }.take(VENTURES_WEIGHED)) { it.worth }
    }
}
