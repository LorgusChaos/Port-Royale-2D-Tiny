package com.portroyale.tiny.world

import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.diagnostics.GameLog
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.factions.Faction
import kotlin.math.exp
import kotlin.math.ln

/** How many pirates a raid on a lane pulls in. Enough to make a stretch of water genuinely risky,
 *  few enough that it stays passable - ten would simply close the route. */
private const val LANE_BAND = 3
/** A town takes two more: more than half of all the pirates there are. With fewer than [SIEGE_NEEDS] left
 *  they give it up. */
private const val SIEGE_BAND = 5

/** The first raid of a session comes early on purpose. A new game otherwise spends its opening
 *  minutes with the world doing nothing at all, which reads as nothing happening rather than as a
 *  lull - and makes the feature almost impossible to check. */
private const val FIRST_RAID_DELAY_SECONDS = 60f
/** The quiet between one raid and the next: this long on average with the pirates in ordinary
 *  spirits, and drawn so that it may as well be one minute as forty. */
private const val MEAN_QUIET_SECONDS = 5 * 60f
private const val LEAST_QUIET_SECONDS = 30f
private const val MOST_QUIET_SECONDS = 50 * 60f
/** How long those who are up for a town wait until there are five of them, and until there are four. */
private const val WAITS_FOR_FIVE = 180f
private const val WAITS_FOR_FOUR = 420f

/** The pirates' spirits: 1 is ordinary, and they come back to it by themselves, two thirds of the
 *  way in three quarters of an hour. */
private const val DARING_MEMORY_SECONDS = 45 * 60f
private const val DARING_LEAST = 0.3f
private const val DARING_MOST = 2.5f
/** How often a band in ordinary spirits goes for a town rather than for the ships at sea. */
private const val SIEGE_CHANCE = 0.7f
private const val SIEGE_CHANCE_LEAST = 0.2f
private const val SIEGE_CHANCE_MOST = 0.85f

/** What a port the world's trade passes by weighs against one that has all of it, when the pirates
 *  choose where to go: not nothing, or a quiet port would never see them at all. */
private const val QUIET_PORT_WEIGHT = 0.25f
/** A town with new walls is a worse prospect. */
private const val WALLED_PORT_WEIGHT = 0.5f

/** How far off a besieged town the band lies: outside the harbour's safe water, near enough to see
 *  whatever tries to come in. */
private const val SIEGE_RADIUS = WorldScale.PORT_SAFE_RADIUS * 3f
private const val SIEGE_MIN_SECONDS = 3 * 60f
private const val SIEGE_MAX_SECONDS = 7 * 60f

/** How far around the midpoint of the two ports counts as the lane, on top of half their
 *  separation. */
private const val LANE_RADIUS_MARGIN = 200f
private const val LANE_MAX_RADIUS = 450f
/** The second port is drawn from this many nearest neighbours of the first, so a lane is one
 *  someone would plausibly sail rather than two random dots. */
private const val LANE_NEIGHBOUR_POOL = 5
private const val LANE_MIN_SECONDS = 8 * 60f
private const val LANE_MAX_SECONDS = 12 * 60f
/** Prizes that fill the band's holds: it goes home without waiting for the rest of its time. */
private const val FULL_HOLDS = 3

/** Long on purpose: the point of a raid is that a place is dangerous for a while - long enough
 *  for a captain's route to run into it - not that the player catches a skirmish. */
private const val RESPONSE_MIN_SECONDS = 90f
private const val RESPONSE_MAX_SECONDS = 180f
/** A town sends for its ships as soon as it sees the way out closed. What takes time is their gathering: they
 *  come two or three minutes after the cordon, see [Siege]. */
private const val TOWN_CALLS_MIN_SECONDS = 45f
private const val TOWN_CALLS_MAX_SECONDS = 120f
/** A town sees for itself who is lying off it. Word of pirates out at sea has to be brought in. */
private const val WORD_FROM_THE_SEA = 3f
private const val NAVAL_WAVE_BASE = 2
private const val NAVAL_WAVE_MAX = 5

/** How whole a warship has to be to be sent against a raid. */
private const val FIT_FOR_SQUADRON = 0.6f
/** How long new walls keep the pirates in mind of them: about two hours. */
private const val WALLS_LAST_SECONDS = 2 * 60 * 60f

/** Standing with a town's owner for each raider the player sinks there. */
private const val RAIDER_SUNK_STANDING = 3
/** How long how a raid came out is talked of. */
private const val OUTCOME_LASTS_SECONDS = 20 * 60f

/** How close every member must be before a band counts as formed up and sets out. */
private const val RALLY_TOLERANCE = 260f
/** How much of what she could sail in a straight line a ship makes good round the islands. */
private const val ROUNDABOUT = 0.7f
/** Wake points of separation between one ship in the line and the next. */
private const val FORMATION_TRAIL_WAYPOINTS = 2
/** How far the leader sails before dropping another breadcrumb, and how many it keeps. Spacing
 *  has to be short enough that steering from one point to the next never cuts a corner across
 *  land, which is the entire reason a wake is safer than a shared route. */
private const val WAKE_SPACING = 22f
private const val WAKE_MAX_POINTS = 96
/** How far off the line a straggler may be before it stops steering at its station and asks for
 *  a proper route back to it. */
private const val FORMATION_REJOIN_DISTANCE = 220f
private const val FORMATION_REJOIN_INTERVAL = 1f
/** Tries at finding a sailable spot inside a raid before settling for its centre. */
private const val STATION_PLACEMENT_ATTEMPTS = 12

/** How the latest raid came out, for the taverns. */
class RaidOutcome(val kind: RaidKind, val portA: String, val portB: String, val ending: RaidEnding, val atGameMinutes: Float)

/**
 * The raids of the world: when the pirates come, where, and how it ends. One at a time.
 *
 * Nothing here happens because a clock ran out. The pirates are drawn to where goods have lately
 * changed hands ([Merchantmen.bustle]), and how soon they come again, and whether for a town or
 * for the ships on a lane, depends on how it went for them the last few times ([daring]). What
 * becomes of a raid is settled on the water: by whether the navy gets there, whether the player
 * takes a hand, how battered the band is by the time it goes in.
 *
 * A raid sails no ship of its own. It borrows a few pirates and the nearest warships by moving
 * their anchors (see [PirateRaid]), and they fight by the same standing rules as everywhere else
 * on the map - see [Encounters].
 */
class Raids(private val world: GameWorld, private val events: WorldEvents) {

    var active: PirateRaid? = null
    private val siege = Siege(world)

    /** What is left of the quiet before the next raid, in seconds of ordinary spirits: a bold crew
     *  wears it away faster than the clock, a cowed one slower. */
    var quietLeft = FIRST_RAID_DELAY_SECONDS

    /** Whether the raid that is due is to be on a town. Null while nothing is due. */
    var plan: Boolean? = null

    /** The pirates' spirits - see [end]. */
    var daring = 1f

    /** How many warships each power will commit to the next raid. Rises when a squadron is beaten to the
     *  last ship, resets when one holds the field. Per faction on purpose: they act independently. */
    val navalEscalation = mutableMapOf<Faction, Int>()

    /** Towns that have rebuilt after a raid, and for how much longer their new walls count. */
    val walls = mutableMapOf<String, Float>()

    /** Towns that were still rebuilding when last looked at, so that the moment one is done can be
     *  told from never having been plundered at all. */
    val rebuilding = mutableSetOf<String>()

    var latest: RaidOutcome? = null

    /** The town nothing sets out for just now: its trade waits in port until this is over. */
    val besieged: String? get() = active?.besieged

    /** Whether a ship lying in [from] and bound for [to] had better stay where she is. */
    fun holdsUp(from: String, to: String): Boolean = besieged?.let { it == from || it == to } == true

    fun update(delta: Float) {
        daring += (1f - daring) * (1f - exp(-delta / DARING_MEMORY_SECONDS))
        tendTowns(delta)
        val raid = active
        if (raid == null) {
            quietLeft -= delta * daring
            if (quietLeft <= 0f) begin()
            return
        }

        // Ends early once the water is clear: "they have been driven off" should not wait for a
        // clock, and a raid with nobody left in it is over in any phase (REVIEW.md, finding 13).
        val afloat = raid.pirates(world.aiShips)
        if (afloat.isEmpty()) {
            end(raid, if (raid.announced) RaidEnding.DRIVEN_OFF else RaidEnding.CALLED_OFF)
            return
        }
        // A siege is over as soon as there are too few of them for it, whatever they were at.
        if (raid.besieged != null && raid.phase == RaidPhase.RAIDING && afloat.size < SIEGE_NEEDS) {
            end(raid, RaidEnding.DRIVEN_OFF)
            return
        }
        when (raid.phase) {
            RaidPhase.GATHERING -> gather(raid, delta)
            RaidPhase.SAILING -> {
                keepFormation(raid, delta)
                // Off a town they are there when there are enough of them for a siege, whoever leads. The others
                // come up to their posts.
                val there = afloat.count { it.position.dst(raid.centre) <= raid.radius }
                val head = raid.leader(afloat)
                val arrived = if (raid.kind == RaidKind.SIEGE) there >= SIEGE_NEEDS.coerceAtMost(afloat.size)
                    else head != null && head.position.dst(raid.centre) <= raid.radius
                if (arrived) takeStation(raid, afloat)
            }
            RaidPhase.RAIDING -> workTheWater(raid, afloat, delta)
            RaidPhase.STORMING -> {
                siege.relieve(raid, afloat, delta)
                siege.storm(raid, afloat, delta)?.let { end(raid, it) }
            }
            RaidPhase.LOADING -> {
                siege.relieve(raid, afloat, delta)
                siege.load(raid, afloat, delta)?.let { end(raid, it) }
            }
        }
    }

    // --- where, and with whom -----------------------------------------------------------------

    private class Site(
        val kind: RaidKind,
        val portA: String,
        val portB: String,
        val centre: Vector2,
        val radius: Float,
        val seconds: Float
    )

    /**
     * The quiet is over. What they are up for is settled once: a town takes five of them, and until there are
     * as many to spare they bide their time. With four they begin all the same, since the last may well join
     * while they gather, and if there are not even that many, in the end it is the ships at sea.
     */
    private fun begin() {
        val forTown = plan ?: (GameRandom.nextFloat() < (SIEGE_CHANCE * daring).coerceIn(SIEGE_CHANCE_LEAST, SIEGE_CHANCE_MOST)).also { plan = it }
        val enough = if (quietLeft > -WAITS_FOR_FIVE) SIEGE_BAND else SIEGE_BAND - 1
        val ready = fitForRaid().size >= enough
        if (forTown && !ready && quietLeft > -WAITS_FOR_FOUR) return
        // No site is no raid yet, and the next tick asks again.
        val site = (if (forTown && ready) siegeSite() else laneSite()) ?: return
        plan = null
        send(site)
    }

    /** A siege of [town] in particular, whatever the pirates' spirits: for a test, and for the
     *  screenshot that shows one. */
    internal fun besiege(town: ResolvedPort) = send(siegeOf(town))

    /** Calls up a band for [site]. */
    private fun fitForRaid(): List<AiShip> =
        world.aiShips.filter { it.role == AiShipRole.PIRATE && !it.laden && !it.hasHadEnough && world.fights.of(it) == null }

    private fun send(site: Site) {
        // The stoutest hulls for a town and the fastest for a lane: three sloops lying off Havana
        // are no siege, and a galleon never yet caught a merchantman. Where each of them happens to
        // be does not matter, since they gather at the lair whatever the target.
        val recruits = fitForRaid()
            .sortedByDescending { if (site.kind == RaidKind.SIEGE) it.currentHull.toFloat() else it.speed }
            .take(if (site.kind == RaidKind.SIEGE) SIEGE_BAND else LANE_BAND)
        if (recruits.isEmpty()) {
            quietLeft = rollQuiet()
            return
        }
        val raid = PirateRaid(
            portA = site.portA,
            portB = site.portB,
            centre = site.centre,
            radius = site.radius,
            secondsRemaining = site.seconds,
            responseDelay = if (site.kind == RaidKind.LANE) GameRandom.nextFloat(RESPONSE_MIN_SECONDS, RESPONSE_MAX_SECONDS) * WORD_FROM_THE_SEA
                else GameRandom.nextFloat(TOWN_CALLS_MIN_SECONDS, TOWN_CALLS_MAX_SECONDS),
            rallyPoint = world.pirateLairAnchor(),
            kind = site.kind
        )
        recruits.forEach { enlist(raid, it) }

        active = raid
        GameLog.log(
            GameLog.Category.AI,
            "raid forming ${raid.label} (${raid.kind.name.lowercase()}): ${recruits.size} pirates gathering, " +
                "daring ${"%.2f".format(daring)}, ${raid.secondsRemaining.toInt()}s once on station"
        )
    }

    /** [pirate] is of the band. Anchored at the rally point first, not the target: they gather before they sail. */
    private fun enlist(raid: PirateRaid, pirate: AiShip) {
        raid.draftIn(pirate, raid.rallyPoint)
        pirate.cruisingGround = raid.centre.cpy()
        keepOnStation(pirate)
        world.breakOffChase(pirate, rest = false)
        raid.band.add(pirate)
    }

    /** Somebody has been stopped on the way to the rally: another takes her place, if there is one who can be
     *  there in time. A town is not to be had with three. */
    private fun fillTheRanks(raid: PirateRaid) {
        if (raid.kind != RaidKind.SIEGE || raid.pirates(world.aiShips).size >= SIEGE_BAND) return
        fitForRaid().filter { !raid.holds(it) && it.position.dst(raid.rallyPoint) < it.speed * raid.gatherSecondsLeft * ROUNDABOUT }
            .maxByOrNull { it.currentHull }?.let { enlist(raid, it) }
    }

    /** What a port weighs when the pirates choose: how much has lately changed hands there. The
     *  player's own trade is deliberately not counted - the world should not arrange its troubles
     *  around them. */
    private fun draw(port: ResolvedPort): Float = QUIET_PORT_WEIGHT + world.merchantmen.bustle(port)

    /** A town worth plundering: not one that is still picking itself up from the last time. */
    private fun siegeSite(): Site? {
        val towns = world.ports.filter { MarketState.woodWanted(it.port.name) <= 0f }
        if (towns.isEmpty()) return null
        return siegeOf(GameRandom.pickWeighted(towns) { draw(it) * if (it.port.name in walls) WALLED_PORT_WEIGHT else 1f })
    }

    private fun siegeOf(town: ResolvedPort) = Site(
        RaidKind.SIEGE, town.port.name, "", town.approachPoint.cpy(), SIEGE_RADIUS,
        GameRandom.nextFloat(SIEGE_MIN_SECONDS, SIEGE_MAX_SECONDS)
    )

    private fun laneSite(): Site? {
        val from = GameRandom.pickWeighted(world.ports, ::draw)
        // A lane, not two ports picked out of a hat: the second is drawn from the handful nearest
        // the first, so the raid sits on a stretch someone would plausibly sail.
        // The pair must be far enough apart that the midpoint clears both harbours' safe water,
        // where the rules forbid anything from happening.
        val to = world.ports
            .filter { it !== from && it.worldPos.dst(from.worldPos) > WorldScale.PORT_SAFE_RADIUS * 2.4f }
            .sortedBy { it.worldPos.dst(from.worldPos) }
            .take(LANE_NEIGHBOUR_POOL)
            .let { if (it.isEmpty()) return null else GameRandom.pick(it) }

        val centre = Vector2((from.worldPos.x + to.worldPos.x) / 2f, (from.worldPos.y + to.worldPos.y) / 2f)
        // Capped, because "nearest five" means something very different for an isolated harbour:
        // a Demerara raid spanned 636 units of open sea, so its three pirates and two warships
        // could wander for ten minutes and barely meet. A lane has to be a stretch of water, not
        // a quarter of the map.
        val radius = (from.worldPos.dst(to.worldPos) / 2f + LANE_RADIUS_MARGIN).coerceAtMost(LANE_MAX_RADIUS)

        // The midpoint of two ports is not necessarily at sea. Cap-Francais sits on the north
        // coast of Hispaniola and Santo Domingo on the south, so the point between them is
        // inland - and a raid sited there is one no ship can ever reach, which is exactly what
        // happened: the band formed up, was given a destination in the middle of an island, and
        // stood at anchor for the rest of the session. Take the nearest sailable water instead,
        // and only if it is still recognisably between the two.
        val station = world.worldMap.findNearestWater(centre.x, centre.y)
        if (station == null || station.dst(centre) > radius) {
            GameLog.log(GameLog.Category.AI, "raid site ${from.port.name} - ${to.port.name} is inland, skipping")
            return null
        }
        return Site(
            RaidKind.LANE, from.port.name, to.port.name, station, radius,
            GameRandom.nextFloat(LANE_MIN_SECONDS, LANE_MAX_SECONDS)
        )
    }

    /** Being called up puts a pirate on station for as long as the raid holds it. A raider whose
     *  own cruise ran out on the way used to turn up, and then decline to touch the shipping there,
     *  which is the one thing a raid exists to do. */
    private fun keepOnStation(pirate: AiShip) {
        pirate.voyage = PirateVoyage.CRUISING
        pirate.cruiseSecondsLeft = maxOf(pirate.cruiseSecondsLeft, CRUISE_MIN_SECONDS)
    }

    // --- the course of a raid -----------------------------------------------------------------

    private fun gather(raid: PirateRaid, delta: Float) {
        fillTheRanks(raid)
        raid.pirates(world.aiShips).forEach(::keepOnStation)
        // Nothing is announced and no clock runs yet: a raid that is still assembling has
        // not happened, and telling the player now sends them out to look at empty sea.
        when (raid.gather(delta, world.aiShips, RALLY_TOLERANCE)) {
            PirateRaid.Gathering.SET_OUT -> {
                raid.phase = RaidPhase.SAILING
                raid.band.forEach { it.anchor = raid.centre.cpy() }
                GameLog.log(GameLog.Category.AI, "raid ${raid.label}: band formed up, setting out")
            }
            PirateRaid.Gathering.ABANDONED -> {
                GameLog.log(GameLog.Category.AI, "raid ${raid.label}: nobody reached the rally point, called off")
                end(raid, RaidEnding.CALLED_OFF)
            }
            PirateRaid.Gathering.WAITING -> Unit
        }
    }

    private fun takeStation(raid: PirateRaid, band: List<AiShip>) {
        // Too few have come through for a siege: they go their ways, and nobody ever hears of it.
        if (raid.kind == RaidKind.SIEGE && band.size < SIEGE_NEEDS) {
            end(raid, RaidEnding.CALLED_OFF)
            return
        }
        raid.phase = RaidPhase.RAIDING
        raid.markAnnounced()
        GameLog.log(GameLog.Category.AI, "raid ${raid.label}: band on station, raiding begins")
        // The course they came by ends in the middle, which for a siege is the harbour itself.
        if (raid.kind == RaidKind.SIEGE) {
            band.forEach(::dropCourse)
            siege.takePosts(raid, band)
            warnOff(raid)
        }
        if (concernsPlayer(raid)) {
            raid.told = true
            events.toast(
                if (raid.kind == RaidKind.SIEGE) "Pirates lie off ${raid.portA}. Hardly a ship goes in or out."
                else "Pirates are hunting between ${raid.portA} and ${raid.portB}. Trade there is unsafe.",
                ToastIcon.Debt
            )
        }
    }

    private fun workTheWater(raid: PirateRaid, afloat: List<AiShip>, delta: Float) {
        afloat.forEach(::keepOnStation)
        if (!raid.responseSent) {
            raid.responseDelay -= delta
            if (raid.responseDelay <= 0f) sendNavalResponse(raid)
        }
        raid.secondsRemaining -= delta
        if (raid.kind == RaidKind.LANE) {
            raid.squadrons.values.forEach { keepLineAhead(it, delta) }
            if (raid.prizes >= FULL_HOLDS || raid.secondsRemaining <= 0f) {
                end(raid, if (raid.prizes > 0) RaidEnding.LADEN else RaidEnding.EMPTY_HANDED)
            }
            return
        }
        siege.keepWatch(raid, afloat, delta)
        siege.relieve(raid, afloat, delta)
        if (raid.secondsRemaining <= 0f && siege.isReady(raid, afloat)) goIn(raid, afloat)
    }

    /** The band goes in against the town, and whoever it concerns is told: the sea stands while they read it. */
    private fun goIn(raid: PirateRaid, band: List<AiShip>) {
        siege.goIn(raid, band, newWalls = raid.portA in walls)
        if (raid.told || concernsPlayer(raid)) {
            raid.told = true
            events.toast("The pirates are going in against ${raid.portA}! Its fort has opened fire.", ToastIcon.Debt)
        }
    }

    /**
     * The raid is over. The survivors go home rather than loitering where nobody is raiding any
     * more - and going home is also what redistributes them, since each picks a fresh cruising
     * ground on the next outward leg. Those who got what they came for ride low with it until
     * they are back at the lair, and are worth catching.
     *
     * How it went stays with the pirates: a success brings them back soon, and for a town; a
     * beating keeps them away for a good while, and out at sea when they do come.
     */
    private fun end(raid: PirateRaid, ending: RaidEnding) {
        settleEscalation(raid)
        raid.fort?.let(world.fights::silence)
        if (ending == RaidEnding.PLUNDERED) {
            raid.plunder = MarketState.plunder(raid.portA)
            walls.remove(raid.portA)
        }
        val survivors = raid.pirates(world.aiShips)
        for (pirate in survivors) {
            pirate.laden = ending == RaidEnding.PLUNDERED || ending == RaidEnding.LADEN
            sendHome(pirate)
        }
        raid.releaseAll()
        active = null
        quietLeft = rollQuiet()
        daring = (daring * heartTakenFrom(ending)).coerceIn(DARING_LEAST, DARING_MOST)
        GameLog.log(
            GameLog.Category.AI,
            "raid ended ${raid.label}: ${ending.name.lowercase()}, ${raid.prizes} prizes, ${survivors.size} pirates " +
                "left; daring ${"%.2f".format(daring)}"
        )
        if (ending == RaidEnding.CALLED_OFF) return
        latest = RaidOutcome(raid.kind, raid.portA, raid.portB, ending, GameClock.totalGameMinutes)
        if (raid.told || concernsPlayer(raid)) {
            val bad = ending == RaidEnding.PLUNDERED || ending == RaidEnding.LADEN
            events.toast(wordsFor(raid, ending), if (bad) ToastIcon.Debt else ToastIcon.Property)
        }
    }

    private fun heartTakenFrom(ending: RaidEnding): Float = when (ending) {
        RaidEnding.PLUNDERED -> 1.6f
        RaidEnding.LADEN -> 1.3f
        RaidEnding.CALLED_OFF, RaidEnding.EMPTY_HANDED -> 1f
        RaidEnding.BEATEN_BACK -> 0.6f
        RaidEnding.DRIVEN_OFF -> 0.5f
    }

    private fun wordsFor(raid: PirateRaid, ending: RaidEnding): String {
        val where = if (raid.kind == RaidKind.SIEGE) "off ${raid.portA}" else "between ${raid.portA} and ${raid.portB}"
        return when (ending) {
            RaidEnding.CALLED_OFF -> ""
            RaidEnding.DRIVEN_OFF -> "The pirates $where have been driven off."
            RaidEnding.BEATEN_BACK -> "${raid.portA} has beaten the pirates off."
            RaidEnding.PLUNDERED ->
                "Pirates have plundered ${raid.portA} and carried off its ${listed(raid.plunder)}. " +
                    "The town wants wood to rebuild."
            RaidEnding.LADEN -> "The pirates $where have gone home with their plunder."
            RaidEnding.EMPTY_HANDED -> "The pirates $where have gone home empty-handed."
        }
    }

    /** "silver, spices and tobacco". */
    private fun listed(goods: List<Good>): String {
        val names = goods.map { it.displayName.lowercase() }
        return if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString() + " and " + names.last()
    }

    private fun rollQuiet(): Float =
        (-ln(1f - GameRandom.nextFloat()) * MEAN_QUIET_SECONDS).coerceIn(LEAST_QUIET_SECONDS, MOST_QUIET_SECONDS)

    internal fun sendHome(pirate: AiShip) {
        pirate.voyage = PirateVoyage.HOMEBOUND
        pirate.cruisingGround = null
        dropCourse(pirate)
        world.breakOffChase(pirate, rest = false)
    }

    private fun dropCourse(ship: AiShip) {
        ship.path = emptyList()
        ship.pathIndex = 0
    }

    /**
     * Whether a raid is the player's business: close enough to see, on the route of one of their
     * captains, or at a town where they keep a warehouse. The rest of the sea's troubles are for
     * the taverns to tell - a window for each of them stopped the game three or four times a raid,
     * wherever on the map it was.
     */
    private fun concernsPlayer(raid: PirateRaid): Boolean {
        val player = world.player
        return world.shipPosition.dst(raid.centre) <= NEWS_REACH ||
            player.captains.any { !it.isIdle && (it.portA in raid.places || it.portB in raid.places) } ||
            raid.kind == RaidKind.SIEGE && player.warehouseAt(raid.portA) != null
    }

    // --- what the ships in it do --------------------------------------------------------------

    /** Where a raid needs this ship to be, or null if it is not in one. */
    fun destinationFor(ship: AiShip): Vector2? {
        val raid = active?.takeIf { it.holds(ship) } ?: return null
        if (raid.besieged != null) return siege.destinationFor(raid, ship)
        if (ship.role == AiShipRole.PIRATE) {
            return when (raid.phase) {
                RaidPhase.GATHERING -> world.pirateBerth()
                RaidPhase.SAILING, RaidPhase.STORMING, RaidPhase.LOADING -> raid.centre
                // On station the band opens out and works the whole of the water. Sending them to
                // the centre itself parks all three on one spot with nothing left to sail to, which
                // is both wrong (a raid is a patrolled stretch, not a picket) and what the
                // watchdog kept reporting as pirates that had stopped moving.
                RaidPhase.RAIDING -> stationIn(raid)
            }
        }
        return if (raid.contains(ship.position)) stationIn(raid) else raid.centre
    }

    /** Whether [ship] lies at a place of her own in a siege, and has been kept there this tick; or has hove to
     *  because one of the band has been attacked on the way. */
    fun lies(ship: AiShip, delta: Float): Boolean {
        val raid = active?.takeIf { it.holds(ship) } ?: return false
        val lies = if (raid.besieged != null) siege.lies(raid, ship, delta) else ship.quarry == null && waitsForTheRest(raid, ship)
        // That is not the lying still the watchdog is there to find.
        if (lies) ship.layTo()
        return lies
    }

    private fun waitsForTheRest(raid: PirateRaid, ship: AiShip): Boolean =
        raid.phase == RaidPhase.SAILING && ship.role == AiShipRole.PIRATE && raid.pirates(world.aiShips).any {
            it !== ship && world.fights.of(it)?.isLeaving == false && it.position.dst(ship.position) < Encounters.SIGHT_RADIUS
        }

    /** Whether [ship] is one of those lying off a town: she stays where she is wanted, and does not look for
     *  trouble or run from it on her own account. */
    fun isBesieger(ship: AiShip): Boolean = active?.let { it.besieged != null && ship in it.posts } == true

    fun isTooFarOut(hunter: AiShip, quarry: AiShip): Boolean =
        active?.takeIf { it.besieged != null }?.let { siege.isTooFarOut(it, hunter, quarry) } == true

    fun mayPursue(ship: AiShip, target: Vector2, tier: Int): Boolean =
        active?.takeIf { it.besieged != null }?.let { siege.mayPursue(it, ship, target, tier) } ?: true

    fun isInTheThick(ship: AiShip): Boolean =
        active?.takeIf { it.besieged != null }?.let { siege.isInTheThick(it, ship) } == true

    fun hasNoRefuge(ship: AiShip): Boolean =
        active?.takeIf { it.besieged != null }?.let { siege.hasNoRefuge(it, ship) } == true

    /**
     * The besieged water [ship] keeps out of, whatever way she is bound: pirates who are not of the band, so
     * that every black sail off the town is a besieger's; warships nobody has sent for, who are no match for
     * five; and the squadron itself, until it has gathered. Merchantmen turn back on their own account, see
     * [Merchantmen].
     */
    fun givesWideBerth(ship: AiShip): PirateRaid? {
        val raid = active?.takeIf { it.besieged != null } ?: return null
        val sentFor = raid.holds(ship) && (ship.role == AiShipRole.PIRATE || raid.reliefUnderWay)
        return raid.takeIf { ship.role != AiShipRole.TRADE && !sentFor }
    }

    /** Those with business of their own where the siege now is take it elsewhere. */
    private fun warnOff(raid: PirateRaid) {
        for (stranger in world.aiShips) {
            if (stranger.role == AiShipRole.TRADE || raid.holds(stranger)) continue
            if (stranger.cruisingGround?.let(raid::contains) == true) {
                stranger.cruisingGround = null
                if (stranger.voyage == PirateVoyage.CRUISING) stranger.voyage = PirateVoyage.TRANSIT
            }
            if (stranger.boundFor == raid.portA) stranger.boundFor = ""
            if (stranger.quarry == null && world.fights.of(stranger) == null) dropCourse(stranger)
        }
    }

    /** Somewhere to be inside the raid - sailable, and actually within the circle rather than
     *  snapped to water outside it by a coastline. */
    private fun stationIn(raid: PirateRaid): Vector2 {
        repeat(STATION_PLACEMENT_ATTEMPTS) {
            val angle = GameRandom.nextFloat(0f, MathUtils.PI2)
            val distance = GameRandom.nextFloat(raid.radius * 0.25f, raid.radius * 0.9f)
            val candidate = Vector2(
                raid.centre.x + MathUtils.cos(angle) * distance,
                raid.centre.y + MathUtils.sin(angle) * distance
            )
            world.worldMap.findNearestWater(candidate.x, candidate.y)
                ?.takeIf { raid.contains(it) && !world.isNearAnyPort(it) }
                ?.let { return it }
        }
        return raid.centre
    }

    /** A ship that has broken off a fight has had enough, and leaves the raid it was in, on whichever side. */
    fun leave(ship: AiShip) {
        val raid = active?.takeIf { it.holds(ship) } ?: return
        raid.release(ship)
        if (ship.role == AiShipRole.PIRATE) sendHome(ship)
    }

    /** [hunter] has sunk [target]: a merchantman the band has taken is a prize. One that crossed its
     *  way before it got to where it was going is not - a raid cannot be over before it has begun. */
    fun countPrize(hunter: AiShip, target: AiShip) {
        val raid = active?.takeIf { it.phase == RaidPhase.RAIDING && it.holds(hunter) } ?: return
        if (target.role == AiShipRole.TRADE && hunter.role == AiShipRole.PIRATE) raid.prizes++
    }

    /** A ship has gone down. Inside a raid the loss is marked on the water, so a player arriving
     *  late can still read what went on there; answers the raid's name if that is so. */
    fun onSunk(ship: AiShip): String? {
        val raid = active ?: return null
        val inside = raid.contains(ship.position)
        if (inside) raid.marks.add(SinkMark(ship.position.cpy(), ship.role == AiShipRole.PIRATE))
        raid.release(ship)
        return raid.label.takeIf { inside }
    }

    /** The player has sunk [ship]. If it was one of a raid that has begun, whoever owns the port
     *  it was preying on is the better disposed for it; answers which power that is. */
    fun thanksFor(ship: AiShip): Faction? {
        val raid = active?.takeIf { it.announced && it.holds(ship) } ?: return null
        if (ship.role != AiShipRole.PIRATE) return null
        val port = world.ports.filter { it.port.name in raid.places }.minByOrNull { it.worldPos.dst(ship.position) }
        val flag = port?.port?.faction ?: return null
        world.player.adjustReputation(flag, RAIDER_SUNK_STANDING)
        return flag
    }

    /** How the latest raid came out, while it is still talked of. */
    fun recentOutcome(): RaidOutcome? =
        latest?.takeIf { GameClock.totalGameMinutes - it.atGameMinutes < GameClock.realSecondsToGameMinutes(OUTCOME_LASTS_SECONDS) }

    // --- towns that have been through it ------------------------------------------------------

    /** A town that has had all the wood it wanted has walls it did not have before. */
    private fun tendTowns(delta: Float) {
        val each = walls.entries.iterator()
        while (each.hasNext()) {
            val wall = each.next()
            wall.setValue(wall.value - delta)
            if (wall.value <= 0f) each.remove()
        }
        for (port in world.ports) {
            val name = port.port.name
            if (MarketState.woodWanted(name) > 0f) {
                rebuilding.add(name)
            } else if (rebuilding.remove(name)) {
                walls[name] = WALLS_LAST_SECONDS
                GameLog.log(GameLog.Category.ECONOMY, "$name has rebuilt")
            }
        }
    }

    // --- the navy's answer --------------------------------------------------------------------

    /**
     * The navies of the ports' owners send whichever warships are NEAREST - not a random
     * pick. Response time then follows from geography on its own: a patrol already in the area
     * turns up quickly, and a raid far from anyone's home waters gets to run for a while.
     * Standing with the player is irrelevant here; they are coming for the pirates.
     */
    private fun sendNavalResponse(raid: PirateRaid) {
        raid.markResponseSent()
        val owners = world.ports.filter { it.port.name in raid.places }.mapNotNull { it.port.faction }.toSet()
        // Each power answers on its own account, with its own squadron and its own memory of how
        // the last one went - they are not a coalition, they merely have neighbouring problems.
        var anySent = false
        for (faction in owners) {
            if (sendSquadron(raid, faction, owners.size)) anySent = true
        }
        if (!anySent) GameLog.log(GameLog.Category.AI, "raid ${raid.label}: no warships available to respond")
    }

    /**
     * One power's answer: the nearest warships it has, sent out together rather than trickling in
     * one at a time.
     *
     * Strength comes from [navalEscalation] - a squadron that was beaten is replaced by a larger
     * one next time. A power that keeps losing ships to the same corridor eventually turns up in
     * force, which is both what a state would do and a way for the world to answer the player's
     * question "is anyone doing anything about this?". Where two powers have a stake in the same
     * water each sends its share of that and not the whole: [parties] is how many there are.
     */
    private fun sendSquadron(raid: PirateRaid, faction: Faction, parties: Int): Boolean {
        val strength = (navalEscalation.getOrDefault(faction, NAVAL_WAVE_BASE) + parties - 1) / parties
        // Those in harbour are called out as well, except from the town itself: whoever is in there stays,
        // and helps to defend it.
        val harboured = world.merchantmen.inPort.filter { it.port.port.name != raid.besieged }
        val squadron = (world.aiShips + harboured.map { it.ship })
            .filter { it.role == AiShipRole.MILITARY && it.faction == faction && !raid.holds(it) && it.currentHull >= it.maxHull * FIT_FOR_SQUADRON }
            .sortedBy { it.position.dst(raid.centre) }
            .take(strength)
        if (squadron.isEmpty()) return false
        // Anchored on the trouble itself. They set out from wherever the nearest of them were, and
        // travel in company rather than trickling in one at a time.
        for (ship in squadron) {
            raid.draftIn(ship, raid.centre)
            ship.boundFor = "" // her rounds can wait
            harboured.firstOrNull { it.ship === ship }?.let { it.secondsLeft = 0f }
        }
        raid.squadrons.getOrPut(faction) { mutableListOf() }.addAll(squadron)
        if (raid.kind == RaidKind.SIEGE) siege.callOut(raid, squadron)
        GameLog.log(
            GameLog.Category.AI,
            "raid ${raid.label}: ${faction.displayName} sent ${squadron.size} warships (wave strength $strength)"
        )
        return true
    }

    /** Records how a power's squadron fared, so the next one is sized accordingly. */
    private fun settleEscalation(raid: PirateRaid) {
        for ((faction, squadron) in raid.squadrons) {
            // Beaten is beaten, whether they went down or were driven off to be mended.
            val survivors = squadron.count { raid.holds(it) }
            val current = navalEscalation.getOrDefault(faction, NAVAL_WAVE_BASE)
            navalEscalation[faction] = if (survivors == 0) {
                (current + 1).coerceAtMost(NAVAL_WAVE_MAX)
            } else {
                NAVAL_WAVE_BASE
            }
            GameLog.log(
                GameLog.Category.AI,
                "raid ${raid.label}: ${faction.displayName} lost ${squadron.size - survivors} of " +
                    "${squadron.size}; next wave ${navalEscalation[faction]}"
            )
        }
    }

    // --- sailing in company -------------------------------------------------------------------

    /**
     * Line ahead: followers sail the leader's own path, a few waypoints behind it.
     *
     * They copy the route rather than steering to an offset beside the leader because the route
     * is a chain of water cells by construction, while an offset abeam runs a follower onto the
     * shore every time the band passes a headland. Trailing along the same track is also what a
     * squadron actually looked like.
     */
    private fun keepFormation(raid: PirateRaid, delta: Float) {
        val afloat = raid.pirates(world.aiShips)
        afloat.forEach(::keepOnStation)
        siege.standByEachOther(afloat)
        val head = raid.leader(afloat) ?: return
        if (head.path.isEmpty() || head.pathIndex >= head.path.size) world.retargetAiShip(head)
        keepLineAhead(listOf(head) + raid.followers(afloat), delta)
    }

    /**
     * Puts [ships] in line astern behind the first of them still afloat - by having each follow
     * the water the leader has *already sailed through*, not the route the leader is about to.
     *
     * The difference is not academic; it cost a raid a third of its strength. Followers used to
     * be handed the leader's current route and dropped into it a few waypoints back. That route
     * begins wherever the leader is now, so the moment the leader rounded a peninsula the last
     * ship in the line was aimed at a waypoint on the far side of the land. It sailed into the
     * shore, sat there, eventually gave up and went home, and the band went on without it.
     *
     * A wake cannot do that. Every point in it is water a hull has demonstrably crossed, and
     * consecutive points are close enough together that steering from one to the next is safe by
     * construction - round a headland the wake goes round the headland too. A ship that has
     * somehow ended up a long way off the line asks the pathfinder for a proper route back to it
     * rather than steering blindly at it.
     */
    private fun keepLineAhead(ships: List<AiShip>, delta: Float) {
        val afloat = ships.filter { ship -> world.aiShips.any { it === ship } }
        val head = afloat.firstOrNull() ?: return
        if (head.path.isEmpty() || head.pathIndex >= head.path.size) world.retargetAiShip(head)
        recordWake(head)

        val wake = head.wake
        if (wake.size < 2) return
        afloat.drop(1).forEachIndexed { order, follower ->
            if (world.runsFromPlayer(follower)) return@forEachIndexed // each for herself, until that is over
            val station = wake.lastIndex - FORMATION_TRAIL_WAYPOINTS * (order + 1)
            if (station < 0) return@forEachIndexed // the wake is not long enough to hold station in yet
            val post = wake[station]

            if (follower.position.dst(post) > FORMATION_REJOIN_DISTANCE || !world.worldMap.openRun(follower.position, post, inshore = true)) {
                // Straggling badly - far enough off the line that steering straight at it could
                // mean crossing land. Rejoin by a real route, and not more than once a second.
                follower.repathCooldown -= delta
                if (follower.repathCooldown <= 0f) {
                    world.routeTo(follower.position, post.cpy())?.takeIf { it.isNotEmpty() }?.let {
                        follower.repathCooldown = FORMATION_REJOIN_INTERVAL
                        follower.path = it
                        follower.pathIndex = 0
                    }
                }
                return@forEachIndexed
            }
            follower.path = wake.toList()
            follower.pathIndex = station
        }
    }

    /** Drops a breadcrumb behind the leader once it has made enough ground to be worth one, and
     *  forgets the oldest so the trail cannot grow without bound. */
    private fun recordWake(leader: AiShip) {
        val wake = leader.wake
        val last = wake.lastOrNull()
        if (last != null && last.dst(leader.position) < WAKE_SPACING) return
        wake.add(leader.position.cpy())
        while (wake.size > WAKE_MAX_POINTS) wake.removeAt(0)
    }
}
