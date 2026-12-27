package com.portroyale.tiny.world

import com.badlogic.gdx.math.Intersector
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.combat.CombatOutcome
import com.portroyale.tiny.diagnostics.GameLog
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.diagnostics.WorldWatchdog
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.FleetSimulation
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.OwnedShip
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.factions.MilitaryStance
import com.portroyale.tiny.factions.militaryStance
import com.portroyale.tiny.ships.ShipType
import com.portroyale.tiny.ships.ShipTypes

/** How often the invariant checks sweep the world - see WorldWatchdog. */
private const val WATCHDOG_INTERVAL_SECONDS = 5f
private val PORT_SAFE_RADIUS = WorldScale.PORT_SAFE_RADIUS

/** What a sailor taken home pays for the passage. */
private const val CASTAWAY_REWARD_MIN = 300
private const val CASTAWAY_REWARD_MAX = 700

// Shared AI helpers (review batch 2, step 2). The ones without `private` are read by the game
// as well, until the code that reads them moves here too.
const val AI_SHIP_ARRIVE_THRESHOLD = 16f
/** How fast a destination's appeal falls off with distance from a ship's anchor, in world units.
 *  Bigger means flatter, and flat is the old aimless wandering. */
internal const val HOME_WATERS_SCALE = 500f
/** How often a ship ignores its own flag entirely when choosing where to go - what keeps home
 *  waters a bias rather than a border. */
internal const val FOREIGN_PORT_CHANCE = 0.12f
/** Where a pirate loiters, as a multiple of a port's safe radius: outside it, but within sight. */
private const val PROWL_RADIUS_MULTIPLIER = 1.25f
/** How far along its opening route a ship may be placed at start-up. Not 0 or 1: a ship exactly
 *  at either end is a ship in harbour, which is the look this avoids. */
private const val SCATTER_MIN_PROGRESS = 0.08f
private const val SCATTER_MAX_PROGRESS = 0.92f
/** Tries at finding somewhere a ship can actually be given a route to - see retargetAiShip. */
private const val RETARGET_ATTEMPTS = 4
/** How wide a stretch of sea a cruising pirate calls its ground. */
const val CRUISING_GROUND_RADIUS = 320f
/** How long a pirate works its ground before going home. Long enough to be worth the passage
 *  out, short enough that the fleet keeps redistributing itself over a session. */
const val CRUISE_MIN_SECONDS = 4 * 60f
const val CRUISE_MAX_SECONDS = 8 * 60f
/** Tries at finding a sailable spot around a point before settling for the point itself. */
private const val PROWL_PLACEMENT_ATTEMPTS = 8
/** Ports within this range of each other make for water someone actually sails. */
const val BUSY_CORRIDOR_RADIUS = 900f
// Scaled with the M14b port roster (12 -> 28 harbours) to hold roughly the pre-expansion density
// of ships per port - otherwise the original 16 hulls spread over more than twice the coastline
// and the sea reads as deserted. Rough by intent; real numbers come out of long play tests.
//
// Of the three, the military count is the one most likely to need trimming: M14 made a faction's
// navy react in graded steps, so a player who lets their standing slide now meets far more of
// these than the old single hostile threshold ever produced.
//
// Traders are not counted here: there is one to a port (see Merchantmen).
const val MILITARY_SHIPS_PER_FACTION = 3
const val PIRATE_SHIP_COUNT = 8

// AI ship update, the watchdog and encounters with the player (review batch 2, step 4).
/** Where hulls touch and shooting starts - see Encounters.CONTACT_RADIUS for why this is now
 *  under a ship length rather than the two it used to be. */
private val AI_SHIP_ENGAGE_RADIUS = Encounters.CONTACT_RADIUS
// Every ship sees exactly as far as every other - see Encounters.SIGHT_RADIUS. Comfortably
// larger than the range at which hulls touch, so an outmatched pirate notices the player and
// starts running well before combat can trigger.
private val PIRATE_FLEE_AWARENESS_RADIUS = Encounters.SIGHT_RADIUS
/** How long a pursuer may go on without getting further than a ship's length from one spot. A Galleon
 *  that has sighted her prize dead astern takes nine seconds to come about and four more to get that
 *  far; nobody in open water takes longer, and round the land there is a course to be laid. */
private const val PURSUIT_PINNED_SECONDS = 20f
/** How close two AI ships have to be before they start easing away from each other - a full
 *  Galleon length, see WorldScale.HULL_CLEARANCE. */
private val SHIP_SEPARATION_RADIUS = WorldScale.HULL_CLEARANCE
/** See WorldScale for both of these and why they are bounded by hull speed. */
private val SHIP_SEPARATION_STRENGTH = WorldScale.SEPARATION_DRIFT
private val SEPARATION_SPEED_FRACTION = WorldScale.SEPARATION_SPEED_FRACTION
/** How far ahead a ship looks for others in her way, in units and in seconds, and how far she bears away for one
 *  that is right in it. */
private const val CLEAR_AHEAD = 120f
private const val LOOKS_AHEAD_SECONDS = 7f
private const val BEARS_AWAY_DEGREES = 40f
private const val BEARS_AWAY_SECONDS = 4f
private const val BEARS_AWAY_CLEARANCE = 3
/** How much of the arrival radius counts as "on final approach", where separation stops applying.
 *  Has to exceed SHIP_SEPARATION_RADIUS / AI_SHIP_ARRIVE_THRESHOLD, or crowding could still hold a
 *  ship just outside its own destination. */
private const val DOCKING_APPROACH_MULTIPLIER = 3f
/** Seconds between a hunter looking around for a target. */
private const val HUNT_DECISION_INTERVAL = 2.5f
/** How long a ship that could not be given a route waits before asking again. */
private const val RETARGET_RETRY_SECONDS = 0.5f
/** Headings to try, in degrees off the line home, when working out of a pocket - see findWayOut. */
private val STRAND_ESCAPE_ANGLES = intArrayOf(0, 30, -30, 60, -60, 90, -90, 120, -120, 150, -150, 180)
private const val AI_REPAIR_SECONDS = 150f
/** How much of her hull a pirate wants back before she leaves the lair again. */
private const val MENDED = 0.9f
/** How long a merchantman that got away hurt makes for the harbour she has chosen, before she thinks of
 *  her voyage again. Nowhere is further off than this. */
private const val LIMPING_SECONDS = 5 * 60f
private const val ATTACK_COOLDOWN_MIN = 20f
private const val ATTACK_COOLDOWN_MAX = 40f
/** How far a lookout sees a sail - the same distance for everyone, see Encounters.SIGHT_RADIUS. */
private val LOOKOUT_RADIUS = Encounters.SIGHT_RADIUS
/** How wide a berth a re-laid course gives the threat. */
private const val THREAT_AVOID_RADIUS = 140f
/** Closer than this a threat is steered clear of a second time. */
private const val TOO_CLOSE = 110f
/** Ships this near to one another are in company, and stand by each other. */
private const val COMPANY_RADIUS = 130f
/** How far off the player a pirate running from them means to get, and the bearings it tries, in
 *  degrees off straight away. */
private const val FLIGHT_CLEARANCE = 360f
private val FLIGHT_BEARINGS = floatArrayOf(0f, 30f, -30f, 60f, -60f, 90f, -90f, 120f, -120f)
/** How near the edge of the chart it will go to get there. It does not run up against the end of the
 *  world, where it could only crawl along the border with the player close behind. */
private const val FLIGHT_EDGE_BERTH = 150f
/** How far round a bearing's mark to look for water: a little way, or it would be another bearing. */
private const val FLIGHT_WATER_SEARCH_CELLS = 6
private const val FLIGHT_COURSES_PER_TICK = 2
/** A course that comes this much nearer the player than the pirate is already is one past them. */
private const val FLIGHT_NO_NEARER = 0.7f
/** How long a course away is left alone before it may be thought better of. */
private const val FLIGHT_RECONSIDER_SECONDS = 2f
/** How long a pirate that found none goes about its business before it looks again: long enough to
 *  get past the player in the mouth of a bay, instead of turning back half way over and over. */
private const val FLIGHT_RETRY_SECONDS = 20f
/** Seconds between lookout checks - pathfinding is not free, and a ship does not need to
 *  reconsider its whole route sixty times a second. */
private const val THREAT_CHECK_INTERVAL = 2f
/**
 * How little of the way a hull could have made in one sweep counts as "not moving".
 *
 * It used to be a flat two world units, which looked generous and was not: the sweep itself was
 * counted in *game* seconds, so at 20x speed it came round every quarter of a real second, and
 * any hull that paused for fifteen frames - coming about, waiting its turn for a course - was
 * filed as stuck. A hundred and ten of a hundred and thirty-seven lines in a session log were
 * this one check, which is the state a diagnostic is in when it has stopped being one.
 *
 * Measuring against the distance the hull *could* have covered makes the test mean the same
 * thing at every game speed, and at a tenth it answers the question actually worth asking: is
 * this ship getting anywhere at all?
 */
private const val WATCHDOG_STUCK_FRACTION = 0.1f
/** How far a hull has to get from a spot to have left it: a Galleon's length. */
private const val BERTH_RADIUS = WorldScale.GALLEON_LENGTH
/**
 * How long a hull may stay at one spot in harbour before the watchdog asks after it.
 *
 * Nothing afloat in this world lies off a port: a ship arrives, comes about and goes out again. Measured
 * over fifty hours with the player taking no part, the longest honest stay was about a minute;
 * hulls that were really caught stayed for anything up to many hours. A player lying close outside
 * a harbour can still keep a pirate in it that has no way out but past them, so the report says how
 * far off they are. Traders do stop to load and unload, but not here: they are out of the sea
 * altogether while they do - see [GameWorld.harboured].
 */
private const val HARBOUR_OVERSTAY_SECONDS = 120f
private const val REP_LOSS_TRADE = -12
private const val REP_LOSS_MILITARY = -15
/** What a merchantman's flag makes of it when the player takes a pirate off her. */
private const val REP_FOR_RESCUE = 2
// M10b persistence (see PortRoyaleGame.giveUpCooldownFor): a ship that just failed to catch its
// target either peels off for a while (CAUTIOUS) or comes straight back (RELENTLESS) - military
// hostility reuses reputation, a pirate reuses the tier gap in lieu of a separate fame stat
// (Project design/03-combat-threat-model.md recommends skipping that extra metric for the MVP).
private const val GIVE_UP_COOLDOWN_CAUTIOUS = 120f
/** Whoever slips away from a fight puts two or three hulls between the ships: the enemy lies this long where she
 *  is, and the player's ship makes off this far, dead away from her or as near to that as the land allows. */
private const val SLIP_SECONDS = 5f
private const val SLIPS_AWAY = 85f
private val SLIP_ANGLES = floatArrayOf(0f, 25f, -25f, 50f, -50f, 80f, -80f, 110f, -110f)
private const val GIVE_UP_COOLDOWN_RELENTLESS = 15f
private const val PIRATE_RELENTLESS_TIER_GAP = 2
// M11: once pursuing, only gives up on a target more than PIRATE_FLEE_AWARENESS_RADIUS times this
// away - a little hysteresis past the noticing radius itself so pursuit doesn't flicker on/off
// for a target sitting right at the boundary.
private const val PURSUIT_GIVE_UP_MULTIPLIER = 1.5f

// How wide a berth a captain's detour gives a threat it's steering around (see
// PortRoyaleGame.evadeIfNeeded) - bigger than AI_SHIP_ENGAGE_RADIUS on purpose, a route that
// only just skirts engage range isn't really avoiding anything.
private const val FLEET_DETOUR_AVOID_RADIUS = 100f

private const val ARRIVE_THRESHOLD = 14f
/** How far off its harbour a captain's ship is seen to turn in: as far as a trader fetches up. */
private const val MAKING_PORT_RANGE = 22f
/** This near a hunted ship the player's goes straight for her over any water, shoals and all. */
private const val HUNT_CLOSE_RANGE = 60f
/** How far off she is out of sight: where the hunters of the world lose theirs too. */
private const val HUNT_SIGHT = Encounters.SIGHT_RADIUS * Encounters.GIVE_UP_MULTIPLIER
/** How long she may stay out of sight, with the player no nearer to her, before she has got away. */
private const val HUNT_LOST_SECONDS = 30f
/** Game minutes a captain waits in a shelter port before sailing on regardless (REVIEW.md, finding 31). */
const val SHELTER_MAX_GAME_MINUTES = 60f
/** Longest single move of the player's ship before water is checked again: half a map cell. */
private const val PLAYER_MOVE_SLICE = 5f
/** How far a port may be for its prices to be known at sea - see GameWorld.portsInReach. */
internal const val NEWS_REACH = 600f
/** How GameWorld.liveIn moves the world: a quarter of a second at a time, with an ordinary
 *  frame's allowance of courses. Half an hour of it takes well under a second. */
private const val LIVE_IN_TICK_SECONDS = 0.25f
private const val LIVE_IN_COURSES = 6

enum class NavMode { MANUAL, AUTOPILOT }

/** Caches the actual sailable route for a captain's CURRENT leg, so a fleet ship follows the
 *  coastline instead of cutting straight across land - recomputed only when the leg's origin/
 *  destination changes (a leg completing and flipping direction, or a redirected route), not
 *  every frame. [avoidedThreat], when set, marks this entry as a hand-pinned evasion path
 *  (see evadeIfNeeded) rather than a plain port-to-port lookup - lets updateFleetEncounters
 *  tell "already reacting to this exact threat" from "haven't reacted yet" without a second
 *  map. A shelter trip uses "" as [origin] (no named route port is its start - see
 *  evadeIfNeeded), which can never collide with a real port name. */
class FleetPathEntry(
    val origin: String,
    val dest: String,
    val path: List<Vector2>,
    val avoidedThreat: AiShip? = null
)

/**
 * The world at sea, apart from the screen that shows it: AI ships, their fights, raids, the fleet's
 * routes, the watchdog, and the player's own hull. Built from the map, the ports and the player;
 * talks to the player only through [events].
 *
 * Being moved out of PortRoyaleGame block by block (Project design/decisions/review-batch-2.md).
 * All of the state lives here already; the logic follows one block per step, and until it does the
 * game reads and writes these fields through forwarding properties under their old names.
 *
 * Nothing in this file may touch Gdx, Scene2D, sound, textures or the game class itself -
 * GameWorldImportsTest holds it to that. Vector2 and MathUtils are fine: they run without a window.
 */
class GameWorld(
    val worldMap: WorldMap,
    val ports: List<ResolvedPort>,
    val player: Player,
    private val events: WorldEvents
) {
    val aiShips = mutableListOf<AiShip>()
    /** The world's trade: what each merchantman carries and where, and those in port just now,
     *  which are not in [aiShips] while they are there. */
    val merchantmen = Merchantmen(this, events)
    /** When the pirates raid, where, and how it ends. */
    val raids = Raids(this, events)
    /** The fights of the sea, all but the player's own. */
    val fights = SeaFights(this, events)
    /** What is left on the water where a ship went down. */
    val wreckage = Wreckage(this, events)
    /** Who is to take the place of the ships that are gone, and when. */
    val newcomers = Newcomers(this)
    /** What the taverns have to say of the rest of the sea. */
    val tavernTalk = TavernTalk(this)
    /** The ship the player is after - see [updateShipHunt]. */
    var huntedShip: AiShip? = null
    /** How long, in world seconds, she has been out of sight and the player no nearer to her. */
    var huntLostFor = 0f
    /** How far there was to go when the hunt last gained ground on her, or lost it. */
    var huntMark = Float.MAX_VALUE
    /** The age of the course laid after her, in world seconds. */
    private var huntCourseAge = 0f

    val watchdog = WorldWatchdog(WATCHDOG_INTERVAL_SECONDS)
    /** Where each AI ship was at the previous watchdog sweep, for the "has not moved" check. */
    val lastWatchdogPositions = mutableMapOf<AiShip, Vector2>()
    /** Sailing time since the last sweep. The sweep comes round on real seconds - a tester's
     *  patience is real - while how far a hull should have got is a question about game time. */
    var watchdogWorldSeconds = 0f
    /** Routes still affordable this frame - see routeTo. */
    var routeBudget = 0

    /** Which ship the fleet sweep starts from this frame, so the rationing of courses comes round
     *  to everyone rather than always falling on the same hulls - see updateAiShips. */
    var fleetScanOffset = 0
    var currentAiTarget: AiShip? = null
    /** The ship the player is being asked about ("Fight / Sail On"), until they answer - a
     *  captain must not sink it while they choose (REVIEW.md, finding 7). */
    var pendingEncounter: AiShip? = null
    /** The flag of the merchantman the player's present enemy was at when they took it on. */
    private var rescued: Faction? = null

    /** Ships already reported as having no way out, so a map problem is mentioned once rather
     *  than sixty times a second - see findWayOut. */
    val boxedInReported = mutableSetOf<Int>()

    /** Where the sailor aboard the player's ship wants to be taken - see [Wreckage]. */
    var passengerDestination: ResolvedPort? = null

    val shipPosition = Vector2()
    var shipHeadingDeg = 0f

    /** Whether the player's ship lies in port. The sea goes on without it, and nobody out there
     *  sees it, meets it or is frightened of it until it puts to sea again - see [putToSea]. */
    var playerInPort = false

    var navMode = NavMode.MANUAL
    var path: List<Vector2> = emptyList()
    var pathIndex = 0
    var destinationPort: ResolvedPort? = null

    val fleetPaths = mutableMapOf<Captain, FleetPathEntry>()
    /** (captain, threat) pairs already logged as having no course away (see reportNoCourse). */
    private val noCourseReported = mutableSetOf<Pair<Captain, AiShip>>()

    /** Ports (and the water right around them) are a safe harbor - no encounter can trigger
     *  there, so leaving a port never dumps the player straight into an ambush from whatever
     *  ship happened to be passing that waypoint at the time. */
    fun isNearAnyPort(pos: Vector2): Boolean =
        ports.any { it.worldPos.dst(pos) < PORT_SAFE_RADIUS }

    /** Somebody pulled out of the water asks to be taken to [port]. There is one berth for a passenger: with
     *  one aboard already the next has to wait, or the first would vanish with their reward (REVIEW.md,
     *  finding 9). Answers whether they came aboard. */
    internal fun takePassenger(port: String): Boolean {
        if (passengerDestination != null) return false
        passengerDestination = ports.firstOrNull { it.port.name == port } ?: return false
        return true
    }

    /** The castaway's part of arriving in [port]: if this is where they asked to go, they pay and
     *  leave. Called first thing on arrival, before the port screen opens - the order the game
     *  has always shown it in. */
    fun deliverPassenger(port: ResolvedPort) {
        if (port === passengerDestination) {
            val reward = GameRandom.nextIntInclusive(CASTAWAY_REWARD_MIN, CASTAWAY_REWARD_MAX)
            player.gold += reward
            passengerDestination = null
            events.toast(
                "You bring the sailor home to ${port.port.name}. Grateful, they press ${reward}g into your hand before disappearing into the crowd.",
                ToastIcon.Coin
            )
        }
    }

    // --- Shared AI helpers: spawning and replacing ships, where they go next and the routes
    // that take them there, who is hostile to whom, and where a captain's ship is on its leg.
    // Moved from PortRoyaleGame as they were (review batch 2, step 2). ---

    /** A trader for every port, a few warships for every flag patrolling its own ports, and a
     *  handful of pirates. */
    /** Every ship is anchored where it is born: a faction ship to the harbour it sailed out of, a
     *  pirate to the lair. That anchor is what gives it home waters - see [retargetAiShip]. */
    fun spawnAiShips() {
        for (faction in Faction.entries) {
            val homePorts = ports.filter { it.port.faction == faction }
            if (homePorts.isEmpty()) continue
            for (home in homePorts) aiShips.add(merchantmen.fitOut(home))
            repeat(MILITARY_SHIPS_PER_FACTION) {
                val home = GameRandom.pick(homePorts).approachPoint
                aiShips.add(commission(AiShipFactory.military(faction, home.cpy())).anchoredAt(home))
            }
        }
        val lair = pirateLairAnchor()
        // Not all eight at the lair. Pirates return home and are replaced there, so seeding them
        // there too meant a permanent crowd in the north-west corner and empty water everywhere
        // else - the map's whole upper quarter thick with black sails and the rest untroubled.
        // They begin where they would be after a passage out: already on station, spread over the
        // busy corridors, with part of a cruise behind them.
        repeat(PIRATE_SHIP_COUNT) { aiShips.add(pirateOnStation()) }
        // Start-up is not a drawn frame, and the world is built before any frame has granted a
        // course: under the per-frame allowance every ship was refused its route here, and the
        // game opened with them all in harbour (finding 29). One search per ship, once, at load is
        // the price scatterAlongRoutes always meant to pay; the first frame's allowance is untouched.
        val frameAllowance = routeBudget
        routeBudget = Int.MAX_VALUE
        scatterAlongRoutes()
        routeBudget = frameAllowance
        GameLog.log(
            GameLog.Category.AI,
            "spawned ${aiShips.size} ships; pirate lair at ${lair.x.toInt()}, ${lair.y.toInt()}"
        )
    }

    /**
     * Starts every ship partway through a voyage it is already making, rather than sitting in
     * harbour waiting for the first frame. Otherwise the world opens with thirty-six ships casting
     * off in unison - which reads as a simulation being switched on, not as a sea that was busy
     * before the player showed up.
     *
     * Done by giving each ship a real route and then dropping it somewhere along it, instead of
     * simulating a few minutes of movement at load time: one pathfinding call per ship either way,
     * but no stall while the game runs the world at ten times speed before showing anything.
     */
    private fun scatterAlongRoutes() {
        for (ship in aiShips) {
            retargetAiShip(ship)
            if (ship.path.isEmpty()) continue

            // Half the warships and pirates are on the way BACK. Reversing the route works
            // because it is the same chain of water cells read the other way; the ship then
            // arrives at its anchor and carries on normally. outbound goes back to true because
            // it means "the next leg heads out", and retargetAiShip has already flipped it.
            if (ship.role != AiShipRole.TRADE && GameRandom.nextFloat() < 0.5f) {
                ship.path = ship.path.reversed()
                ship.outbound = true
                if (ship.role == AiShipRole.MILITARY) homeOf(ship)?.let { ship.boundFor = it.port.name }
            }

            val progress = GameRandom.nextFloat(SCATTER_MIN_PROGRESS, SCATTER_MAX_PROGRESS)
            val index = ((ship.path.size - 1) * progress).toInt().coerceIn(0, ship.path.size - 1)
            ship.pathIndex = index
            ship.position.set(ship.path[index])
            ship.path.getOrNull(index + 1)?.let { next ->
                ship.headingDeg = MathUtils.atan2(next.y - ship.position.y, next.x - ship.position.x) *
                    MathUtils.radDeg
            }
        }
    }

    private fun AiShip.anchoredAt(point: Vector2): AiShip {
        anchor = point.cpy()
        return this
    }

    /** Gives a new ship what she keeps until she sinks: a name nobody else afloat bears, nor anybody lately
     *  sunk, and a temper. Every ship of the world comes through here, and so does one out of a save from
     *  before they had either. */
    internal fun commission(ship: AiShip): AiShip {
        ship.name = ShipNames.pick(ship.role, ship.faction, namesInUse())
        ship.temper = Temper.roll()
        return ship
    }

    private fun namesInUse(): Set<String> = HashSet<String>().apply {
        for (ship in aiShips) add(ship.name)
        for (berth in merchantmen.inPort) add(berth.ship.name)
        for (sinking in tavernTalk.sinkings) {
            add(sinking.victor)
            add(sinking.victim)
        }
    }

    /** What her captain is like just now: a pirate among others of the trade is a bolder one. */
    internal fun temperOf(ship: AiShip): Temper =
        if (ship.role == AiShipRole.PIRATE && raids.active?.holds(ship) == true) ship.temper.inCompany() else ship.temper

    /** [AiShip.hasHadEnough], for a ship as bold as she is just now. */
    internal fun hasHadEnough(ship: AiShip): Boolean = ship.currentHull <= ship.maxHull * temperOf(ship).breaksOffAt

    private fun homeOf(ship: AiShip): ResolvedPort? = ports.minByOrNull { it.approachPoint.dst(ship.anchor) }

    /** The lair itself, snapped to sailable water. It was measured to be open sea, but the map is
     *  due to be redrawn in M16 and a hand-drawn coastline could move under it. */
    /** A pirate already at work somewhere worth working, with part of its cruise behind it.
     *  Falls back to the lair only if no ground can be found at all. */
    private fun pirateOnStation(): AiShip {
        val ground = pickCruisingGround()
        val start = ground ?: pirateBerth()
        val ship = commission(AiShipFactory.pirate(start.cpy())).anchoredAt(start)
        if (ground != null) {
            ship.voyage = PirateVoyage.CRUISING
            ship.cruisingGround = ground.cpy()
            ship.cruiseSecondsLeft = GameRandom.nextFloat(CRUISE_MIN_SECONDS * 0.2f, CRUISE_MAX_SECONDS)
        }
        return ship
    }

    fun pirateLairAnchor(): Vector2 {
        val lair = PirateSea.lair
        return worldMap.findNearestWater(lair.x, lair.y) ?: lair
    }

    /** A berth in the anchorage: pirates ride at anchor spread across it rather than stacked on
     *  one coordinate, which is what made them look like they were pecking at each other. */
    internal fun pirateBerth(): Vector2 {
        repeat(PROWL_PLACEMENT_ATTEMPTS) {
            val candidate = PirateSea.berth(
                GameRandom.nextFloat(0f, MathUtils.PI2),
                GameRandom.nextFloat(0f, 1f)
            )
            worldMap.findNearestWater(candidate.x, candidate.y)?.let { return it }
        }
        return pirateLairAnchor()
    }

    /** Ends a chase. [rest] marks a genuine give-up, which buys the rest of the world a long
     *  breather from this ship - a break-off forgotten in five seconds is not a break-off. */
    fun breakOffChase(hunter: AiShip, rest: Boolean) {
        if (hunter.quarry == null) return
        hunter.quarry = null
        hunter.chaseSeconds = 0f
        hunter.chaseStalledFor = 0f
        hunter.chaseBestRange = Float.MAX_VALUE
        if (rest) hunter.giveUpCooldown = Encounters.CHASE_BREAK_OFF_SECONDS
        // Its route now ends wherever the chase left off; ask for a proper one next frame.
        hunter.path = emptyList()
        hunter.pathIndex = 0
    }

    /** Working the ground: short hops around it rather than a picket on one spot, so a cruising
     *  pirate covers the water it came to cover. */
    private fun prowlNearGround(ship: AiShip): Vector2? {
        val ground = ship.cruisingGround ?: return null
        repeat(PROWL_PLACEMENT_ATTEMPTS) {
            val angle = GameRandom.nextFloat(0f, MathUtils.PI2)
            val distance = GameRandom.nextFloat(CRUISING_GROUND_RADIUS * 0.3f, CRUISING_GROUND_RADIUS)
            val spot = Vector2(
                ground.x + MathUtils.cos(angle) * distance,
                ground.y + MathUtils.sin(angle) * distance
            )
            if (worldMap.isWater(spot.x, spot.y) && !isNearAnyPort(spot)) return spot
        }
        return ground.cpy()
    }

    /** Somewhere worth working: weighted by how many other harbours are within sailing distance,
     *  because that is where the shipping is. Deliberately not weighted by distance from the lair
     *  - that weighting is what kept every pirate in the same stretch of water. */
    fun pickCruisingGround(): Vector2? {
        if (ports.isEmpty()) return null
        val port = GameRandom.pickWeighted(ports) { candidate ->
            1f + ports.count { it !== candidate && it.worldPos.dst(candidate.worldPos) < BUSY_CORRIDOR_RADIUS }
        }
        return prowlPointOutside(port)
    }

    /** Single-port factions (France, Netherlands) would otherwise have nowhere else to "patrol"
     *  to and just sit stuck re-targeting their own home port forever - fall back to any port,
     *  and always exclude wherever the ship already is, so it actually goes somewhere new. */
    /**
     * Where a ship goes next, and the reason the sea stopped looking aimless. This used to be one
     * uniform random pick among a faction's ports - and since M14b a faction spans the whole map,
     * so an English ship was as likely to cross to Belize as to potter around Barbados. Nothing
     * had a territory.
     *
     * Three behaviours now, one per role:
     *  - a trader goes port to port, weighted toward its own home waters (see [weightedPort]);
     *  - a warship patrols out and back, so its faction's waters are somewhere it visibly stays;
     *  - a pirate sorties from its lair to prowl a port's outskirts, then goes home again.
     */
    /**
     * Laying a course, subject to a per-frame allowance.
     *
     * Pathfinding is far and away the most expensive thing here, and the AI's appetite for it
     * scales with game speed while the budget to pay for it does not. Returning null when the
     * allowance is spent simply means "not this frame" - callers leave the ship on its present
     * course and ask again next time, which costs a few frames of staleness and buys a steady
     * frame rate at any speed.
     */
    fun routeTo(from: Vector2, to: Vector2): List<Vector2>? {
        if (routeBudget <= 0) return null
        routeBudget--
        return worldMap.findPath(from, to)
    }

    fun routeAvoiding(from: Vector2, to: Vector2, avoid: Vector2, radius: Float): List<Vector2>? {
        if (routeBudget <= 0) return null
        routeBudget--
        return worldMap.findPath(from, to, avoid, radius)
    }

    /** A course for [ship] to [to], round the water off a besieged town if she has no business there. */
    private fun courseFor(ship: AiShip, to: Vector2): List<Vector2>? {
        val siege = raids.givesWideBerth(ship) ?: return routeTo(ship.position, to)
        return routeAvoiding(ship.position, to, siege.centre, siege.radius)
    }

    fun retargetAiShip(ship: AiShip) {
        // A ship in the middle of a chase has exactly one destination worth having.
        ship.quarry?.let { quarry ->
            routeTo(ship.position, quarry.position.cpy())?.let { route ->
                ship.path = route
                ship.pathIndex = 0
                ship.destination = quarry.position.cpy()
                ship.routeRelays++
            }
            return
        }
        // A ship taking part in a raid has somewhere it must be, and the ordinary weighting will
        // not take it there: an outbound pirate picks a port, so one anchored at the rally point
        // still spent half its time sailing away from it and the band never assembled.
        raids.destinationFor(ship)?.let { forced ->
            courseFor(ship, forced)?.let { route ->
                ship.path = route
                ship.pathIndex = 0
                ship.destination = forced.cpy()
                ship.routeRelays++
            }
            return
        }
        if (ship.role == AiShipRole.TRADE) {
            merchantmen.retarget(ship)
            return
        }
        if (ship.role == AiShipRole.MILITARY) {
            patrol(ship)
            return
        }
        // Several attempts, because a destination can legitimately be no good: A* returns an
        // empty route for a place the ship is already sitting on, and the old code could not tell
        // that apart from "no route exists" - it left the ship with no route at all, which is a
        // ship that never moves again. The rescue in findWayOut could not help either, since a
        // ship parked on its own anchor has nowhere to back away towards. Warships idling at home
        // and pirates home from a cruise sat down permanently for exactly this reason.
        repeat(RETARGET_ATTEMPTS) {
            val destination = when (ship.role) {
                AiShipRole.TRADE, AiShipRole.MILITARY -> return // have voyages of their own, above
                // A pirate goes where its cruise says, not where the old home-waters weighting
                // pulled it - that weighting is precisely what kept the whole fleet in one corner.
                AiShipRole.PIRATE -> when (ship.voyage) {
                    PirateVoyage.TRANSIT -> ship.cruisingGround ?: pickCruisingGround().also { ship.cruisingGround = it }
                    PirateVoyage.CRUISING -> prowlNearGround(ship)
                    PirateVoyage.HOMEBOUND -> pirateBerth()
                }
            }
            if (destination != null && raids.givesWideBerth(ship)?.contains(destination) == true) {
                ship.cruisingGround = null // there is a siege there, and she is not of it
                if (ship.voyage == PirateVoyage.CRUISING) ship.voyage = PirateVoyage.TRANSIT
            } else if (destination != null && destination.dst(ship.position) > AI_SHIP_ARRIVE_THRESHOLD * 2) {
                val newPath = courseFor(ship, destination)
                if (newPath.isNullOrEmpty()) {
                    // That cruising ground cannot be reached from here. Left set, it would be
                    // drawn again on every attempt for the rest of the session and the pirate
                    // would sit at its own front door for ever - which is exactly what two of
                    // them were caught doing. Drop it and pick another.
                    if (ship.role == AiShipRole.PIRATE && ship.voyage == PirateVoyage.TRANSIT) {
                        ship.cruisingGround = null
                    }
                } else {
                    ship.path = newPath
                    ship.pathIndex = 0
                    ship.destination = destination.cpy()
                    ship.routeRelays++
                    return
                }
            }
        }
    }

    /**
     * A warship's round: out to a port of her flag, home again, and into harbour at either end, where she is
     * put right if she needs it (see [Merchantmen.putIn]). Answers whether she is on her way.
     *
     * Several tries, for the reasons given above, and one more: a warship that finds she is where she
     * wanted to go has come to the end of the leg, and the next one goes the other way.
     */
    internal fun patrol(ship: AiShip): Boolean {
        ports.firstOrNull { it.port.name == ship.boundFor }?.let { bound ->
            return merchantmen.putIn(ship, bound) || layCourseTo(ship, bound)
        }
        repeat(RETARGET_ATTEMPTS) {
            val to = if (ship.outbound) weightedPort(ship) else homeOf(ship)
            if (to == null || to.port.name == raids.besieged || to.approachPoint.dst(ship.position) <= AI_SHIP_ARRIVE_THRESHOLD * 2) {
                ship.outbound = !ship.outbound
            } else if (layCourseTo(ship, to)) {
                ship.boundFor = to.port.name
                ship.outbound = !ship.outbound
                return true
            }
        }
        return false
    }

    private fun layCourseTo(ship: AiShip, port: ResolvedPort): Boolean {
        val route = courseFor(ship, port.approachPoint)
        if (route.isNullOrEmpty()) return false
        ship.path = route
        ship.pathIndex = 0
        ship.destination = port.approachPoint.cpy()
        ship.routeRelays++
        return true
    }

    /**
     * Picks a port with a probability that falls off with distance from the ship's [AiShip.anchor]
     * - close to home is likely, the far side of the map is not, and nothing is impossible. A hard
     * radius was rejected: it draws a visible border on the map and can leave a ship at the edge
     * of its own territory with no candidates at all.
     *
     * [FOREIGN_PORT_CHANCE] of the time the faction filter is dropped entirely, which is what
     * keeps home waters a leaning rather than a fence - ships of every flag do turn up everywhere,
     * just not in equal numbers.
     */
    internal fun weightedPort(ship: AiShip): ResolvedPort? {
        val ownWaters = ship.faction?.takeIf { GameRandom.nextFloat() >= FOREIGN_PORT_CHANCE }
            ?.let { faction -> ports.filter { it.port.faction == faction } }
            ?.takeIf { it.size > 1 }
        val pool = ownWaters ?: ports
        val candidates = pool.filter { it.approachPoint.dst(ship.position) > AI_SHIP_ARRIVE_THRESHOLD * 2 }
            .ifEmpty { ports }
        if (candidates.isEmpty()) return null
        return GameRandom.pickWeighted(candidates) { port ->
            val distance = port.approachPoint.dst(ship.anchor)
            val falloff = 1f + distance / HOME_WATERS_SCALE
            1f / (falloff * falloff)
        }
    }

    /**
     * A spot just outside a port's safe harbour - where a pirate can actually do something.
     * Sailing to the approach point itself, as they used to, put them where no encounter can
     * trigger by rule: half a pirate's patrol was spent being harmless.
     */
    private fun prowlPointOutside(port: ResolvedPort): Vector2? {
        val angle = GameRandom.nextFloat(0f, MathUtils.PI2)
        val radius = PORT_SAFE_RADIUS * PROWL_RADIUS_MULTIPLIER
        val target = Vector2(
            port.worldPos.x + MathUtils.cos(angle) * radius,
            port.worldPos.y + MathUtils.sin(angle) * radius
        )
        return worldMap.findNearestWater(target.x, target.y)
    }

    /** A pirate only picks a fight it can plausibly win: it engages a ship whose tier is at most
     *  its own, and otherwise flees on sight instead (see the flee movement branch in
     *  updateAiShips()) - a Brigantine-tier pirate ducks a Galleon-tier target, and a Galleon-
     *  tier pirate has no reason to duck a Brigantine-tier one. [targetTier] generalizes this
     *  over whoever might be encountering the pirate - the player (see checkAiEncounters) or a
     *  fleet captain's ship (see updateFleetEncounters), same comparison either way since a
     *  pirate has no idea who's steering. A faction's military only turns hostile once the
     *  player's reputation with that faction has soured (or a loan with them has gone overdue -
     *  see checkLoanOverdue) - shared across the whole fleet, not tracked per ship, since every
     *  hull still sails under the player's own flag. Trade ships are never auto-hostile to the
     *  player (has to deliberately click one to go after it - see [handleInput] / [huntedShip]),
     *  and by extension never hostile to a fleet captain either. */
    fun isHostile(ship: AiShip, targetTier: Int): Boolean {
        if (hasHadEnough(ship)) return false // she has a hole in her, and other things on her mind
        if (ship.role == AiShipRole.PIRATE) return ship.tier >= targetTier
        if (ship.role != AiShipRole.MILITARY) return false
        val faction = ship.faction ?: return false
        return when (militaryStance(player.reputation[faction] ?: 0)) {
            MilitaryStance.IGNORES -> false
            // Unfriendly, not yet at war: a patrol will bully a target it clearly outguns and
            // leave a well-armed one alone - the same judgement a pirate already makes.
            MilitaryStance.OPPORTUNISTIC -> ship.tier >= targetTier
            MilitaryStance.HUNTS -> true
        }
    }

    /** 1 (Sloop) through 5 (Galleon) matching ShipTypes.ALL's own order; a Wreck counts as the
     *  weakest possible tier (irrelevant in practice for the player - checkAiEncounters already
     *  exempts it from every encounter, hostile or not; a fleet ship is never a Wreck at all). */
    fun shipTier(shipType: ShipType): Int = (ShipTypes.ALL.indexOf(shipType) + 1).coerceAtLeast(1)

    /** The water-adjacent point findPath should actually route to/from - a port's raw worldPos
     *  can sit on or right against land, same reason the player's own autopilot targets
     *  targetPort.approachPoint instead of the port marker itself (see handleInput()). Using
     *  worldPos here was the earlier bug: findPath couldn't start from a point it doesn't
     *  recognize as water, so it silently fell back to the straight-line-through-land path. */
    fun portApproachPos(name: String): Vector2? = ports.firstOrNull { it.port.name == name }?.approachPoint

    /** The real sailable route (A* around islands, same pathfinder as the player's own autopilot)
     *  between two ports by name - the single source of truth both [fleetPath]'s render cache and
     *  [fleetSeaDistance]'s timing calculation build on, so a fleet ship's on-screen speed and its
     *  actual arrival time can never disagree about how far apart two ports really are. */
    fun pathBetweenPorts(from: String, to: String): List<Vector2> {
        val originPos = portApproachPos(from) ?: return emptyList()
        val destPos = portApproachPos(to) ?: return emptyList()
        return worldMap.findPath(originPos, destPos)?.takeIf { it.isNotEmpty() } ?: listOf(originPos, destPos)
    }

    private fun fleetPath(captain: Captain): List<Vector2> {
        if (captain.shelterPort.isNotEmpty()) {
            val pinned = fleetPaths[captain]
            if (pinned != null && pinned.origin == "" && pinned.dest == captain.shelterPort) return pinned.path
            val pos = portApproachPos(captain.shelterPort) ?: return emptyList()
            return listOf(pos.cpy(), pos.cpy())
        }
        val origin = if (captain.headingToB) captain.portA else captain.portB
        val dest = if (captain.headingToB) captain.portB else captain.portA
        val existing = fleetPaths[captain]
        // On the way home the far port can be changed under way (FleetSimulation.redirect), and that is
        // a matter for the next voyage: the ship has sailed from the old one and stays on her course.
        // Laid afresh from the new port, the course put her somewhere else on the map in an instant.
        val underWayHome = !captain.headingToB
        if (existing != null && existing.dest == dest && (existing.origin == origin || underWayHome)) return existing.path

        val computed = pathBetweenPorts(origin, dest)
        fleetPaths[captain] = FleetPathEntry(origin, dest, computed)
        return computed
    }

    /** A point [fraction] (0..1) of the way along a polyline's total length - constant speed
     *  along the whole path, not just "halfway through whichever segment index that'd naively
     *  land on". */
    private fun pointAlongPath(path: List<Vector2>, fraction: Float): Vector2 = placeOn(path, fraction).second

    /** The same, with the index of the last waypoint left behind on the way there. */
    private fun placeOn(path: List<Vector2>, fraction: Float): Pair<Int, Vector2> {
        if (path.isEmpty()) return 0 to Vector2()
        if (path.size == 1) return 0 to path[0].cpy()
        val segLengths = FloatArray(path.size - 1)
        var total = 0f
        for (i in 0 until path.size - 1) {
            val d = path[i].dst(path[i + 1])
            segLengths[i] = d
            total += d
        }
        if (total <= 0f) return 0 to path[0].cpy()
        var target = total * fraction.coerceIn(0f, 1f)
        for (i in segLengths.indices) {
            if (target <= segLengths[i] || i == segLengths.lastIndex) {
                val segFraction = if (segLengths[i] > 0f) (target / segLengths[i]).coerceIn(0f, 1f) else 0f
                val a = path[i]
                val b = path[i + 1]
                return i to Vector2(a.x + (b.x - a.x) * segFraction, a.y + (b.y - a.y) * segFraction)
            }
            target -= segLengths[i]
        }
        return path.lastIndex to path.last().cpy()
    }

    /** [captain]'s course to [dest] out of a save, with what is left of it laid again if there is land
     *  across it on today's chart. What has been sailed stays as it was, and so does the clock of the
     *  leg: the two courses are as good as the same length. */
    internal fun mendedFleetPath(captain: Captain, path: List<Vector2>, dest: String): List<Vector2> {
        if (path.size < 2) return path
        val (passed, at) = placeOn(path, captain.legProgress(GameClock.totalGameMinutes))
        val left = listOf(at) + path.drop(passed + 1)
        if (left.zipWithNext().all { (from, to) -> worldMap.openRun(from, to, inshore = true) }) return path
        val harbour = portApproachPos(dest) ?: return path
        val afloat = if (worldMap.isWater(at.x, at.y)) at else worldMap.findNearestWater(at.x, at.y) ?: return path
        val again = worldMap.findPath(afloat, harbour)?.takeIf { it.isNotEmpty() } ?: return path
        return path.take(passed + 1) + at + again
    }

    /** A fleet captain has no real simulated position (see Captain's class doc) - this derives
     *  one purely for rendering/click-detection, from [fleetPath] and [Captain.legProgress], plus
     *  a heading sampled a little further along the same path so the ship visually turns to
     *  follow the coastline instead of always facing straight at the final destination port. */
    fun fleetShipTransform(captain: Captain): Pair<Vector2, Float>? {
        val path = fleetPath(captain)
        if (path.size < 2) return null
        val progress = captain.legProgress(GameClock.totalGameMinutes)
        val pos = pointAlongPath(path, progress)
        val ahead = pointAlongPath(path, (progress + 0.02f).coerceAtMost(1f))
        val heading = if (ahead.dst(pos) > 0.01f) {
            MathUtils.atan2(ahead.y - pos.y, ahead.x - pos.x) * MathUtils.radDeg
        } else {
            0f
        }
        return pos to heading
    }

    /** Whether [captain]'s ship is on the last ship's length of its way: as good as in port, and safe
     *  there. It is seen to turn in from here, where a trader is taken off the sea too - see
     *  HarbourSights. */
    fun isMakingPort(captain: Captain): Boolean {
        val at = fleetShipTransform(captain)?.first ?: return false
        return captain.legProgress(GameClock.totalGameMinutes) > 0.5f && at.dst(fleetPath(captain).last()) <= MAKING_PORT_RANGE
    }

    /**
     * A ship goes down - and it is the same event whether a raid is running or not. If one is,
     * and this happened inside it, the loss is marked on the water so a player arriving late can
     * still read what went on there. Everything else is unconditional: the wreck leaves the
     * world, whoever flew that flag replaces it, and anyone chasing the deceased needs a new
     * target.
     */
    fun sinkShip(ship: AiShip, victor: String, by: AiShip? = null) {
        // Every way a ship leaves the world comes through here, and only once: a ship already
        // gone is not replaced a second time (REVIEW.md, finding 7).
        if (!aiShips.remove(ship)) return
        val raid = raids.onSunk(ship)
        val hold = ship.hold
        forget(ship, "is sunk: $victor got to her first")
        merchantmen.lost(ship, victor)
        wreckage.left(ship, hold, by)
        tavernTalk.sinkings.record(ship, by)
        newcomers.takePlaceOf(ship)
        events.wentDown(ship.spritePath, ship.position, ship.headingDeg)
        val where = if (raid != null) " near $raid" else ""
        // Logged, never announced. NPCs fight each other constantly now, and a toast for every
        // sinking within sight buries the player under notifications about ships that are none of
        // their business. What happened on the water is told by the water - by what floats there, and
        // the marks a raid leaves - not by a popup.
        GameLog.log(GameLog.Category.COMBAT, "$victor sank ${ship.logName}$where")
    }

    /** [ship] leaves the sea for a harbour, and whatever she was about there with it. */
    internal fun dropEverything(ship: AiShip) {
        breakOffChase(ship, rest = false)
        abandonPursuit(ship)
    }

    /** Nobody goes on chasing, fighting, fleeing from or steering round a ship that is not in the sea any
     *  more, sunk or in port: a reference to it would point at nothing a save could bring back.
     *  If it was the player who was after her, they are told her [fate]. */
    internal fun forget(ship: AiShip, fate: String) {
        if (ship === huntedShip) endHunt("${ship.called.replaceFirstChar { it.uppercase() }} you were after $fate.")
        fights.withdraw(ship)
        for (other in aiShips) {
            if (other.quarry === ship) other.quarry = null
            if (other.fleeingFrom === ship) other.fleeingFrom = null
            if (other.avoidedThreat === ship) other.avoidedThreat = null
        }
    }

    // --- what comes of the fights of the sea - see SeaFights ----------------------------------------

    /** Every hunter that has come within gunshot of what it was after opens fire. */
    private fun openFire() {
        for (hunter in aiShips.toList()) {
            val prey = hunter.quarry ?: continue
            if (fights.of(hunter) != null || hunter.position.dst(prey.position) >= GUN_RANGE) continue
            if (isSafe(hunter) || isSafe(prey)) continue
            // Whether it comes to a fight or two are at her already, this chase is over.
            breakOffChase(hunter, rest = false)
            if (!fights.hasRoomOn(prey)) continue
            breakOffChase(prey, rest = false)
            abandonPursuit(prey)
            fights.open(hunter, prey)
        }
    }

    /**
     * Enemies do not pass each other by in silence. Whoever finds one alongside opens fire, whatever she was
     * about: on her way home, or resting from a chase - that only keeps her from beginning another. But a
     * ship that is making off with a hole in her has nothing to fear from those who have just made it, nor a
     * merchantman from a pirate who is not out for prizes just now: she keeps out of his way by herself.
     */
    private fun fightWhomTheyMeet() {
        for (one in aiShips.toList()) {
            if (one.role == AiShipRole.TRADE || fights.of(one) != null || hasHadEnough(one) || isSafe(one)) continue
            val spent = one.attackCooldown > 0f || raids.active?.holds(one) == true
            val outForPrizes = Encounters.huntsShipping(one.role, one.voyage) && one.attackCooldown <= 0f && one.giveUpCooldown <= 0f
            var alongside: AiShip? = null
            var nearest = GUN_RANGE
            for (other in aiShips) {
                val off = other.position.dst(one.position)
                if (off >= nearest || !Encounters.isHostile(one.role, other.role)) continue
                if (other.role == AiShipRole.TRADE && !outForPrizes || spent && hasHadEnough(other)) continue
                if (isSafe(other) || !fights.hasRoomOn(other)) continue
                alongside = other
                nearest = off
            }
            for (ship in listOf(one, alongside ?: continue)) {
                breakOffChase(ship, rest = false)
                abandonPursuit(ship)
            }
            fights.open(one, alongside)
        }
    }

    /** Whether nobody may touch [ship] where she is: in the water of a harbour, unless it is one that is being
     *  stormed and she has a part in that. */
    private fun isSafe(ship: AiShip): Boolean = isNearAnyPort(ship.position) && !raids.hasNoRefuge(ship)

    /** [ship] has nobody left to fight. Reloading, sorting out the rigging, plugging the holes: for a while
     *  she is not to be had for another. */
    internal fun fightOver(ship: AiShip) {
        // Except to those besieging a town, and those come to relieve it: they have not come to rest.
        if (ship.role != AiShipRole.TRADE && raids.active?.takeIf { it.besieged != null }?.holds(ship) != true) {
            ship.attackCooldown = GameRandom.nextFloat(ATTACK_COOLDOWN_MIN, ATTACK_COOLDOWN_MAX)
        }
        // Where her course led from is not where she is.
        ship.path = emptyList()
        ship.pathIndex = 0
    }

    /** [fighter] has had enough of a fight and makes off. */
    internal fun brokeOff(fighter: Fighter, from: Fighter) {
        when (fighter) {
            is ShipFighter -> {
                limpHome(fighter.ship, (from as? ShipFighter)?.ship)
                if (from is CaptainFighter) {
                    from.captain.lastReport = "${from.captain.name} beat off ${fighter.ship.introduced}."
                }
            }
            is CaptainFighter -> {
                val tier = shipTier(fighter.vessel.shipType)
                for (ship in fights.engaged.filter { it.foe === fighter || it === from }.mapNotNull { (it as? ShipFighter)?.ship }) {
                    abandonPursuit(ship)
                    ship.giveUpCooldown = giveUpCooldownFor(ship, tier)
                }
                fighter.captain.lastReport = "${fighter.captain.name} broke off from ${introduced(from)}, ship battered but afloat."
                limpToShelter(fighter, (from as? ShipFighter)?.ship ?: return)
            }
            is Battery -> Unit // walls do not run
        }
    }

    /** A captain does what everybody does with a hole in the hull, and what a paying-attention player would:
     *  runs for the nearest harbour, to be put right there at the player's cost before going on. Without a
     *  course there the voyage goes on as it was. */
    private fun limpToShelter(fighter: CaptainFighter, enemy: AiShip) {
        val captain = fighter.captain
        val haven = shelters().minByOrNull { it.approachPoint.dst(fighter.position) } ?: return
        val report = captain.lastReport
        if (runForShelter(captain, fighter.vessel, fighter.position, haven, enemy)) {
            captain.lastReport = "$report Making for ${haven.port.name} to be mended."
        }
    }

    private fun introduced(fighter: Fighter): String = (fighter as? ShipFighter)?.ship?.introduced ?: fighter.called

    /** [hunter] is sent after [prey], whatever she thinks of it herself - see [Siege]. */
    internal fun goAfter(hunter: AiShip, prey: AiShip) {
        // Out of the harbour first: from there, and into there, nobody is chased.
        if ((!isSafe(hunter) || raids.isBesieger(hunter)) && !isSafe(prey)) beginChase(hunter, prey)
    }

    /**
     * A ship that has had enough goes to be mended: a pirate to the lair, a warship to the nearest port of
     * her own flag, a merchantman into any harbour that will have her. Nobody goes into a town with
     * pirates lying off it.
     *
     * The course is laid at once and outside the frame's ration: it happens some dozens of times an hour.
     * [enemy] is the ship of the world she has it from, if it was one.
     */
    private fun limpHome(ship: AiShip, enemy: AiShip?) {
        breakOffChase(ship, rest = false)
        abandonPursuit(ship)
        ship.path = emptyList()
        ship.pathIndex = 0
        ship.giveUpCooldown = maxOf(ship.giveUpCooldown, GIVE_UP_COOLDOWN_CAUTIOUS)
        raids.leave(ship)
        when (ship.role) {
            AiShipRole.PIRATE -> {
                raids.sendHome(ship)
                runFor(ship, pirateBerth())
            }
            AiShipRole.MILITARY -> {
                val haven = shelters().filter { it.port.faction == ship.faction }.ifEmpty { shelters() }
                    .minByOrNull { it.approachPoint.dst(ship.position) } ?: return
                ship.boundFor = haven.port.name
                runFor(ship, haven.approachPoint)
            }
            AiShipRole.TRADE -> {
                val haven = enemy?.let { refugeFrom(ship, it) }
                    ?: shelters().minByOrNull { it.approachPoint.dst(ship.position) }?.approachPoint ?: return
                if (!runFor(ship, haven) || enemy == null) return
                ship.fleeingFrom = enemy
                ship.fleeCommitment = LIMPING_SECONDS
            }
        }
    }

    private fun runFor(ship: AiShip, haven: Vector2): Boolean {
        val route = worldMap.findPath(ship.position, haven)
        if (route.isNullOrEmpty()) return false
        ship.path = route
        ship.pathIndex = 0
        ship.destination = haven.cpy()
        return true
    }

    /** [fighter] has been sunk by [victor]. */
    internal fun sunkInFight(fighter: Fighter, victor: Fighter) {
        when (fighter) {
            is ShipFighter -> {
                val ship = fighter.ship
                val prize = ship.goldReward
                val by = (victor as? ShipFighter)?.ship
                if (by != null) {
                    by.sunk++
                    raids.countPrize(by, ship)
                }
                sinkShip(ship, victor.called, by)
                if (victor is CaptainFighter) {
                    player.gold += prize
                    victor.captain.totalProfit += prize
                    victor.captain.lastReport = "${victor.captain.name} sank ${ship.introduced}, and claimed ${prize}g."
                }
            }
            is CaptainFighter -> loseCaptain(fighter, victor)
            is Battery -> Unit // see SeaFights.goesDown
        }
    }

    /** Defeat is total and permanent for a captain, as it has always been: no rescue, no way back. */
    private fun loseCaptain(fighter: CaptainFighter, victor: Fighter) {
        val captain = fighter.captain
        val ship = (victor as? ShipFighter)?.ship
        ship?.let { it.sunk++ }
        events.toast(
            "Your captain ${captain.name} was caught by ${introduced(victor)}, and lost - " +
                "along with their ship and everything aboard.",
            ToastIcon.Castaway
        )
        GameLog.log(GameLog.Category.FLEET, "${captain.name} lost with their ship to ${ship?.logName ?: victor.called}")
        wreckage.leftByCaptain(captain, fighter.position, ship)
        events.wentDown(fighter.vessel.shipType.spritePath, fighter.position, fighter.headingDeg)
        // Whoever else was after them has nobody to be after now.
        for (other in aiShips) if (other.pursuingCaptain === captain) abandonPursuit(other)
        FleetSimulation.loseCaptain(player, captain)
    }

    internal fun portNearest(point: Vector2): ResolvedPort? = ports.minByOrNull { it.approachPoint.dst(point) }

    /** The ports whose news reaches the player as it happens: those less than a minute's sail
     *  from them or from the ship of one of their captains. */
    fun portsInReach(): Set<ResolvedPort> {
        val eyes = player.captains.filter { !it.isIdle }.mapNotNull { fleetShipTransform(it)?.first } + shipPosition
        return ports.filterTo(HashSet()) { port -> eyes.any { it.dst(port.approachPoint) <= NEWS_REACH } }
    }

    /**
     * Lets the world go about its business for [seconds] with nobody watching, so that a new game
     * opens on markets that trade has been at work on and not on the table's plain numbers.
     *
     * Ships and stores only: the calendar stands still, and nothing is announced - no raids, no
     * captains. The player should be lying off a port, where nobody will trouble them.
     */
    fun liveIn(seconds: Float) {
        val allowance = routeBudget
        var left = seconds
        while (left > 0f) {
            routeBudget = LIVE_IN_COURSES
            MarketState.update(LIVE_IN_TICK_SECONDS)
            updateAiShips(LIVE_IN_TICK_SECONDS)
            left -= LIVE_IN_TICK_SECONDS
        }
        routeBudget = allowance
    }

    fun updateAiShips(delta: Float) {
        updateEncounters(delta)
        newcomers.update(delta)
        merchantmen.update(delta)
        // Started from a different ship each frame. Laying courses is rationed, and the ration is
        // spent in the order ships are visited - so a fixed order means the same unlucky ships at
        // the end of the list are refused every single time, for ever, while the ones at the
        // front never wait. Rotating the starting point makes the wait everybody's in turn.
        val fleetSize = aiShips.size
        if (fleetSize == 0) return
        fleetScanOffset = (fleetScanOffset + 1) % fleetSize
        for (position in 0 until fleetSize) {
            val ship = aiShips[(fleetScanOffset + position) % fleetSize]
            // Measured at the top of a ship's turn, so it takes in everything that moved the
            // hull since - including separation, which runs after this loop has finished.
            ship.groundCovered += ship.odometerMark.dst(ship.position)
            ship.odometerMark.set(ship.position)
            if (ship.berthMark.dst(ship.position) > BERTH_RADIUS) {
                ship.berthMark.set(ship.position)
                ship.berthedFor = 0f
            } else {
                ship.berthedFor += delta
            }
            if (ship.giveUpCooldown > 0f) ship.giveUpCooldown -= delta
            // Counted here rather than inside the "needs a route" branch below, because a hull
            // that is blocked while still holding waypoints never reaches that branch - and a
            // timer that is only ever set and never counted down is a ship that asks for help
            // exactly once and then lies there.
            if (ship.retargetCooldown > 0f) ship.retargetCooldown -= delta
            // Self-healing, because prevention alone is not enough: A* refuses to plan a route
            // that STARTS on land, so a ship that has somehow ended up ashore can neither move
            // nor be given anywhere to go, and would sit there for the rest of the session.
            if (!worldMap.isWater(ship.position.x, ship.position.y)) refloat(ship)
            // In a fight she steers by the enemy, and that is done for all of them together below.
            if (fights.holds(ship)) continue
            if (ship.lyingFor > 0f) {
                ship.lyingFor -= delta
                ship.layTo()
                continue
            }
            repairInHomeWaters(ship, delta)
            if (runsFromPlayer(ship)) {
                // Nothing else is on her mind: not a prize, nor whoever else is about.
                keepClearOfPlayer(ship, delta)
            } else {
                // The player is out of sight, and the next time they are met is another matter.
                if (ship.role == AiShipRole.PIRATE) {
                    ship.fleeCommitment = 0f
                    ship.flightBearing = 0
                }
                updateFlight(ship, delta)
                if (!raids.isBesieger(ship)) avoidThreatIfNeeded(ship, delta)
                if (updatePursuit(ship, delta)) continue
                if (closeWithQuarry(ship, delta)) continue
                if (raids.lies(ship, delta)) continue
            }
            if (ship.pathIndex >= ship.path.size) {
                // Asking for a route and being given nothing used to end the matter: the path
                // stayed empty, the same question was asked again next frame, and the ship sat
                // there for the rest of the session. It also asked several times per frame, and
                // laying a course is the most expensive thing this game does - so a refusal now
                // buys a moment's silence while findWayOut works the ship loose.
                if (ship.retargetCooldown > 0f) {
                    findWayOut(ship, delta)
                    continue
                }
                retargetAiShip(ship)
                // Only treat this as a ship that cannot be routed if it was actually refused on
                // the merits. If the frame simply ran out of pathfinding allowance, the ship
                // waits a frame - it is not lost.
                if (ship.path.isEmpty() && routeBudget > 0) {
                    ship.retargetCooldown = RETARGET_RETRY_SECONDS
                    findWayOut(ship, delta)
                }
                continue
            }
            if (bearsAway(ship, delta)) continue
            when (Pilot.follow(ship, AI_SHIP_ARRIVE_THRESHOLD, delta, worldMap::isWater)) {
                Pilot.Step.SAILING -> Unit
                // Out of waypoints. Nothing to do here - the branch above is exactly the one
                // that exists for a hull with nowhere left to go, and it runs next frame.
                Pilot.Step.ARRIVED -> Unit
                Pilot.Step.BLOCKED -> breakFree(ship)
                // Moving, but not arriving. Same answer as blocked - it needs a different way
                // there - and the same rationing, since being stuck is a per-frame condition.
                Pilot.Step.STALLED -> breakFree(ship)
            }
        }
        // After the loop, for the same reason the fights are: going into port takes a ship off the
        // very list being walked.
        merchantmen.berthArrivals()
        // And so does a fight: it can sink a ship.
        openFire()
        fightWhomTheyMeet()
        fights.update(delta)
        // After everyone has moved, not during: separating mid-loop would push ships that have
        // already had their turn this frame and leave the result dependent on list order.
        separateAiShips(delta)
        wreckage.update(delta)
    }

    /**
     * After the player, or the ship of one of their captains: a hostile ship that sights one of them within
     * [PIRATE_FLEE_AWARENESS_RADIUS] leaves what it was doing and goes after it. Once after one it does not
     * change its mind for another (see [AiShip.isPursuing]): reconsidering every frame would mean that a
     * target juking sideways had never been seen.
     *
     * Straight for them while the water between is open, and round the land by the route finder when it is
     * not, as the player's own hunt goes ([updateShipHunt]). It used to be straight at them and nothing
     * else, and whoever put an island between was safe behind it. Now what puts an end to it is the
     * temper of the one who is after them: some tire of it in half a minute.
     *
     * Returns true when this was the ship's turn, so that the caller leaves her ordinary course alone.
     */
    private fun updatePursuit(ship: AiShip, delta: Float): Boolean {
        if (ship.isPursuing && (ship.giveUpCooldown > 0f || !stillThere(ship.pursuingCaptain))) {
            abandonPursuit(ship)
            return false
        }
        if (ship.giveUpCooldown > 0f || !ship.isPursuing && !sightsSomebody(ship)) return false

        val chased = ship.pursuingCaptain
        val targetPos = if (chased == null) shipPosition else fleetShipTransform(chased)?.first ?: shipPosition
        val dist = ship.position.dst(targetPos)
        // A quarry that has reached harbour is gone. Ports are safe (see isNearAnyPort), so
        // hanging about outside one can never pay off - and it was exactly what left pirates
        // parked at a port's doorstep indefinitely after the player slipped inside.
        if (dist > PIRATE_FLEE_AWARENESS_RADIUS * PURSUIT_GIVE_UP_MULTIPLIER || isNearAnyPort(targetPos) ||
            !raids.mayPursue(ship, targetPos, tierOf(chased))
        ) {
            abandonPursuit(ship)
            return false
        }
        ship.pursuitSeconds += delta
        if (ship.pursuitSeconds >= temperOf(ship).chaseSeconds) {
            abandonPursuit(ship)
            ship.giveUpCooldown = giveUpCooldownFor(ship, tierOf(chased))
            return false
        }
        // Under way all this time and still where she was: whatever the chart says, there is no getting
        // through here.
        if (ship.berthedFor >= PURSUIT_PINNED_SECONDS) {
            giveUpBlockedPursuit(ship)
            return false
        }
        return pursue(ship, targetPos, dist, delta)
    }

    /** Orders can outlive their target: the player has been reduced to the ship's boat, a captain has been
     *  lost or recalled since, or is safe in port. The chase used to go on after a ghost on the captain's
     *  old course (REVIEW.md, finding 32). */
    private fun stillThere(captain: Captain?): Boolean =
        if (captain == null) !playerInPort && player.ship.attackable
        else captain in player.captains && !captain.isIdle && !captain.isInPort(GameClock.totalGameMinutes)

    private fun tierOf(captain: Captain?): Int {
        if (captain == null) return shipTier(player.ship)
        return player.ownedShips.find { it.id == captain.shipId }?.let { shipTier(it.shipType) } ?: 1
    }

    /** Looks for somebody of the player's to go after, and goes after the nearest. */
    private fun sightsSomebody(ship: AiShip): Boolean {
        if (ship.role == AiShipRole.TRADE || ship.attackCooldown > 0f) return false
        var bestDist = PIRATE_FLEE_AWARENESS_RADIUS
        var bestCaptain: Captain? = null
        var found = false
        // Nobody sets out after a ship in safe water, only to think better of it the same moment.
        if (stillThere(null) && !isNearAnyPort(shipPosition) && isHostile(ship, tierOf(null))) {
            val dist = ship.position.dst(shipPosition)
            if (dist < bestDist && raids.mayPursue(ship, shipPosition, tierOf(null))) {
                bestDist = dist
                found = true
            }
        }
        for (captain in player.captains) {
            if (!stillThere(captain) || !isHostile(ship, tierOf(captain)) || !fights.hasRoomOn(captain)) continue
            val pos = fleetShipTransform(captain)?.first ?: continue
            val dist = ship.position.dst(pos)
            if (dist < bestDist && !isNearAnyPort(pos) && raids.mayPursue(ship, pos, tierOf(captain))) {
                bestDist = dist
                bestCaptain = captain
                found = true
            }
        }
        if (!found) return false
        ship.isPursuing = true
        ship.pursuingCaptain = bestCaptain
        ship.pursuitSeconds = 0f
        ship.repathCooldown = 0f
        // Wherever she lay before is no part of this chase - see PURSUIT_PINNED_SECONDS.
        ship.berthMark.set(ship.position)
        ship.berthedFor = 0f
        return true
    }

    private fun pursue(ship: AiShip, target: Vector2, range: Float, delta: Float): Boolean {
        val dx = target.x - ship.position.x
        val dy = target.y - ship.position.y
        if (worldMap.openRun(ship.position, target, inshore = range < HUNT_CLOSE_RANGE)) {
            // The way round, or wherever she was bound before, is of no more use.
            ship.path = emptyList()
            ship.pathIndex = 0
            ship.repathCooldown = 0f
            if (steer(ship, dx, dy, delta)) return true
        }
        ship.repathCooldown -= delta
        if (ship.repathCooldown <= 0f || ship.pathIndex >= ship.path.size) {
            routeTo(ship.position, target.cpy())?.takeIf { it.isNotEmpty() }?.let { route ->
                ship.path = route
                ship.pathIndex = 0
                ship.repathCooldown = Encounters.CHASE_REPATH_SECONDS
            }
        }
        // No course to be had this frame, or none at all: as near as she can get, until there is one.
        if (ship.pathIndex >= ship.path.size) return steer(ship, dx, dy, delta)
        Pilot.follow(ship, AI_SHIP_ARRIVE_THRESHOLD, delta, worldMap::isWater)
        return true
    }

    private fun giveUpBlockedPursuit(ship: AiShip) {
        // Worth logging even though it is now handled: a ship repeatedly getting boxed in at
        // the same spot is how a map problem announces itself.
        GameLog.log(
            GameLog.Category.AI,
            "${ship.logName} gave up a chase - blocked by land at " +
                "${ship.position.x.toInt()}, ${ship.position.y.toInt()}"
        )
        abandonPursuit(ship)
        ship.giveUpCooldown = GIVE_UP_COOLDOWN_CAUTIOUS
    }

    /** Runs the invariant checks (see [WorldWatchdog]). Every one of these is a state the world
     *  should never reach; each has a matching bug in this file's history. */
    fun runWatchdog(realDelta: Float, worldDelta: Float) {
        watchdogWorldSeconds += worldDelta
        val sweepGameSeconds = watchdogWorldSeconds
        val swept = watchdog.update(realDelta) { reporter ->
            for (ship in aiShips) {
                val id = ship.logName
                val position = ship.position
                if (!position.x.isFinite() || !position.y.isFinite()) {
                    reporter.problem("$id/nan") { "$id has a non-finite position ($position)" }
                    continue
                }
                if (!worldMap.isWater(position.x, position.y)) {
                    reporter.problem("$id/aground") {
                        "$id is on land at ${position.x.toInt()}, ${position.y.toInt()}"
                    }
                }
                val previous = lastWatchdogPositions[ship]
                val couldHaveMade = ship.speed * sweepGameSeconds
                // A hull at anchor is not a hull in trouble: a harbour is where ships are
                // supposed to sit still, and for a pirate the lair is the harbour.
                val inHarbour = isNearAnyPort(position)
                // And ships that fight go round and round.
                val atRest = inHarbour || PirateSea.contains(position) || fights.of(ship) != null || ship.hasLainTo
                // Excused from the check below, but not from ever leaving - see AiShip.berthMark.
                if (inHarbour && ship.berthedFor > HARBOUR_OVERSTAY_SECONDS) {
                    reporter.problem("$id/harbour-bound") {
                        "$id has not got out of harbour in ${ship.berthedFor.toInt()}s of sailing - at " +
                            "${position.x.toInt()}, ${position.y.toInt()} ${describeShipState(ship)}"
                    }
                }
                if (previous != null && couldHaveMade > 0f && !atRest &&
                    previous.dst(position) < couldHaveMade * WATCHDOG_STUCK_FRACTION
                ) {
                    reporter.problem("$id/stuck") {
                        "$id made ${previous.dst(position).toInt()} units in " +
                            "${sweepGameSeconds.toInt()}s of sailing, out of a possible " +
                            "${couldHaveMade.toInt()}, having actually sailed " +
                            "${ship.groundCovered.toInt()} - at ${position.x.toInt()}, " +
                            "${position.y.toInt()} ${describeShipState(ship)}"
                    }
                }
                lastWatchdogPositions[ship] = position.cpy()
                ship.routeRelays = 0
                ship.groundCovered = 0f
                ship.hasLainTo = false
            }
            lastWatchdogPositions.keys.retainAll(aiShips.toSet())

            // Every loss is replaced in time, so the ships at sea, in port and still to come are always
            // as many. If they are not, a replacement failed to be created somewhere and the seas are
            // quietly emptying - which is precisely the sort of slow drain nobody can spot by eye.
            for (berth in merchantmen.inPort) {
                if (berth.secondsLeft < -HARBOUR_OVERSTAY_SECONDS) {
                    reporter.problem("${berth.ship.logName}/cannot-leave") {
                        "${berth.ship.logName} has been ready to leave " +
                            "${berth.port.port.name} for ${-berth.secondsLeft.toInt()}s and cannot"
                    }
                }
            }
            val expected = ports.size + MILITARY_SHIPS_PER_FACTION * Faction.entries.size + PIRATE_SHIP_COUNT
            if (aiShips.size + merchantmen.inPort.size + newcomers.awaited.size < expected) {
                reporter.problem("fleet/short") {
                    "fleet is ${aiShips.size} ships, ${merchantmen.inPort.size} in port and " +
                        "${newcomers.awaited.size} to come, expected $expected " +
                        "(${aiShips.count { it.role == AiShipRole.TRADE }} trade, " +
                        "${aiShips.count { it.role == AiShipRole.MILITARY }} military, " +
                        "${aiShips.count { it.role == AiShipRole.PIRATE }} pirate)"
                }
            }

            // Nothing is allowed to gather on the water for good.
            wreckage.afloat.firstOrNull { it.secondsLeft <= 0f }?.let { wreck ->
                reporter.problem("wreck/${wreck.of}") { "what is left of ${wreck.of} should have sunk ${-wreck.secondsLeft.toInt()}s ago" }
            }
            for (fighter in fights.engaged) {
                if (fighter.hull <= 0) reporter.problem("fight/${fighter.called}") { "${fighter.called} fights on with no hull left" }
            }

            for (captain in player.captains) {
                if (captain.cargoUnits > 0 && captain.cargoGood == null) {
                    reporter.problem("${captain.name}/phantom-cargo") {
                        "${captain.name} holds ${captain.cargoUnits} units of nothing"
                    }
                }
                if (!captain.isIdle && player.ownedShips.none { it.id == captain.shipId }) {
                    reporter.problem("${captain.name}/ghost-ship") {
                        "${captain.name} is crewing ship ${captain.shipId}, which is not in the fleet"
                    }
                }
            }

            if (!shipPosition.x.isFinite() || !shipPosition.y.isFinite()) {
                reporter.problem("player/nan") { "the player's position is non-finite ($shipPosition)" }
            }
        }
        if (swept) watchdogWorldSeconds = 0f
    }

    /** Puts a beached ship back on the nearest water and clears its stale route. Logged, not
     *  silent: needing this is a symptom, and if it starts happening often the cause is worth
     *  finding rather than papering over. */
    /**
     * Wear heals in home waters, at a careener's pace.
     *
     * Persisting battle damage without this is a one-way ratchet: every hull in the world drifts
     * towards nought and the seas quietly empty of everyone who ever fought. A ship that has made
     * it back to a friendly harbour - or, for pirates, to the anchorage - is a ship being patched
     * up, and is fit again in about [AI_REPAIR_SECONDS]. Away from home nothing heals, so a fleet
     * fighting wave after wave without going back does get worn down and can be finished.
     */
    /**
     * Why this hull is where it is, in one line.
     *
     * The first version of the stuck report said only "has not moved", which named the symptom
     * and nothing else - so every investigation started by guessing which of a dozen systems had
     * hold of the ship. A ship holding station in a raid squadron, a ship waiting its turn for a
     * course, and a ship pinned against a headland are three different faults with the same
     * symptom, and the log has to tell them apart on its own.
     */
    private fun describeShipState(ship: AiShip): String {
        val state = buildList {
            add(ship.role.name.lowercase())
            if (ship.role == AiShipRole.PIRATE) add(ship.voyage.name.lowercase())
            if (ship.isPursuing) add("pursuing-player")
            // Hunting the player and running from them are both steered in a straight line, and can
            // hold a ship against a shore for as long as the player stays about.
            val toPlayer = shipPosition.dst(ship.position)
            if (toPlayer < PIRATE_FLEE_AWARENESS_RADIUS * PURSUIT_GIVE_UP_MULTIPLIER) {
                add("player ${toPlayer.toInt()}u off")
            }
            ship.quarry?.let { add("chasing ${it.logName} ${ship.chaseSeconds.toInt()}s") }
            ship.fleeingFrom?.let { add("fleeing ${it.logName}") }
            fights.of(ship)?.let { add(if (it.isLeaving) "breaking off" else "fighting ${it.foe?.called ?: "nobody"}") }
            if (ship.avoidedThreat != null) add("avoiding")
            raids.active?.takeIf { it.holds(ship) }?.let { raid ->
                val side = if (ship.role == AiShipRole.PIRATE) "raid-band" else "squadron"
                add("$side ${raid.phase.name.lowercase()}")
            }
            add("route ${ship.pathIndex}/${ship.path.size}")
            if (ship.routeRelays > 0) add("${ship.routeRelays} courses laid this sweep")
            if (ship.retargetCooldown > 0f) add("waiting-for-course")
            val nearest = ports.minByOrNull { it.approachPoint.dst(ship.position) }
            if (nearest != null) {
                add("${nearest.approachPoint.dst(ship.position).toInt()}u off ${nearest.port.name}")
            }
            add("clearance ${worldMap.clearanceCellsAt(ship.position.x, ship.position.y)}")
        }
        return "(${state.joinToString(", ")})"
    }

    /** How long it takes to make [ship] as good as new. */
    internal fun secondsToMend(ship: AiShip): Float = (1f - ship.currentHull.toFloat() / ship.maxHull) * AI_REPAIR_SECONDS

    internal fun repairInHomeWaters(ship: AiShip, delta: Float) {
        if (ship.currentHull >= ship.maxHull) return
        val sheltered = if (ship.role == AiShipRole.PIRATE) {
            PirateSea.contains(ship.position)
        } else {
            ports.any {
                it.port.faction == ship.faction && it.port.name != raids.besieged && // the yards there have other work
                    it.worldPos.dst(ship.position) < WorldScale.PORT_SAFE_RADIUS
            }
        }
        if (sheltered) mend(ship, delta)
    }

    /** What [delta] seconds of a careener's work do for [ship]. */
    internal fun mend(ship: AiShip, delta: Float) {
        if (ship.currentHull >= ship.maxHull) return
        ship.repairProgress += ship.maxHull * delta / AI_REPAIR_SECONDS
        val whole = ship.repairProgress.toInt()
        if (whole > 0) {
            ship.repairProgress -= whole
            ship.currentHull = (ship.currentHull + whole).coerceAtMost(ship.maxHull)
        }
    }

    /**
     * Last resort for a ship the pathfinder will not give a route to.
     *
     * A* plans over a grid sampled from the map, and it flatly refuses to plan out of a pocket of
     * water it cannot connect to the open sea - a bay behind a headland, a gap between two
     * Bahamian cays. Ordinary patrol movement can never get into one, because it only ever
     * follows a route A* already approved; a chase can, because it steers straight at its target
     * and only ever checks the very next step for land.
     *
     * So the ship edges back the way it came - towards its anchor, the water it demonstrably
     * reached this place from - trying progressively wider angles until one of them is sea. After
     * a few seconds of that it is back somewhere routable and carries on normally. Reported once
     * per ship, because a spot that keeps swallowing hulls is a map problem worth knowing about.
     */
    private fun findWayOut(ship: AiShip, delta: Float) {
        ship.quarry = null
        val home = Vector2(ship.anchor).sub(ship.position)
        // Sitting exactly on its own anchor, so "back the way you came" means nothing. Any
        // direction will do - the point is to stop being where the pathfinder has nothing to say.
        if (home.len() < 1f) home.set(1f, 0f)
        home.nor()
        val step = ship.speed * delta
        for (turn in STRAND_ESCAPE_ANGLES) {
            val heading = Vector2(home).rotateDeg(turn.toFloat())
            val nextX = ship.position.x + heading.x * step
            val nextY = ship.position.y + heading.y * step
            if (!worldMap.isWater(nextX, nextY)) continue
            ship.position.set(nextX, nextY)
            ship.headingDeg = MathUtils.atan2(heading.y, heading.x) * MathUtils.radDeg
            return
        }
        if (boxedInReported.add(ship.id)) {
            GameLog.log(
                GameLog.Category.AI,
                "${ship.logName} has no sailable way out at " +
                    "${ship.position.x.toInt()}, ${ship.position.y.toInt()}"
            )
        }
    }

    private fun refloat(ship: AiShip) {
        val water = worldMap.findNearestWater(ship.position.x, ship.position.y) ?: return
        GameLog.log(
            GameLog.Category.AI,
            "refloated ${ship.logName} from ${ship.position.x.toInt()}, ${ship.position.y.toInt()} " +
                "to ${water.x.toInt()}, ${water.y.toInt()}"
        )
        ship.position.set(water)
        ship.path = emptyList()
        ship.pathIndex = 0
    }

    /**
     * Being run down: the merchantman drops what it was doing and makes for harbour.
     *
     * The decision is taken **once** per pursuer and then held. The previous version re-decided
     * every frame whether to run for port or straight away, and since the geometry shifts as both
     * ships move, that judgement kept flipping - which is what the eye read as merchantmen jinking
     * pointlessly back and forth instead of fleeing. Commitment is the whole mechanic.
     *
     * From there it is purely a question of the two hulls' speeds, as it should be: a fast
     * merchantman reaches harbour, a slow one is caught, and nothing anywhere gives either of them
     * a turn of speed it does not have.
     */
    private fun updateFlight(ship: AiShip, delta: Float) {
        if (ship.role != AiShipRole.TRADE) return
        val hunter = aiShips.firstOrNull { it.quarry === ship }
        if (hunter == null) {
            // Nobody is after it any more - but it goes on running for a while yet, rather than
            // turning back the instant the pirate breaks off.
            ship.fleeCommitment -= delta
            if (ship.fleeCommitment <= 0f) ship.fleeingFrom = null
            return
        }
        ship.fleeCommitment = Encounters.FLIGHT_COMMITMENT_SECONDS
        if (ship.fleeingFrom === hunter) return

        val refuge = refugeFrom(ship, hunter) ?: return
        val route = routeTo(ship.position, refuge.cpy())
        // Marked as fleeing only once there is actually somewhere to flee along. Setting it first
        // meant that a course refused for any reason - no route, or simply no allowance left this
        // frame - left the ship permanently convinced it was running, so it never asked again and
        // never took evasive action of any kind. It sailed its trading route into the pirate.
        if (route.isNullOrEmpty()) return
        ship.fleeingFrom = hunter
        ship.path = route
        ship.pathIndex = 0
    }

    /** The harbours worth running for. A town with pirates lying off it is no shelter from pirates:
     *  while it counted as one, four in five of the ships that got into a besieged port had never
     *  been bound for it - they had sighted the besiegers and run for the nearest harbour. */
    private fun shelters(): List<ResolvedPort> {
        val shut = raids.besieged ?: return ports
        return ports.filter { it.port.name != shut }
    }

    /** The harbour to run for: the nearest one that does not mean sailing back past the pursuer.
     *  Running towards the ship chasing you is not a plan. */
    private fun refugeFrom(ship: AiShip, hunter: AiShip): Vector2? {
        val away = Vector2(ship.position).sub(hunter.position)
        if (away.len() < 0.01f) return null
        away.nor()
        val open = shelters()
        val ahead = open.filter {
            Vector2(it.approachPoint).sub(ship.position).nor().dot(away) > 0f
        }
        return (ahead.ifEmpty { open })
            .minByOrNull { it.approachPoint.dst(ship.position) }
            ?.approachPoint
    }

    /**
     * The world's standing rules of engagement, applied to every ship every frame whether or not
     * anything special is happening.
     *
     * This used to exist only inside a raid, which meant the map had two different physics: a
     * pirate that happened to be inside a red circle hunted merchantmen, and an identical pirate
     * fifty units outside it sailed politely past them. Events are supposed to concentrate
     * trouble, not to be the only place trouble is possible - so the deciding, the chasing and
     * the fighting all live here now, and a raid merely arranges for more pirates to be in one
     * place at one time.
     *
     * Choosing is deliberately slow ([HUNT_DECISION_INTERVAL]) and sticky: a hunter commits to
     * one target and stays after it. Re-deciding every frame would re-roll the odds sixty times a
     * second, which turns any long-odds attack into a certainty and makes the roll meaningless.
     */
    private fun updateEncounters(delta: Float) {
        val fleetSize = aiShips.size
        if (fleetSize == 0) return
        for (position in 0 until fleetSize) {
            val hunter = aiShips[(fleetScanOffset + position) % fleetSize]
            updateVoyage(hunter, delta)
            if (fights.holds(hunter)) continue
            if (hunter.attackCooldown > 0f) {
                // Reloading, boarding, sorting out the rigging - whatever it is, it is not
                // available for another fight, and should not be shadowing a target either.
                hunter.attackCooldown -= delta
                breakOffChase(hunter, rest = false)
                continue
            }
            if (hunter.role == AiShipRole.TRADE) continue
            val current = hunter.quarry
            if (current != null) {
                pressChase(hunter, current, delta)
                continue
            }
            hunter.huntCheckCooldown -= delta
            if (hunter.huntCheckCooldown > 0f) continue
            hunter.huntCheckCooldown = HUNT_DECISION_INTERVAL
            if (raids.isBesieger(hunter)) continue // goes out when it is her turn, see Siege
            pickQuarry(hunter)?.let { beginChase(hunter, it) }
        }
    }

    /**
     * Carrying on a chase, and knowing when to stop.
     *
     * A chase is a course like any other course in this game: laid by the pathfinder, refreshed
     * every second or so onto where the quarry has got to, and sailed by the ordinary movement
     * code. It used to be per-frame steering straight at the target, which fought with the ship's
     * own route, jammed against every headland and produced the jinking back-and-forth that made
     * the whole map look unnatural.
     *
     * And every chase ends. It ends on catching up, on the quarry reaching harbour, on the clock,
     * or - the honest one - on the hunter noticing that the range has stopped shrinking, which
     * means the ship ahead is simply faster and no amount of persistence will change that.
     */
    private fun pressChase(hunter: AiShip, quarry: AiShip, delta: Float) {
        hunter.chaseSeconds += delta
        val range = hunter.position.dst(quarry.position)
        if (range < hunter.chaseBestRange - Encounters.CHASE_PROGRESS_MARGIN) {
            hunter.chaseBestRange = range
            hunter.chaseStalledFor = 0f
        } else {
            hunter.chaseStalledFor += delta
        }

        // How long is long enough is a matter of who is after her.
        val temper = temperOf(hunter)
        val hopeless = hunter.chaseStalledFor >= Encounters.CHASE_STALL_SECONDS * temper.patience
        val overdue = hunter.chaseSeconds >= temper.chaseSeconds
        if (raids.active?.takeIf { it.besieged != null }?.holds(hunter) == true) {
            // Back to her post, or to the next of them, and no resting on the way.
            if (hopeless && hunter.role == AiShipRole.PIRATE || !worthChasing(hunter, quarry) || raids.isTooFarOut(hunter, quarry)) breakOffChase(hunter, rest = false)
        } else if (hopeless || overdue || !worthChasing(hunter, quarry)) {
            breakOffChase(hunter, rest = true)
        }
        if (hunter.quarry == null) return

        hunter.repathCooldown -= delta
        if (hunter.repathCooldown > 0f) return
        val route = routeTo(hunter.position, quarry.position.cpy())
        // The clock restarts on a course actually laid, not on the attempt. Otherwise a chase
        // refused for want of allowance sits on stale aim for the full interval anyway.
        if (route.isNullOrEmpty()) return
        hunter.repathCooldown = if (range < Encounters.CHASE_CLOSE_RANGE) {
            Encounters.CHASE_CLOSE_REPATH_SECONDS
        } else {
            Encounters.CHASE_REPATH_SECONDS
        }
        hunter.path = route
        hunter.pathIndex = 0
    }

    /**
     * The last few lengths of a chase, sailed straight at the quarry.
     *
     * A chase course ends on the quarry, and [Pilot] counts a waypoint as reached once it lies
     * inside the hull's turning circle - which for a Galleon, and for a Brigantine after a ship
     * under way, is wider than [Encounters.CONTACT_RADIUS]. Such a hunter used to fetch up a
     * hull's length short of its prize, take every fresh course as already sailed, and lie there
     * until [pressChase] gave the chase up as hopeless (REVIEW.md, finding 30). So once the
     * course is spent and the quarry is within [Encounters.CHASE_CLOSE_RANGE], the hunter steers
     * at it the way [updatePursuit] steers at the player; a hull slows as it comes round, so
     * even a Galleon turns inside contact range. Returns true when that used the ship's turn.
     */
    private fun closeWithQuarry(ship: AiShip, delta: Float): Boolean {
        val quarry = ship.quarry ?: return false
        if (ship.pathIndex < ship.path.size) return false
        val dx = quarry.position.x - ship.position.x
        val dy = quarry.position.y - ship.position.y
        val close = Encounters.CHASE_CLOSE_RANGE
        if (dx * dx + dy * dy >= close * close) return false
        return steer(ship, dx, dy, delta)
    }

    private fun beginChase(hunter: AiShip, quarry: AiShip) {
        hunter.quarry = quarry
        hunter.chaseSeconds = 0f
        hunter.chaseStalledFor = 0f
        hunter.chaseBestRange = hunter.position.dst(quarry.position)
        hunter.repathCooldown = 0f
    }

    /**
     * Which leg of its cruise a pirate is on.
     *
     * Out to a cruising ground, work it for a while, go home - and only the middle leg hunts
     * shipping. This is what puts pirates on the trade routes instead of in a permanent brawl
     * outside their own lair: a pirate that stops for every sail it passes on the way out never
     * gets anywhere, which is exactly what the world looked like.
     *
     * The ground itself is chosen by how busy the water is, not by how near home it is, so the
     * fleet spreads across the whole map rather than orbiting one corner of it.
     */
    private fun updateVoyage(ship: AiShip, delta: Float) {
        if (ship.role != AiShipRole.PIRATE) return
        when (ship.voyage) {
            PirateVoyage.TRANSIT -> {
                val ground = ship.cruisingGround ?: pickCruisingGround().also { ship.cruisingGround = it }
                if (ground != null && ship.position.dst(ground) < CRUISING_GROUND_RADIUS) {
                    ship.voyage = PirateVoyage.CRUISING
                    ship.cruiseSecondsLeft = GameRandom.nextFloat(CRUISE_MIN_SECONDS, CRUISE_MAX_SECONDS)
                    ship.anchor = ground.cpy()
                }
            }
            PirateVoyage.CRUISING -> {
                ship.cruiseSecondsLeft -= delta
                if (ship.cruiseSecondsLeft <= 0f) {
                    ship.voyage = PirateVoyage.HOMEBOUND
                    ship.anchor = PirateSea.lair.cpy()
                    breakOffChase(ship, rest = false)
                    ship.path = emptyList()
                    ship.pathIndex = 0
                }
            }
            PirateVoyage.HOMEBOUND -> {
                // Not before she has been put right. She rides at anchor there until then.
                if (ship.position.dst(PirateSea.lair) < PirateSea.LAIR_RADIUS && ship.currentHull >= ship.maxHull * MENDED) {
                    ship.voyage = PirateVoyage.TRANSIT
                    ship.laden = false // the takings are ashore
                    ship.cruisingGround = pickCruisingGround()
                    ship.path = emptyList()
                    ship.pathIndex = 0
                }
            }
        }
    }

    /** A chase is over once the quarry has left the world, reached safe water, or simply drawn
     *  far enough ahead - with some slack past sighting range, or a target drifting one unit too
     *  far would end the pursuit and immediately restart it. */
    private fun worthChasing(hunter: AiShip, quarry: AiShip): Boolean =
        aiShips.any { it === quarry } &&
            !isSafe(quarry) &&
            // A besieger's way to a neighbour in need may lead through the harbour. She does not fire from there.
            (!isSafe(hunter) || raids.isBesieger(hunter)) &&
            fights.hasRoomOn(quarry) &&
            hunter.position.dst(quarry.position) < Encounters.SIGHT_RADIUS * Encounters.GIVE_UP_MULTIPLIER

    /**
     * Looking around, sizing up the nearest thing worth attacking, and deciding whether to try.
     * The decision is a roll against [Encounters.odds] rather than a threshold: a rule like
     * "attack anything weaker" makes every meeting on the map a foregone conclusion, whereas
     * sliding odds leave a heavy pirate usually willing to take on a patrol and a light one
     * occasionally reckless.
     *
     * Harbours are safe water for everyone, hunter and hunted alike.
     */
    private fun pickQuarry(hunter: AiShip): AiShip? {
        if (isNearAnyPort(hunter.position)) return null
        // A ship that has just given up a chase leaves everything alone for a while. This was
        // never consulted before, so a hunter could drop one target and seize the next two and a
        // half seconds later - which is no give-up at all.
        if (hunter.giveUpCooldown > 0f) return null
        // Nor does one that is getting out of the player's way, or has a hole in her.
        if (runsFromPlayer(hunter) || hasHadEnough(hunter)) return null
        // A pirate on a raid has come for cargo, and does not go looking for a fight with the navy.
        val afterCargoOnly = hunter.role == AiShipRole.PIRATE && raids.active?.holds(hunter) == true
        val candidate = aiShips
            .filter {
                it !== hunter &&
                    Encounters.isHostile(hunter.role, it.role) &&
                    !(afterCargoOnly && it.role != AiShipRole.TRADE) &&
                    // Merchantmen are only fair game to a pirate actually on station. Navies and
                    // pirates, though, take notice of each other on any leg of any voyage.
                    (it.role != AiShipRole.TRADE || Encounters.huntsShipping(hunter.role, hunter.voyage)) &&
                    it.position.dst(hunter.position) < Encounters.SIGHT_RADIUS &&
                    !isNearAnyPort(it.position) &&
                    fights.hasRoomOn(it)
            }
            .minByOrNull { it.position.dst(hunter.position) } ?: return null
        val odds = oddsWithCompany(hunter, candidate, temperOf(hunter))
        // One may be reckless enough to go for a stouter ship. Nobody goes alone for a whole band.
        if (odds < Encounters.AVOID_ODDS && strengthInCompany(candidate) > Encounters.strength(candidate)) return null
        return if (GameRandom.nextFloat(0f, 1f) < odds) candidate else null
    }

    /**
     * What this ship, in its role, considers dangerous enough to plan a course around.
     *
     * A merchantman runs from any pirate - it has cargo to lose and no business trading shots. A
     * pirate weighs it up instead: a heavy one will stand and fight a patrol (that decision is
     * [pickQuarry]'s), but one plainly outgunned gets out of the way. So does a warship: clearing the sea
     * lanes is the job, and it is not done by a ship that is sunk. And both give each other room when they
     * are not looking for a fight - see [wouldRatherNotMeet].
     */
    private fun threatTo(ship: AiShip): AiShip? {
        // Those sent to relieve a town have come for just this.
        if (ship.role == AiShipRole.MILITARY && raids.active?.holds(ship) == true) return null
        return aiShips.firstOrNull {
            it.position.dst(ship.position) < LOOKOUT_RADIUS && when (ship.role) {
                AiShipRole.TRADE -> it.role == AiShipRole.PIRATE
                AiShipRole.PIRATE -> it.role == AiShipRole.MILITARY && wouldRatherNotMeet(ship, it)
                AiShipRole.MILITARY -> it.role == AiShipRole.PIRATE && wouldRatherNotMeet(ship, it)
            }
        }
    }

    /** With a hole in her, or a hold full of plunder, or just out of a chase or a fight, a ship keeps out of
     *  an enemy's way. So does one that is plainly the weaker. */
    private fun wouldRatherNotMeet(ship: AiShip, enemy: AiShip): Boolean =
        hasHadEnough(ship) || ship.laden || ship.giveUpCooldown > 0f || ship.attackCooldown > 0f ||
            oddsWithCompany(ship, enemy, ship.temper) < Encounters.AVOID_ODDS

    /** How [ship] rates her chances against [enemy], counting whoever would come to the aid of either: one
     *  warship does not take on five pirates in line, nor one pirate a squadron. */
    private fun oddsWithCompany(ship: AiShip, enemy: AiShip, temper: Temper): Float =
        Encounters.odds(strengthInCompany(ship), strengthInCompany(enemy), ship.role, temper)

    private fun strengthInCompany(ship: AiShip): Float {
        if (ship.role == AiShipRole.TRADE) return Encounters.strength(ship)
        return aiShips.sumOf { other ->
            // Pirates stand by pirates, and warships by those of their own flag.
            val with = other === ship || other.role == ship.role && other.faction == ship.faction && !hasHadEnough(other) &&
                other.position.dst(ship.position) < COMPANY_RADIUS
            (if (with) Encounters.strength(other) else 0f).toDouble()
        }.toFloat()
    }

    /**
     * A merchantman with a lookout: sighting a pirate, it changes its plans rather than its
     * physics. If a harbour is nearer than the pirate it runs for it and waits there; otherwise it
     * lays a new course around the threat. Whether that works is then purely a question of the two
     * ships' speeds - a fast pirate runs it down, a slow one never closes.
     *
     * This is the same rule captains already follow (see evadeIfNeeded), now given to NPC traders,
     * so every ship in the world reacts to danger the same way and only the player's hand on the
     * tiller differs. It replaces a version that simply shoved the ship away from the pirate each
     * frame, which fought with its own route (a step back, a step forward, minutes of twitching in
     * place) and, worse, granted a speed bonus out of nowhere.
     */
    private fun avoidThreatIfNeeded(ship: AiShip, delta: Float) {
        // Already committed to running something down, or to running away: a ship cannot be
        // closing in, fleeing and idly re-routing all at once. Flight outranks a lookout's
        // sighting, because it is the same sighting acted on more seriously.
        if (ship.quarry != null || ship.fleeingFrom != null) return
        ship.threatCheckCooldown -= delta
        if (ship.threatCheckCooldown > 0f) return
        ship.threatCheckCooldown = THREAT_CHECK_INTERVAL

        val threat = threatTo(ship)
        if (threat == null) {
            ship.avoidedThreat = null
            return
        }
        // Already reacted to this one; re-laying the same course every couple of seconds would
        // just burn pathfinding and make the ship dither. But a course that leads right up to her after
        // all, since she has not stayed where she was either, is no good any more.
        if (ship.avoidedThreat === threat && !isAhead(ship, threat.position, TOO_CLOSE)) return
        ship.avoidedThreat = threat
        if (isNearAnyPort(ship.position)) return

        // A harbour is no place for a pirate to run to.
        val refuge = if (ship.role == AiShipRole.PIRATE) pirateBerth()
            else shelters().minByOrNull { it.approachPoint.dst(ship.position) }?.approachPoint ?: return
        val runForIt = ship.role != AiShipRole.PIRATE && refuge.dst(ship.position) < threat.position.dst(ship.position)
        val destination = if (runForIt) refuge else ship.path.lastOrNull() ?: refuge

        val route = routeAvoiding(ship.position, destination, threat.position, THREAT_AVOID_RADIUS)
        if (!route.isNullOrEmpty()) {
            ship.path = route
            ship.pathIndex = 0
        }
    }

    /** Whether [at] is within [range] of [ship] and she is heading for it, more or less. */
    private fun isAhead(ship: AiShip, at: Vector2, range: Float): Boolean {
        if (ship.position.dst(at) >= range) return false
        val bearing = MathUtils.atan2(at.y - ship.position.y, at.x - ship.position.x) * MathUtils.radDeg
        return kotlin.math.abs(Helm.shortestTurn(ship.headingDeg, bearing)) < 80f
    }

    private fun abandonPursuit(ship: AiShip) {
        if (!ship.isPursuing) return
        ship.isPursuing = false
        ship.pursuingCaptain = null
        ship.pursuitSeconds = 0f
        // Her course led to them. She asks for one of her own next.
        ship.path = emptyList()
        ship.pathIndex = 0
    }

    /**
     * Keeps AI ships from stacking into a single flickering pile. Nothing stopped several
     * pursuers converging on the same target from ending up at the same coordinates, drawn on
     * top of each other and jittering as each corrected toward the same point.
     *
     * This is ordinary local separation steering, the same trick flocking AI has used for
     * decades: no collision solver and no reservations, each ship simply drifts away from
     * whatever is too close. Cheap enough to run brute force - a few dozen hulls is a couple of
     * thousand pair checks a frame - and the push is only applied where it lands on water, so
     * crowding can never shove a ship onto a beach.
     */
    private fun separateAiShips(delta: Float) {
        val pushX = FloatArray(aiShips.size)
        val pushY = FloatArray(aiShips.size)
        for (i in aiShips.indices) {
            for (j in i + 1 until aiShips.size) {
                val a = aiShips[i]
                val b = aiShips[j]
                var dx = b.position.x - a.position.x
                var dy = b.position.y - a.position.y
                val distanceSq = dx * dx + dy * dy
                if (distanceSq >= SHIP_SEPARATION_RADIUS * SHIP_SEPARATION_RADIUS) continue
                // An attacker and its target are exempt. Contact range is *inside* the separation
                // radius, so without this the very rule that stops hulls sharing a pixel would
                // hold every chase permanently a ship's length short of a fight.
                // The same goes for ships in a fight, who keep the range they like by themselves.
                if (a.quarry === b || b.quarry === a || fights.areFoes(a, b)) continue

                var distance = kotlin.math.sqrt(distanceSq)
                if (distance < 0.01f) {
                    // Exactly coincident: pick a deterministic direction from their identities so
                    // the pair does not sit vibrating on a random axis every frame.
                    val angle = ((i * 37 + j * 17) % 360).toFloat() * MathUtils.degRad
                    dx = MathUtils.cos(angle)
                    dy = MathUtils.sin(angle)
                    distance = 1f
                }
                val overlap = (SHIP_SEPARATION_RADIUS - distance) / SHIP_SEPARATION_RADIUS
                val push = overlap * SHIP_SEPARATION_STRENGTH * delta
                val nx = dx / distance * push
                val ny = dy / distance * push
                // Gathered rather than applied on the spot: with several neighbours the pushes
                // used to add up unchecked, and the sum could exceed the ship's own speed.
                // A ship on its final approach is exempt. Separation keeps ships a full sprite
                // apart, which is more than twice the distance at which arriving counts - so
                // without this, two ships heading for the same harbour shove each other out of
                // arrival range and mill about outside it forever. Crowding is cosmetic;
                // arriving is not, so arriving wins.
                // And one that lies at her post or at anchor is not shoved off it by one that sails past.
                val aMoves = isUnderWay(a)
                val bMoves = isUnderWay(b)
                if (!isDocking(a) && (aMoves || !bMoves)) { pushX[i] -= nx; pushY[i] -= ny }
                if (!isDocking(b) && (bMoves || !aMoves)) { pushX[j] += nx; pushY[j] += ny }
            }
        }

        for (index in aiShips.indices) {
            val ship = aiShips[index]
            var dx = pushX[index]
            var dy = pushY[index]
            if (dx == 0f && dy == 0f) continue
            // However crowded it is, a ship is never displaced faster than it can sail: crowding
            // is cosmetic, steering is not.
            val limit = ship.speed * SEPARATION_SPEED_FRACTION * delta
            val magnitude = kotlin.math.sqrt(dx * dx + dy * dy)
            if (magnitude > limit) {
                dx = dx / magnitude * limit
                dy = dy / magnitude * limit
            }
            nudgeIfWater(ship, dx, dy)
        }
    }

    /** Whether [ship] is under way, or has somebody to attend to: not lying at a post or at anchor. */
    private fun isUnderWay(ship: AiShip): Boolean =
        ship.lyingFor <= 0f && (ship.pathIndex < ship.path.size || ship.quarry != null || ship.isPursuing) || fights.holds(ship)

    /**
     * Keeps [ship] clear of whoever lies in her way, or is about to cross it: she sees it coming some seconds
     * ahead and bears away a little, two that meet head on each to the same hand, and one that lies at anchor
     * is gone round. Ships used to sail on until they touched, and then shove each other aside like so much
     * furniture. Answers whether that was her turn. Where there is no room for it she keeps to her course.
     */
    private fun bearsAway(ship: AiShip, delta: Float): Boolean {
        // Nor for ever: if it does not get her on, she holds her course and trusts to luck.
        if (isDocking(ship) || ship.stalledFor > BEARS_AWAY_SECONDS) return false
        val next = ship.path.getOrNull(ship.pathIndex) ?: return false
        // In a strait there is no going round anybody, and whoever is lining up for one had better hold her line.
        if (worldMap.clearanceCellsAt(ship.position.x, ship.position.y) < BEARS_AWAY_CLEARANCE ||
            worldMap.clearanceCellsAt(next.x, next.y) < BEARS_AWAY_CLEARANCE) return false
        val vx = MathUtils.cosDeg(ship.headingDeg) * ship.speed
        val vy = MathUtils.sinDeg(ship.headingDeg) * ship.speed
        var turn = 0f
        for (other in aiShips) {
            val dx = other.position.x - ship.position.x
            val dy = other.position.y - ship.position.y
            if (other === ship || dx * dx + dy * dy > CLEAR_AHEAD * CLEAR_AHEAD) continue
            if (ship.quarry === other || other.quarry === ship) continue
            val pace = if (isUnderWay(other)) other.speed else 0f
            val rx = vx - MathUtils.cosDeg(other.headingDeg) * pace
            val ry = vy - MathUtils.sinDeg(other.headingDeg) * pace
            val closing = dx * rx + dy * ry
            val pace2 = rx * rx + ry * ry
            if (closing <= 0f || closing > pace2 * LOOKS_AHEAD_SECONDS) continue // drawing apart, or far from it yet
            // Where the other will be from her when they are nearest.
            val mx = dx - rx * closing / pace2
            val my = dy - ry * closing / pace2
            val miss = kotlin.math.sqrt(mx * mx + my * my)
            if (miss >= SHIP_SEPARATION_RADIUS) continue
            val hand = if (vx * my - vy * mx < 0f) 1f else -1f
            val bears = hand * BEARS_AWAY_DEGREES * (1f - miss / SHIP_SEPARATION_RADIUS)
            if (kotlin.math.abs(bears) > kotlin.math.abs(turn)) turn = bears
        }
        if (turn == 0f) return false
        val course = Vector2(next).sub(ship.position).rotateDeg(turn).nor()
        // Not on to a shore, nor to where a headland would come between her and the next turn of her course.
        val aside = Vector2(course).scl(SHIP_SEPARATION_RADIUS).add(ship.position)
        if (!worldMap.isWater(aside.x, aside.y) || !worldMap.openRun(aside, next, inshore = true)) return false
        // And not in among the pirates off a town.
        if (raids.active?.let { it.besieged != null && it.contains(aside) && !it.contains(ship.position) } == true) return false
        ship.stalledFor += delta
        return steer(ship, course.x, course.y, delta)
    }

    /**
     * True while a ship is on the last stretch to its *destination*, where being nudged aside
     * would cost it the arrival - see separateAiShips.
     *
     * This used to ask about the current waypoint instead, which quietly switched separation off
     * for nearly the whole map: a route is laid on a 10-unit pathfinding grid, so the next
     * waypoint is essentially always inside the exemption distance, and almost every moving ship
     * counted as "docking" every frame. That is why hulls sailed straight through one another.
     * Only the end of the route earns the exemption.
     */
    private fun isDocking(ship: AiShip): Boolean {
        val destination = ship.path.lastOrNull() ?: return false
        return destination.dst(ship.position) < AI_SHIP_ARRIVE_THRESHOLD * DOCKING_APPROACH_MULTIPLIER
    }

    /**
     * Points the ship a little further towards [dirX], [dirY] and moves it along the heading it
     * actually has - not the heading it would like to have.
     *
     * Every AI ship moves through here, which is the whole point. Heading used to be assigned
     * outright at four separate call sites, so a course change of any size happened within a
     * single frame: ships appeared to stop dead, pivot on the spot and set off again, and a line
     * of ships rounding a headland snapped round one after another. Coming about at the hull's
     * own rate is what makes a change of course read as sailing.
     *
     * Returns false when there is no water ahead, leaving the caller to decide what to do about
     * it - a turn can carry a ship wide of where it meant to go, and the sea does not owe anyone
     * the room to finish one.
     */
    private fun steer(ship: AiShip, dirX: Float, dirY: Float, delta: Float): Boolean =
        Pilot.steer(ship, dirX, dirY, delta, worldMap::isWater)

    /** Moves the ship if the destination is sea; reports whether it did. */
    private fun nudgeIfWater(ship: AiShip, dx: Float, dy: Float): Boolean {
        val x = ship.position.x + dx
        val y = ship.position.y + dy
        if (!worldMap.isWater(x, y)) return false
        ship.position.set(x, y)
        return true
    }

    /** Whether [ship] is a pirate with the player in sight and no stomach for a fight with them: too light for
     *  one, or too badly hurt. Nobody is afraid of the ship's boat. */
    internal fun runsFromPlayer(ship: AiShip): Boolean =
        ship.role == AiShipRole.PIRATE && !playerInPort && !raids.isBesieger(ship) &&
            (ship.tier < shipTier(player.ship) || hasHadEnough(ship) && player.ship.attackable) &&
            shipPosition.dst(ship.position) < PIRATE_FLEE_AWARENESS_RADIUS

    /**
     * An outmatched pirate getting out of the player's way.
     *
     * It used to steer straight away from the player and nowhere else, and near a coast straight
     * away is soon the beach. There it lay for as long as the player stayed about: with a Galleon
     * waiting off each harbour in turn, pirates running from it spent four fifths of the time
     * aground in all but name. So it is a course like any other in this game, laid by the
     * pathfinder round the player to open water further off, and then held - the same thing
     * [updateFlight] does for a merchantman. No faster than she sails: fright lends no speed.
     *
     * One that has no way out but past the player goes about its business instead, and asks again a
     * little later. [AiShip.fleeCommitment] below zero is that wait.
     */
    private fun keepClearOfPlayer(ship: AiShip, delta: Float) {
        breakOffChase(ship, rest = false)
        abandonPursuit(ship)
        if (ship.fleeCommitment < 0f) {
            ship.fleeCommitment = (ship.fleeCommitment + delta).coerceAtMost(0f)
            return
        }
        ship.fleeCommitment = (ship.fleeCommitment - delta).coerceAtLeast(0f)
        val next = ship.path.getOrNull(ship.pathIndex)
        // A course that has come to lead past the player is no longer one away from them. Not
        // asked in the first moments: to get round a headland a ship may have to close a little.
        val settled = ship.fleeCommitment > Encounters.FLIGHT_COMMITMENT_SECONDS - FLIGHT_RECONSIDER_SECONDS
        val leadsBack = next != null && leadsPast(ship.position, next, shipPosition)
        if (next != null && ship.fleeCommitment > 0f && (settled || !leadsBack)) return
        val course = courseClearOf(ship, shipPosition)
        if (course == null) {
            // Every bearing tried and none any good; or there is more to try, next tick.
            if (ship.flightBearing >= FLIGHT_BEARINGS.size) {
                ship.flightBearing = 0
                ship.fleeCommitment = -FLIGHT_RETRY_SECONDS
            }
            return
        }
        ship.flightBearing = 0
        ship.path = course
        ship.pathIndex = 0
        ship.destination = course.last().cpy()
        ship.fleeCommitment = Encounters.FLIGHT_COMMITMENT_SECONDS
        ship.routeRelays++
    }

    /**
     * A course for [ship] to water well clear of [threat], as nearly straight away from it as the
     * land allows, and not past it.
     *
     * Null means none yet: a course is the dearest thing in a frame and one ship may not have them
     * all, so only [FLIGHT_COURSES_PER_TICK] are asked for at a time and [AiShip.flightBearing] keeps
     * the place. It has run off the end of the bearings when there is no such course at all.
     */
    private fun courseClearOf(ship: AiShip, threat: Vector2): List<Vector2>? {
        val range = ship.position.dst(threat)
        val away = MathUtils.atan2(ship.position.y - threat.y, ship.position.x - threat.x) * MathUtils.radDeg
        var asked = 0
        while (ship.flightBearing < FLIGHT_BEARINGS.size) {
            val mark = Vector2(FLIGHT_CLEARANCE, 0f).rotateDeg(away + FLIGHT_BEARINGS[ship.flightBearing]).add(threat)
            val refuge = mark.takeIf(::clearOfTheEdge)?.let { worldMap.findNearestWater(it.x, it.y, FLIGHT_WATER_SEARCH_CELLS) }
            if (refuge != null && refuge.dst(threat) >= range + AI_SHIP_ARRIVE_THRESHOLD * 2) {
                if (routeBudget <= 0 || asked >= FLIGHT_COURSES_PER_TICK) return null
                asked++
                val course = routeAvoiding(ship.position, refuge, threat, THREAT_AVOID_RADIUS)
                var from = ship.position
                val clear = !course.isNullOrEmpty() && course.none { next -> leadsPast(from, next, threat, range).also { from = next } }
                if (clear) return course
            }
            ship.flightBearing++
        }
        return null
    }

    private fun clearOfTheEdge(point: Vector2): Boolean =
        point.x in FLIGHT_EDGE_BERTH..MapProjection.MAP_WIDTH - FLIGHT_EDGE_BERTH &&
            point.y in FLIGHT_EDGE_BERTH..MapProjection.MAP_HEIGHT - FLIGHT_EDGE_BERTH

    /** Whether the way from [from] to [to] comes a good deal nearer to [threat] than [range], which
     *  is how near one is to begin with. */
    private fun leadsPast(from: Vector2, to: Vector2, threat: Vector2, range: Float = from.dst(threat)): Boolean =
        Intersector.distanceSegmentPoint(from, to, threat) < range * FLIGHT_NO_NEARER

    /**
     * A hull that could not move at all this tick.
     *
     * It used to call retargetAiShip, which picks a *new* destination - so one blocked frame was
     * enough to make a trader abandon the port it was bound for, and a warship flip its leg from
     * outward to homeward and back again (the leg turns over on every destination chosen). A
     * blocked ship has not changed its mind about where it is going; it only needs a different
     * way there. Re-lay the course to the same place, and only pick somewhere new if there is
     * genuinely no route to the old one.
     *
     * Rationed by [AiShip.retargetCooldown], because being blocked is a per-frame condition and
     * laying a course is the most expensive thing this game does.
     */
    private fun breakFree(ship: AiShip) {
        if (ship.retargetCooldown > 0f) return
        ship.retargetCooldown = RETARGET_RETRY_SECONDS
        if (!relayRoute(ship)) retargetAiShip(ship)
    }

    /** Lays a fresh course to where this ship was already bound. Reports whether it got one. */
    private fun relayRoute(ship: AiShip): Boolean {
        val destination = ship.destination ?: return false
        if (destination.dst(ship.position) <= AI_SHIP_ARRIVE_THRESHOLD) return false
        val route = routeTo(ship.position, destination.cpy())
        if (route.isNullOrEmpty()) return false
        ship.path = route
        ship.pathIndex = 0
        ship.routeRelays++
        return true
    }

    /** How long [ship] waits before it'll try [targetTier] again after failing to catch it this
     *  time (see finishCombat's FLED branch and updateFleetEncounters) - the persistence half of
     *  the threat model, isHostile above being the "does it attack at all" half. A military ship
     *  is relentless exactly when it's already hostile (reputation this low means it's actively
     *  hunting the player, not giving up after one miss); a pirate has no reputation stat, so it
     *  reuses how badly it outguns the target instead - a lopsided tier advantage means it has
     *  little to lose trying again immediately, a fairer fight means it backs off like any other
     *  cautious ship. */
    fun giveUpCooldownFor(ship: AiShip, targetTier: Int): Float {
        val relentless = when (ship.role) {
            AiShipRole.PIRATE -> ship.tier - targetTier >= PIRATE_RELENTLESS_TIER_GAP
            // Only an outright hostile navy keeps coming back. One that merely dislikes the
            // player (OPPORTUNISTIC) takes its shot and then lets go like any cautious ship.
            AiShipRole.MILITARY -> ship.faction?.let {
                militaryStance(player.reputation[it] ?: 0) == MilitaryStance.HUNTS
            } ?: false
            AiShipRole.TRADE -> false
        }
        return if (relentless) GIVE_UP_COOLDOWN_RELENTLESS else GIVE_UP_COOLDOWN_CAUTIOUS
    }

    fun checkAiEncounters() {
        // The ship's boat (see ShipTypes.LONGBOAT) cannot fight - 0 damage is just a stalemate
        // or a guaranteed loss - so nothing ever engages it; it only exists to limp to a port.
        if (!player.ship.attackable) return
        // In harbour water nobody meets anybody - unless the player goes after one of those who are fighting for the town.
        if (isNearAnyPort(shipPosition) && huntedShip?.let(raids::isInTheThick) != true) return
        val myTier = shipTier(player.ship)
        for (ship in aiShips) {
            if (ship !== huntedShip && (fights.of(ship) != null || raids.isInTheThick(ship))) continue // has her hands full
            val engaging = (isHostile(ship, myTier) && ship.giveUpCooldown <= 0f) || ship === huntedShip
            if (!engaging) continue
            val asks = ship !== huntedShip && asksFirst(ship, myTier)
            if (shipPosition.dst(ship.position) < if (asks) GUN_RANGE else AI_SHIP_ENGAGE_RADIUS) {
                // M11: a ship that hunted the player down (or that the player deliberately went
                // after) attacks outright - no free preview. One stumbled into by chance offers a
                // real choice instead (see showEncounterChoice) - the whole point of the pursuit
                // mechanic is that being caught unaware feels different from a fair sighting.
                // And so does a pirate who thinks twice, see below.
                if (!asks && ship.isPursuing || ship === huntedShip) {
                    startAiCombat(ship)
                } else {
                    pendingEncounter = ship
                    events.offerEncounter(ship)
                }
                return
            }
        }
    }

    /** Whether [ship] comes up with the player, lies there and leaves it to them: a cautious pirate would
     *  as soon not find out who is the better of two that are of a size. */
    private fun asksFirst(ship: AiShip, playerTier: Int): Boolean =
        ship.role == AiShipRole.PIRATE && ship.tier == playerTier && temperOf(ship).isCautious

    /** The merchantman [pirate] is fighting, or has nearly run down. */
    private fun preyOf(pirate: AiShip): AiShip? {
        if (pirate.role != AiShipRole.PIRATE) return null
        val prey = (fights.of(pirate)?.foe as? ShipFighter)?.ship ?: pirate.quarry
        return prey?.takeIf { it.role == AiShipRole.TRADE }
    }

    /** The world's half of a fight with the player: the ship leaves whatever fight she was in, as battered
     *  as she is, stops chasing anyone else, becomes the target, and any hunt the player had on is over.
     *  The game then opens the battle ([WorldEvents.startCombat]) - the mode, the music and the screen
     *  are its business. */
    fun startAiCombat(ship: AiShip) {
        pendingEncounter = null
        // "Fight" can be pressed after a captain has sunk the ship (finding 7).
        if (aiShips.none { it === ship }) return
        rescued = preyOf(ship)?.faction
        fights.withdraw(ship)
        breakOffChase(ship, rest = false)
        abandonPursuit(ship)
        currentAiTarget = ship
        huntedShip = null
        events.startCombat(ship)
    }

    /** "Sail On" in the encounter choice (see checkAiEncounters): costs nothing but the same
     *  give-up cooldown a failed catch would (see giveUpCooldownFor) - the ship just moves on like
     *  it would after any other miss. */
    fun declineEncounter(ship: AiShip) {
        pendingEncounter = null
        ship.giveUpCooldown = giveUpCooldownFor(ship, shipTier(player.ship))
    }

    /** The world's half of the end of a fight with the player: standing, the prize ship, the
     *  player's losses and the enemy's cooldown. The game then puts the sea back on screen. */
    fun finishCombat(outcome: CombatOutcome) {
        val target = currentAiTarget
        when (outcome) {
            CombatOutcome.VICTORY -> if (target != null) {
                // The prize was already paid out by CombatState when the enemy sank (it is the
                // same target.goldReward); adding it again here would double every victory.
                target.faction?.let { faction ->
                    val loss = if (target.role == AiShipRole.MILITARY) REP_LOSS_MILITARY else REP_LOSS_TRADE
                    player.adjustReputation(faction, loss)
                }
                rescued?.let { player.adjustReputation(it, REP_FOR_RESCUE) }
                val thanks = setOfNotNull(raids.thanksFor(target), rescued).joinToString(" and ") { it.displayName }
                val fame = if (target.isFamous) " There is a price on that name, and it is yours." else ""
                events.toast(
                    "Victory! You sank ${target.introduced}, and claimed ${target.goldReward}g.$fame" +
                        if (thanks.isEmpty()) "" else " $thanks will not forget it.",
                    ToastIcon.Coin
                )
                sinkShip(target, PLAYER_AS_VICTOR)
            }
            CombatOutcome.DEFEAT -> {
                // Losing a fight is total: the hull, every unit of cargo and every coin aboard
                // are gone (anything already tucked away in a port warehouse is untouched), and
                // what is left is ShipTypes.LONGBOAT - no hold, no guns, just enough to reach a
                // harbour. Full hull on the boat, so that "reach a harbour" is always possible.
                player.castAdrift()
                // They have what they came for and they leave. Without this the victor is still
                // carrying its orders to hunt the player down, and spends the next minute circling
                // the boat it just emptied.
                if (target != null) {
                    abandonPursuit(target)
                    target.giveUpCooldown = GIVE_UP_COOLDOWN_CAUTIOUS
                    if (hasHadEnough(target)) limpHome(target, null)
                }
                events.toast(
                    "Defeated! They take your ship, your cargo and every coin aboard, and leave " +
                        "you adrift in the ship's boat. It has no hold and no guns - make harbour, " +
                        "and start again.",
                    ToastIcon.Castaway
                )
            }
            CombatOutcome.FLED -> if (target != null) {
                target.giveUpCooldown = giveUpCooldownFor(target, shipTier(player.ship))
                if (hasHadEnough(target)) limpHome(target, null)
                slipAwayFrom(target)
            }
            CombatOutcome.ONGOING -> {}
        }
        currentAiTarget = null
        rescued = null
    }

    /** Ticks every hired captain's route (see FleetSimulation), at sea and in port alike. Routine
     *  arrivals (a trade went fine) deliberately do NOT pop a toast - only a genuine loss does (see
     *  updateFleetEncounters). A toast stops the whole world, and a captain finishing a leg roughly
     *  every several real minutes would otherwise repeatedly interrupt play just to report a routine
     *  trade - the whole point of delegating is not having to watch it closely; the result is always
     *  visible next time the player checks the Tavern screen. */
    fun updateFleet() {
        FleetSimulation.update(
            player = player,
            currentGameMinutes = GameClock.totalGameMinutes,
            distanceBetween = ::fleetSeaDistance,
            holdsUp = raids::holdsUp
        )
    }

    /** Whether a fleet captain runs into real trouble - NOT an abstract per-leg dice roll, an
     *  actual proximity check against the same aiShips the player themselves can run into, using
     *  the same [isHostile] (pirates by relative tier, faction military by reputation). Three
     *  things can happen to an active captain each frame, in order: still sheltering/travelling
     *  to shelter from an earlier scare (see [resumeIfSafe] - nothing else runs for them this
     *  frame); actually caught (a hostile, off-cooldown ship within engage range - see
     *  [resolveFleetCombat], a REAL fight, not a coin flip); or just sailing, in which case
     *  [evadeIfNeeded] gets a chance to notice trouble early and react before it comes to that. */
    fun updateFleetEncounters() {
        // Over a copy: losing a fight removes the captain from player.captains (see
        // resolveFleetCombat), and removing from the list being iterated threw a
        // ConcurrentModificationException the moment a captain was actually lost - a crash that
        // needed a pirate to win before it would show itself.
        // A recalled or lost captain's drawn course goes with them (REVIEW.md, finding 33) - it is
        // also what kept a lost captain's "position" alive for a pirate to chase (finding 32).
        fleetPaths.keys.retainAll { it in player.captains && !it.isIdle }
        for (captain in player.captains.toList()) {
            if (captain.isIdle) continue
            val ownedShip = player.ownedShips.find { it.id == captain.shipId } ?: continue

            if (captain.sheltering) {
                resumeIfSafe(captain, ownedShip)
                continue
            }
            if (captain.shelterPort.isNotEmpty()) continue // still en route to shelter
            if (captain.isInPort(GameClock.totalGameMinutes)) continue

            val pos = fleetShipTransform(captain)?.first ?: continue
            if (isNearAnyPort(pos)) continue

            val tier = shipTier(ownedShip.shipType)
            val caught = aiShips.firstOrNull {
                it !== currentAiTarget && it !== pendingEncounter && fights.of(it) == null &&
                    isHostile(it, tier) && it.giveUpCooldown <= 0f && it.attackCooldown <= 0f && pos.dst(it.position) < GUN_RANGE
            }
            if (caught != null && fights.hasRoomOn(captain)) openFireOn(captain, ownedShip, caught)
            if (fights.of(captain) == null) evadeIfNeeded(captain, ownedShip, pos)
        }
    }

    /** A real fight, by the same rules as every other (see [SeaFights]), and it takes as long as one: the
     *  captain's voyage waits until it is over. What comes of it is in [brokeOff] and [sunkInFight]. */
    private fun openFireOn(captain: Captain, ownedShip: OwnedShip, threat: AiShip) {
        breakOffChase(threat, rest = false)
        abandonPursuit(threat)
        fights.open(threat, captain, ownedShip)
        captain.lastReport = "${captain.name} is fighting ${threat.introduced}."
    }

    /** Proactive evasion (see M11's decision sheet) - a captain who spots trouble early tries to
     *  avoid it "by any means available", the same two tactics a paying-attention player would
     *  use: run for whichever port (any port, not just this route's own two) is closer than the
     *  threat itself is, or, if no port is close enough, steer around the threat the same way the
     *  ship already steers around land (see WorldMap.findPath's avoid param) and keep going.
     *  Reacts once per threat (see FleetPathEntry.avoidedThreat) rather than replanning every
     *  frame - a captain who already committed to a maneuver doesn't un-commit mid-manoeuvre. */
    private fun evadeIfNeeded(captain: Captain, ownedShip: OwnedShip, pos: Vector2) {
        val tier = shipTier(ownedShip.shipType)
        val threat = aiShips.firstOrNull {
            isHostile(it, tier) && it.giveUpCooldown <= 0f && pos.dst(it.position) < PIRATE_FLEE_AWARENESS_RADIUS
        } ?: return
        if (fleetPaths[captain]?.avoidedThreat === threat) return

        val nearestPort = shelters().minByOrNull { it.approachPoint.dst(pos) } ?: return
        val distanceToPort = nearestPort.approachPoint.dst(pos)
        val distanceToThreat = threat.position.dst(pos)

        // No course laid means no manoeuvre: the captain keeps the route, and the threat is not
        // marked as dealt with, so the next look tries again. A two-point straight "path" used to
        // stand in, and the ship was drawn sailing through the land (REVIEW.md, finding 10).
        // Each manoeuvre is a course laid, and courses are rationed per frame: without the ration
        // a manoeuvre that keeps failing searched the sea every frame (REVIEW.md, finding 34).
        if (!spendCourse()) return
        if (distanceToPort < distanceToThreat) {
            if (!runForShelter(captain, ownedShip, pos, nearestPort, threat)) reportNoCourse(captain, threat, nearestPort.port.name)
        } else {
            val dest = if (captain.headingToB) captain.portB else captain.portA
            val destPos = portApproachPos(dest) ?: return
            val detourPath = worldMap.findPath(pos, destPos, threat.position, FLEET_DETOUR_AVOID_RADIUS)
                ?.takeIf { it.isNotEmpty() } ?: return reportNoCourse(captain, threat, dest)
            val legMinutes = GameClock.realSecondsToGameMinutes(pathLength(detourPath) / ownedShip.effectiveSpeed).coerceAtLeast(1f)
            FleetSimulation.redirectCurrentLeg(captain, legMinutes, GameClock.totalGameMinutes)
            val origin = if (captain.headingToB) captain.portA else captain.portB
            fleetPaths[captain] = FleetPathEntry(origin, dest, detourPath, threat)
        }
    }

    /** Sends [captain] from [pos] to wait [threat] out in [haven]; false if there is no course there. */
    private fun runForShelter(captain: Captain, ownedShip: OwnedShip, pos: Vector2, haven: ResolvedPort, threat: AiShip): Boolean {
        val path = worldMap.findPath(pos, haven.approachPoint)?.takeIf { it.isNotEmpty() } ?: return false
        // As long as the way really is: by the straight line, a ship behind a headland made port too soon.
        val way = pos.dst(path.first()) + pathLength(path)
        val legMinutes = GameClock.realSecondsToGameMinutes(way / ownedShip.effectiveSpeed).coerceAtLeast(1f)
        FleetSimulation.departForShelter(captain, haven.port.name, legMinutes, GameClock.totalGameMinutes)
        fleetPaths[captain] = FleetPathEntry("", haven.port.name, path, threat)
        return true
    }

    /** Takes one course from this frame's ration ([routeBudget]); false when none is left. */
    private fun spendCourse(): Boolean {
        if (routeBudget <= 0) return false
        routeBudget--
        return true
    }

    /** Logs, once per captain and threat, that no course away from [threat] could be laid - the
     *  look is repeated every frame, and GameLog is for decisions, not frames. */
    private fun reportNoCourse(captain: Captain, threat: AiShip, toward: String) {
        if (noCourseReported.add(captain to threat)) {
            GameLog.log(GameLog.Category.FLEET, "${captain.name} sighted ${threat.logName} but no course to $toward can be laid")
        }
    }

    /** Checked every frame a captain is waiting at shelter - "safe" means no hostile, off-
     *  cooldown ship is within noticing range of the shelter port itself (broader than just
     *  tracking the one original threat: staying an extra moment costs nothing, ports are already
     *  an absolute safe harbor, so there's no reason to leave into a DIFFERENT danger that
     *  happened to wander close). Once safe, resumes toward wherever the captain was originally
     *  headed and pins a fresh render path from the real shelter position - not the named route
     *  port fleetPath would otherwise assume as the leg's start. */
    private fun resumeIfSafe(captain: Captain, ownedShip: OwnedShip) {
        val shelterPos = portApproachPos(captain.shelterPort) ?: return
        val tier = shipTier(ownedShip.shipType)
        val stillDangerous = aiShips.any {
            isHostile(it, tier) && it.giveUpCooldown <= 0f && it.position.dst(shelterPos) < PIRATE_FLEE_AWARENESS_RADIUS
        }
        // A ship that never leaves the waters off the port used to keep the captain here for the
        // rest of the session; past the limit the captain sails anyway (REVIEW.md, finding 31).
        // The limit runs from arriving here, which is what arrivesAtGameMinutes holds while waiting.
        val waitedLongEnough = GameClock.totalGameMinutes - captain.arrivesAtGameMinutes >= SHELTER_MAX_GAME_MINUTES
        if (stillDangerous && !waitedLongEnough) return

        val dest = if (captain.headingToB) captain.portB else captain.portA
        // Nobody puts out of a town under siege, or for one. A siege has an end of its own.
        if (raids.holdsUp(captain.shelterPort, dest)) return
        val destPos = portApproachPos(dest) ?: return
        val origin = if (captain.headingToB) captain.portA else captain.portB
        if (!spendCourse()) return
        FleetSimulation.resumeFromShelter(player, captain, GameClock.totalGameMinutes, ::fleetSeaDistance)
        val path = worldMap.findPath(shelterPos, destPos)?.takeIf { it.isNotEmpty() } ?: listOf(shelterPos.cpy(), destPos.cpy())
        fleetPaths[captain] = FleetPathEntry(origin, dest, path)
    }

    private fun pathLength(path: List<Vector2>): Float {
        var total = 0f
        for (i in 0 until path.size - 1) total += path[i].dst(path[i + 1])
        return total
    }

    /** Real sea-route distance (world units) between two ports, for FleetSimulation.departFor to
     *  turn into a leg duration via the ship's own speed - see updateFleet/TavernUI wiring. */
    fun fleetSeaDistance(from: String, to: String): Float = pathLength(pathBetweenPorts(from, to))

    // --- the player's ship (review batch 2, step 6) -------------------------------------------

    /** The player leaves port: their ship is one of those at sea again. */
    fun putToSea() {
        playerInPort = false
    }

    /**
     * One frame of the world: hired captains, the player's own ship, the AI ships, the watchdog,
     * meetings with the player, raids, and the weed on the player's hull, in the order
     * they always ran in.
     *
     * All of it or none of it. There used to be a part that ran whenever a game was being played
     * and a part that stopped as soon as anything was open over the chart, so that a captain
     * sailed on through a sea where nothing else moved. Whether the world runs at all is for the
     * game to say, and it says it for the whole of it; the one thing that waits for the player is
     * their own ship, which does nothing at sea while it lies in port.
     *
     * [realDelta] is the frame's wall-clock length, which the watchdog needs for how often to look.
     */
    fun update(worldDelta: Float, realDelta: Float) {
        updateFleet()
        updateFleetEncounters()
        if (!playerInPort) {
            if (huntedShip != null) updateShipHunt(worldDelta) else updateAutopilot(worldDelta)
        }
        updateAiShips(worldDelta)
        // Watched from inside the block that actually moves the world. Run from the render
        // loop instead, it reported every ship at once as "not moving" the moment the world
        // stood still - which is not a stuck ship, it is a paused simulation, and thirty-nine
        // such lines a session is exactly the noise this was built to avoid.
        //
        // Both clocks, and they are not interchangeable: how often to look is a question
        // about the person watching (real seconds), how far a ship should have got is a
        // question about the world (game seconds). Conflating them is what made the stuck
        // check fire every quarter of a second at speed.
        runWatchdog(realDelta, worldDelta)
        if (!playerInPort) checkAiEncounters()
        // Game time, and in step with the ships. On real time the phases of a raid ran twenty
        // times slower than the world around them at 20x speed, which is why the first raid
        // turned up anywhere between three and eight minutes into a session instead of after
        // the minute it is set to.
        raids.update(worldDelta)
        // A hull fouls under way. The ships of the fleet do not foul at their moorings either.
        if (!playerInPort) player.condition.accumulateFouling(worldDelta)
    }

    /**
     * Puts the player's ship where a save left her - or, if that is land by today's chart, on the
     * water nearest to it. The chart is corrected now and then, and a hull ashore is there for
     * good: no course can be laid from land, and the helm does not move her off it either. The
     * ships of the world see to that themselves (see [refloat]).
     */
    fun placePlayer(x: Float, y: Float) {
        shipPosition.set(x, y)
        if (!worldMap.isWater(x, y)) worldMap.findNearestWater(x, y)?.let { shipPosition.set(it) }
    }

    /**
     * The player has got away from a fight with [enemy], and it is to be seen on the water. Their ship used to lie
     * where she was with the enemy's bowsprit over her stern, and the enemy, who had thought better of it,
     * spent the next while getting past her. Now she makes off for some lengths by herself, and goes on from
     * there with the course she had, if any; and the enemy has her rigging to see to first. What she does
     * after that is up to her, as after any fight. The helm is the player's all the while.
     */
    private fun slipAwayFrom(enemy: AiShip) {
        enemy.lyingFor = SLIP_SECONDS
        val away = Vector2(shipPosition).sub(enemy.position)
        if (away.len() < 1f) away.set(MathUtils.cosDeg(shipHeadingDeg), MathUtils.sinDeg(shipHeadingDeg))
        away.nor()
        val bound = path.lastOrNull()?.takeIf { navMode == NavMode.AUTOPILOT && pathIndex < path.size }
        // A course that leads away from her already is as good as any.
        if (bound != null && Vector2(path[pathIndex]).sub(shipPosition).nor().dot(away) > 0.5f) return
        val clear = SLIP_ANGLES.map { Vector2(away).rotateDeg(it).scl(SLIPS_AWAY).add(shipPosition) }
            .firstOrNull { worldMap.openRun(shipPosition, it, inshore = true) } ?: return
        path = listOf(clear) + bound?.let { worldMap.findPath(clear, it) }.orEmpty()
        pathIndex = 0
        navMode = NavMode.AUTOPILOT
        if (bound == null) destinationPort = null
    }

    /** The player at the helm (WASD): any course, hunt or destination is dropped and the ship
     *  makes way the direction held. [moveX]/[moveY] need not be of unit length. */
    fun sailByHand(moveX: Float, moveY: Float, delta: Float) {
        navMode = NavMode.MANUAL
        path = emptyList()
        destinationPort = null
        huntedShip = null
        val len = Vector2(moveX, moveY).len()
        val dirX = moveX / len
        val dirY = moveY / len
        val speed = player.effectiveSpeed
        tryMove(dirX * speed * delta, dirY * speed * delta)
        shipHeadingDeg = MathUtils.atan2(dirY, dirX) * MathUtils.radDeg
    }

    /** The player clicked on [ship]: give chase (see [updateShipHunt]), dropping any course. */
    fun huntShip(ship: AiShip) {
        huntedShip = ship
        huntLostFor = 0f
        huntMark = Float.MAX_VALUE
        navMode = NavMode.MANUAL
        path = emptyList()
        destinationPort = null
    }

    /** Lays the autopilot's course to [destination] - a harbour's approach when [port] is given,
     *  and arriving there makes port. False when no course can be laid; the ship is then left
     *  exactly as it was. */
    fun setCourse(destination: Vector2, port: ResolvedPort?): Boolean {
        val newPath = worldMap.findPath(shipPosition, destination)
        if (newPath.isNullOrEmpty()) return false
        path = newPath
        pathIndex = 0
        navMode = NavMode.AUTOPILOT
        destinationPort = port
        huntedShip = null
        return true
    }

    /** Lays the autopilot's course again if there is no longer water all along it: a save may be older
     *  than the chart it is opened with. */
    fun mendCourse() {
        if (navMode != NavMode.AUTOPILOT || path.isEmpty()) return
        val marks = listOf(shipPosition) + path.drop(pathIndex)
        if (marks.zipWithNext().all { (from, to) -> worldMap.openRun(from, to, inshore = true) }) return
        val port = destinationPort
        val end = port?.approachPoint ?: worldMap.findNearestWater(path.last().x, path.last().y)
        if (end != null && setCourse(end, port)) return
        navMode = NavMode.MANUAL
        path = emptyList()
        destinationPort = null
    }

    /** Making port: the world's half - a passenger bound here is paid off - then the game opens
     *  the port (see [WorldEvents.arrivedAtPort]). */
    fun arriveAtPort(port: ResolvedPort) {
        playerInPort = true
        tavernTalk.calledAt(port.port.name)
        deliverPassenger(port)
        events.arrivedAtPort(port)
    }

    /**
     * Sails the laid course for [delta] seconds' worth of way.
     *
     * Never past a waypoint: the way left over once one is reached goes on toward the next in
     * the same frame. A whole frame's way used to be spent in one straight step - one long frame
     * at speed overshot the waypoint, or ended on land and went nowhere - and the frame that
     * reached a waypoint was spent standing still, so one long frame and several short ones took
     * the ship to different places (REVIEW.md, finding 15).
     */
    fun updateAutopilot(delta: Float) {
        if (navMode != NavMode.AUTOPILOT || path.isEmpty()) return
        if (!sailCourse(player.effectiveSpeed * delta)) return
        navMode = NavMode.MANUAL
        path = emptyList()
        destinationPort?.let { arriveAtPort(it) }
        destinationPort = null
    }

    /** Takes the player's ship [way] units along [path]; true once she has come to the end of it. */
    private fun sailCourse(way: Float): Boolean {
        var left = way
        while (pathIndex < path.size) {
            val mark = path[pathIndex]
            val range = shipPosition.dst(mark)
            if (range < ARRIVE_THRESHOLD) {
                pathIndex++
                continue
            }
            if (left <= 0f) return false
            val step = left.coerceAtMost(range)
            makeFor(mark, step)
            left -= step
        }
        return true
    }

    /** Bow on to [mark], and [way] units towards it as far as there is water. */
    private fun makeFor(mark: Vector2, way: Float) {
        val toMark = Vector2(mark).sub(shipPosition).nor()
        tryMove(toMark.x * way, toMark.y * way)
        shipHeadingDeg = MathUtils.atan2(toMark.y, toMark.x) * MathUtils.radDeg
    }

    /**
     * After the ship the player clicked on: straight for her while the water between is open, and
     * round the land by the route finder, like any other voyage, when it is not.
     *
     * It used to be straight for her and nothing else - a course after a moving ship was thought too
     * dear to lay - so an island in the way held the player's ship against its beach, bow swinging
     * after the prey, for as long as she stayed behind it. Courses are laid no oftener than the
     * hunters of the world lay theirs, and cost a tenth of a millisecond.
     *
     * The hunt is over when she is caught, when the player takes the helm or lays another course,
     * when she has left the sea ([forget]), and when she has got away: out of sight for
     * [HUNT_LOST_SECONDS] with the player no nearer to her. Most of what a heavy hull goes after is
     * faster than it is, and without that last it would go on for ever.
     */
    fun updateShipHunt(delta: Float) {
        val prey = huntedShip ?: return
        if (aiShips.none { it === prey }) return endHunt(null)
        val range = shipPosition.dst(prey.position)
        if (range < AI_SHIP_ENGAGE_RADIUS) return // checkAiEncounters() starts combat this frame

        val open = worldMap.openRun(shipPosition, prey.position, inshore = range < HUNT_CLOSE_RANGE)
        if (open) path = emptyList() else keepCourseAfter(prey, delta)
        val course = path.drop(pathIndex)
        val toGo = if (course.isEmpty()) range else shipPosition.dst(course.first()) + pathLength(course)
        if (hasGotAway(range, toGo, delta)) return endHunt("${prey.called.replaceFirstChar { it.uppercase() }} has got away.")

        val way = player.effectiveSpeed * delta
        if (course.isEmpty()) makeFor(prey.position, way.coerceAtMost(range)) else if (sailCourse(way)) path = emptyList()
    }

    /** Lays the course after [prey] anew when there is none, or it is out of date. */
    private fun keepCourseAfter(prey: AiShip, delta: Float) {
        huntCourseAge += delta
        if (path.isNotEmpty() && huntCourseAge < Encounters.CHASE_REPATH_SECONDS) return
        path = worldMap.findPath(shipPosition, prey.position) ?: return
        pathIndex = 0
        huntCourseAge = 0f
    }

    /** Whether the hunted ship, [range] off and [toGo] units of sailing away, has been out of sight too
     *  long. Not while the player gains on her, however far off she is: they may have clicked on a
     *  sail at the other end of the sea, and the way there may lead round half of Cuba. */
    private fun hasGotAway(range: Float, toGo: Float, delta: Float): Boolean {
        val gaining = toGo <= huntMark - Encounters.CHASE_PROGRESS_MARGIN
        if (gaining || toGo >= huntMark + Encounters.CHASE_PROGRESS_MARGIN) huntMark = toGo
        huntLostFor = if (gaining || range <= HUNT_SIGHT) 0f else huntLostFor + delta
        return huntLostFor >= HUNT_LOST_SECONDS
    }

    /** Ends the hunt, with [news] of why. The player's ship has stopped and the mark round the prey is
     *  gone, and neither explains itself. */
    private fun endHunt(news: String?) {
        huntedShip = null
        huntLostFor = 0f
        path = emptyList()
        if (news != null) events.toast(news, ToastIcon.Bottle)
    }

    /** Moves the player's ship in slices no longer than [PLAYER_MOVE_SLICE], each checked for
     *  water: only the far end used to be tested, so one long frame at speed could carry the ship
     *  clean over a strip of land (REVIEW.md, finding 15). */
    private fun tryMove(dx: Float, dy: Float) {
        val slices = kotlin.math.ceil(kotlin.math.sqrt(dx * dx + dy * dy) / PLAYER_MOVE_SLICE).toInt().coerceAtLeast(1)
        repeat(slices) { moveSlice(dx / slices, dy / slices) }
    }

    private fun moveSlice(dx: Float, dy: Float) {
        val newX = shipPosition.x + dx
        val newY = shipPosition.y + dy
        when {
            worldMap.isWater(newX, newY) -> shipPosition.set(newX, newY)
            worldMap.isWater(newX, shipPosition.y) -> shipPosition.x = newX
            worldMap.isWater(shipPosition.x, newY) -> shipPosition.y = newY
        }
    }

    companion object {
        /** Who sank a ship when it was the player - see [sinkShip]. */
        const val PLAYER_AS_VICTOR = "the player"
    }
}
