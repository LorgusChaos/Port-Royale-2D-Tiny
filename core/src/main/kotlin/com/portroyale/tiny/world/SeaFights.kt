package com.portroyale.tiny.world

import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.combat.EVASION_PER_MANEUVER
import com.portroyale.tiny.combat.MAX_ENEMY_MISS_CHANCE
import com.portroyale.tiny.combat.MISS_CHANCE
import com.portroyale.tiny.diagnostics.GameLog
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.OwnedShip
import kotlin.math.abs

/** From how near a hunter opens fire on what it has run down. */
const val GUN_RANGE = 40f
/** How far off the enemy a ship in a fight likes to be, and as far as her guns carry. */
private const val BROADSIDE_RANGE = 38f
private const val GUNSHOT = 58f
/** A besieger lets a fight take her this far from her post, and then goes about if her course is this much, in
 *  degrees, off the way back. */
private const val NEAR_HER_POST = 45f
private const val LEADS_AWAY = 105f
/** The guns on a fort's walls stand higher, and carry further; and a town is not to be missed from as far off.
 *  The fort hits four times in five. */
private const val FORT_RANGE = 85f
private const val FORT_MISS_CHANCE = 0.2f
/** An enemy further off than this is no longer in the same fight. */
private const val SAME_FIGHT = 95f
/** Seconds from one broadside to the next, give or take. */
private const val RELOAD_SECONDS = 4f
private const val RELOAD_SPREAD = 0.35f
/** Whoever was run down needs a moment to run out the guns. */
private const val SURPRISED_LEAST = 1f
private const val SURPRISED_MOST = 3f
/** How far off square the enemy may lie for a broadside, and how long a loaded ship waits for it. */
private const val BROADSIDE_ARC = 50f
private const val BROADSIDE_PATIENCE = 2f
/** Whoever breaks off gets the other broadside, which has been loaded all along, as soon as the enemy has
 *  come round to bear with it. */
private const val PARTING_SHOT_LEAST = 1f
private const val PARTING_SHOT_MOST = 2f
/** And is clear of it after this: no enemy loads twice while she is making sail. */
private const val PARTING_SECONDS = RELOAD_SECONDS
/** More ships than this do not fire at one: she would be gone before anybody saw who sank her. */
internal const val MOST_ON_ONE = 2
/** Sail is shortened for a fight. */
private const val FIGHTING_PACE = 0.6f
private const val SHORTEN_SAIL_WITHIN = 60f
/** Fights are gone through this finely whatever the speed of the game. */
private const val SLICE_SECONDS = 0.25f
/** The turn a ship makes away from the straight line to the enemy: square to it at [BROADSIDE_RANGE],
 *  less the further off she is, and more when she is too near. */
private const val SQUARE_TURN = 90f
private const val TURN_AT_RANGE = 1.18f
private const val TURN_SPREAD = 45f
private const val TURN_MOST = 1.35f
/** Two hulls this near each other steer apart, and by up to this much. */
private const val FOUL_BERTH = 27f
private const val STEER_CLEAR_DEGREES = 75f
/** How far ahead a circling ship looks for the shore. */
private const val SHORE_LOOKOUT = 25f

/**
 * A ship in a fight, as the fight sees her: one of the ships of the world, or that of one of the
 * player's captains, who is a voyage on the clock and not a hull at sea.
 */
sealed class Fighter {
    /** Whom her guns are trained on. */
    var foe: Fighter? = null

    /** Seconds until they are loaded; below zero she is loaded, and waiting for the enemy to come abeam. */
    var reload: Float = 0f

    /** Which way round the enemy she goes, 1 or -1. */
    var side: Int = 1

    /** Above zero from the moment she has had enough until she is clear of the enemy's guns. */
    var leavingFor: Float = 0f
    val isLeaving: Boolean get() = leavingFor > 0f

    abstract val position: Vector2
    abstract val headingDeg: Float
    abstract val hull: Int
    abstract val maxHull: Int
    abstract val minDamage: Int
    abstract val maxDamage: Int
    abstract val maneuverability: Int

    /** The part of her hull at which she breaks off. */
    abstract val breaksOffAt: Float

    /** What she is called in the middle of a sentence, and what sort of ship she is. */
    abstract val called: String
    abstract val kind: String

    abstract fun hurt(damage: Int)

    val hullLeft: Float get() = hull.toFloat() / maxHull
    val hasHadEnough: Boolean get() = hull <= maxHull * breaksOffAt
}

/** One of the ships of the world. */
class ShipFighter(val ship: AiShip, private val world: GameWorld) : Fighter() {
    override val position: Vector2 get() = ship.position
    override val headingDeg: Float get() = ship.headingDeg
    override val hull: Int get() = ship.currentHull
    override val maxHull: Int get() = ship.maxHull
    override val minDamage: Int get() = ship.minDamage
    override val maxDamage: Int get() = ship.maxDamage
    override val maneuverability: Int get() = ship.maneuverability
    override val breaksOffAt: Float get() = world.temperOf(ship).breaksOffAt
    override val called: String get() = ship.called
    override val kind: String get() = ship.kind
    override fun hurt(damage: Int) {
        ship.currentHull = (ship.currentHull - damage).coerceAtLeast(0)
    }
}

/** The ship of one of the player's captains. She holds her place while the fight lasts, and the leg she is on
 *  waits for the end of it. */
class CaptainFighter(val captain: Captain, val vessel: OwnedShip, private val world: GameWorld) : Fighter() {
    private val at = Vector2()
    private var bow = 0f
    /** What there was left of the leg when the fight began, in game minutes. */
    private val stillToSail = captain.arrivesAtGameMinutes - GameClock.totalGameMinutes

    init {
        look()
    }

    /** Puts the end of the leg off to where it was when the fight began. Set anew each time, and not added to
     *  a little at a time: a frame is too small a part of a game minute for a Float that has counted days
     *  of them (see [GameClock]). */
    fun holdPlace() {
        captain.arrivesAtGameMinutes = GameClock.totalGameMinutes + stillToSail
    }

    /** Where the clock says she is now. */
    fun look() {
        val (place, heading) = world.fleetShipTransform(captain) ?: return
        at.set(place)
        bow = heading
    }

    override val position: Vector2 get() = at
    override val headingDeg: Float get() = bow
    override val hull: Int get() = vessel.condition.currentHull
    override val maxHull: Int get() = vessel.shipType.maxHull
    override val minDamage: Int get() = vessel.effectiveMinDamage
    override val maxDamage: Int get() = vessel.effectiveMaxDamage
    override val maneuverability: Int get() = vessel.effectiveManeuverability
    override val breaksOffAt: Float get() = captain.caution * CAPTAIN_NERVE
    override val called: String get() = captain.name
    override val kind: String get() = "captain of yours"
    override fun hurt(damage: Int) {
        vessel.condition.currentHull = (vessel.condition.currentHull - damage).coerceAtLeast(0)
    }

    private companion object {
        /** A captain's caution runs from 0.2 to 0.9: the most cautious breaks off with near three
         *  quarters of the hull left, the boldest fights down to a sixth of it. */
        const val CAPTAIN_NERVE = 0.8f
    }
}

/**
 * The fights at sea that the player is not in.
 *
 * A fight used to be over in the instant two ships touched: one of them was gone, and nobody had seen
 * why. Now it takes as long as it takes. Ships come within gunshot and go round one another, broadside
 * after broadside, until one has had enough and makes off, or is sunk.
 *
 * There is no such thing here as "a fight": there are ships that fight, and each has an enemy of her own
 * choosing ([Fighter.foe]). Two make a duel. A third may come to the help of either, and in time
 * (M17d) there will be half a dozen round one harbour. So nothing in this file counts to two.
 *
 * What a ship is worth in a fight is what she is worth in the player's: the same guns, the same chance to
 * miss, and the damage each brought into it - see [com.portroyale.tiny.combat.CombatState].
 */
class SeaFights(private val world: GameWorld, private val events: WorldEvents) {

    /** Every ship that is fighting, or has had enough and is not clear of it yet. */
    val engaged = mutableListOf<Fighter>()

    fun of(ship: AiShip): Fighter? = engaged.firstOrNull { it is ShipFighter && it.ship === ship }

    fun of(captain: Captain): Fighter? = engaged.firstOrNull { it is CaptainFighter && it.captain === captain }

    /** Whether [ship] is taken up with a fight: she steers by it, and has no eyes for anything else. That goes
     *  for one that is making off as well, for as long as she is under fire. */
    fun holds(ship: AiShip): Boolean = of(ship) != null

    /** Whether one of the two has the other under fire. */
    fun areFoes(a: AiShip, b: AiShip): Boolean {
        val one = of(a) ?: return false
        val other = of(b) ?: return false
        return one.foe === other || other.foe === one
    }

    /** How many ships have [fighter] under fire. The guns of a fort fire at whom they like. */
    fun attackersOn(fighter: Fighter): Int = engaged.count { it.foe === fighter && !it.isLeaving && it !is Battery }

    /** Whether one more could join in on [ship]: not when two are at her already, nor when she is making off. */
    fun hasRoomOn(ship: AiShip): Boolean = of(ship)?.let { !it.isLeaving && attackersOn(it) < MOST_ON_ONE } ?: true

    fun hasRoomOn(captain: Captain): Boolean = of(captain)?.let { !it.isLeaving && attackersOn(it) < MOST_ON_ONE } ?: true

    /** [hunter] opens fire on [prey], who fires back unless she has her hands full already. */
    fun open(hunter: AiShip, prey: AiShip) {
        join(of(hunter) ?: ShipFighter(hunter, world), of(prey) ?: ShipFighter(prey, world))
    }

    fun open(hunter: AiShip, captain: Captain, vessel: OwnedShip) {
        join(of(hunter) ?: ShipFighter(hunter, world), of(captain) ?: CaptainFighter(captain, vessel, world))
    }

    /** [ship] fires on the walls that [battery] stands on. */
    fun open(ship: AiShip, battery: Battery) {
        join(of(ship) ?: ShipFighter(ship, world), battery)
    }

    /** The guns of [fort] are manned, and will fire at whoever is in reach of them; or fall silent. */
    fun man(fort: Fort) {
        for (battery in fort.batteries) {
            battery.reload = GameRandom.nextFloat(0f, RELOAD_SECONDS)
            engaged += battery
        }
    }

    fun silence(fort: Fort) = fort.batteries.forEach(::remove)

    /** [ship] breaks off of her own accord, whole as she is. */
    fun giveUp(ship: AiShip) {
        val fighter = of(ship)?.takeIf { !it.isLeaving } ?: return
        breakOff(fighter, fighter.foe ?: fighter)
    }

    private fun join(attacker: Fighter, target: Fighter) {
        if (attacker !in engaged) {
            engaged += attacker
            attacker.reload = GameRandom.nextFloat()
        }
        train(attacker, target)
        if (target !in engaged) {
            engaged += target
            target.reload = GameRandom.nextFloat(SURPRISED_LEAST, SURPRISED_MOST)
        }
        if (target.foe == null) train(target, attacker)
    }

    /** Turns [fighter]'s guns on [foe], and her helm to whichever side is the less of a turn. */
    private fun train(fighter: Fighter, foe: Fighter) {
        fighter.foe = foe
        val towards = bearing(fighter, foe)
        val toPort = abs(Helm.shortestTurn(fighter.headingDeg, towards + SQUARE_TURN))
        val toStarboard = abs(Helm.shortestTurn(fighter.headingDeg, towards - SQUARE_TURN))
        fighter.side = if (toPort <= toStarboard) 1 else -1
    }

    /** Takes [ship] out of whatever fight she is in, as she is: the player has taken her on, or she has left
     *  the sea. Those who were fighting her look for another enemy, or go about their business. */
    fun withdraw(ship: AiShip) {
        of(ship)?.let(::remove)
    }

    private fun remove(fighter: Fighter) {
        engaged -= fighter
        for (other in engaged) if (other.foe === fighter) other.foe = null
    }

    fun update(delta: Float) {
        if (engaged.isEmpty()) return
        var left = delta
        while (left > 0f && engaged.isNotEmpty()) {
            val slice = left.coerceAtMost(SLICE_SECONDS)
            fightOn(slice)
            left -= slice
        }
    }

    private fun fightOn(slice: Float) {
        for (fighter in engaged.toList()) if (!isAbout(fighter)) remove(fighter)
        // Nobody fires into a harbour or out of one, so that two who drifted into its water would go round each
        // other there for ever. Whoever comes in is out of the fight.
        for (fighter in engaged.toList()) if (!fighter.isLeaving && isInHarbour(fighter)) standDown(fighter)
        for (fighter in engaged.toList()) if (!fighter.isLeaving) keepOrChooseFoe(fighter)
        for (fighter in engaged.filter { !it.isLeaving && it.foe == null && it !is Battery }) standDown(fighter)
        for (fighter in engaged.toList()) {
            when {
                fighter.isLeaving -> {
                    fighter.leavingFor -= slice
                    when (fighter) {
                        is ShipFighter -> makeOff(fighter.ship, slice)
                        is CaptainFighter -> fighter.look()
                        is Battery -> Unit
                    }
                    if (!fighter.isLeaving) remove(fighter)
                }
                fighter is ShipFighter -> manoeuvre(fighter, slice)
                fighter is CaptainFighter -> fighter.holdPlace()
            }
        }
        // Over a copy, and asking of each again whether she is still in it: a broadside may be the end of
        // one that has not had her turn yet.
        for (fighter in engaged.toList()) if (fighter in engaged && !fighter.isLeaving) serveGuns(fighter, slice)
    }

    /** Whether [fighter] is in the safe water of a harbour, which that of a town under fire is not for those who
     *  fight there. */
    private fun isInHarbour(fighter: Fighter): Boolean = when (fighter) {
        is Battery -> false
        is ShipFighter -> world.isNearAnyPort(fighter.position) && !world.raids.hasNoRefuge(fighter.ship)
        is CaptainFighter -> world.isNearAnyPort(fighter.position)
    }

    /** Whether she is still at sea at all. A captain may have been called home from the middle of a fight. */
    private fun isAbout(fighter: Fighter): Boolean = when (fighter) {
        is Battery -> world.raids.active?.fort === fighter.fort
        is ShipFighter -> world.aiShips.any { it === fighter.ship }
        is CaptainFighter -> fighter.captain in world.player.captains && fighter.captain.shipId == fighter.vessel.id
    }

    /**
     * Whom she fires at. She stays with the enemy she has for as long as they are within reach of one
     * another; then it is whoever has turned on her; and then the nearest there is, unless enough are at
     * that one already. Merchantmen and captains fight those who fight them and nobody else: once a warship
     * has drawn the pirate off, the merchantman slips away.
     */
    private fun keepOrChooseFoe(fighter: Fighter) {
        if (fighter is Battery) return chooseTarget(fighter)
        if (onlyDefendsHerself(fighter) && engaged.none { it.foe === fighter }) {
            fighter.foe = null
            return
        }
        val now = fighter.foe
        if (now != null && now in engaged && fighter.position.dst(now.position) <= if (now.isLeaving) GUNSHOT else SAME_FIGHT) return
        fighter.foe = null
        val about = engaged.filter { it !== fighter && !it.isLeaving && it.position.dst(fighter.position) <= SAME_FIGHT }
        val next = about.filter { it.foe === fighter }.minByOrNull { it.position.dst(fighter.position) }
            ?: about.filter { seeksOut(fighter, it) && attackersOn(it) < MOST_ON_ONE }
                .minByOrNull { it.position.dst(fighter.position) }
        if (next != null) train(fighter, next)
    }

    /** A battery fires at one of the pirates in reach, and the next time perhaps at another. */
    private fun chooseTarget(battery: Battery) {
        val now = battery.foe
        if (now != null && now in engaged && battery.reload > 0f && battery.position.dst(now.position) <= FORT_RANGE) return
        val raid = world.raids.active
        val reach = world.aiShips.filter { it.role == AiShipRole.PIRATE && raid?.holds(it) == true && it.position.dst(battery.position) <= FORT_RANGE }
        battery.foe = null
        if (reach.isEmpty()) return
        val target = GameRandom.pick(reach)
        // On her way in still: she is in the fight from the first shot at her.
        if (of(target) == null) open(target, battery)
        battery.foe = of(target)
    }

    private fun onlyDefendsHerself(fighter: Fighter): Boolean =
        fighter is CaptainFighter || fighter is ShipFighter && fighter.ship.role == AiShipRole.TRADE

    private fun seeksOut(fighter: Fighter, other: Fighter): Boolean {
        if (fighter !is ShipFighter || other !is ShipFighter) return false
        return Encounters.isHostile(fighter.ship.role, other.ship.role) &&
            (other.ship.role != AiShipRole.TRADE || Encounters.huntsShipping(fighter.ship.role, fighter.ship.voyage))
    }

    /** There is nobody left for her to fight. */
    private fun standDown(fighter: Fighter) {
        remove(fighter)
        when (fighter) {
            is ShipFighter -> world.fightOver(fighter.ship)
            is CaptainFighter, is Battery -> Unit // the leg goes on from where it stopped
        }
    }

    /**
     * Round the enemy at the range she likes, broadside on: closing while she is too far off, bearing away
     * when she is too near, and always coming about at her own helm's pace.
     */
    private fun manoeuvre(fighter: ShipFighter, slice: Float) {
        val foe = fighter.foe ?: return
        val ship = fighter.ship
        if (foe is Battery) return drawUp(ship, foe, slice)
        val range = ship.position.dst(foe.position)
        val towards = bearing(fighter, foe)
        if (!openWater(ship, towards + fighter.side * SQUARE_TURN) && openWater(ship, towards - fighter.side * SQUARE_TURN)) {
            fighter.side = -fighter.side // there is a shore that way
        }
        world.raids.active?.posts?.get(ship)?.let { keepNearPost(fighter, it, towards) }
        val turnAway = (TURN_AT_RANGE - (range - BROADSIDE_RANGE) / TURN_SPREAD).coerceIn(0f, TURN_MOST) * SQUARE_TURN
        var course = towards + fighter.side * turnAway
        for (other in world.aiShips) {
            if (other === ship) continue
            val off = ship.position.dst(other.position)
            if (off >= FOUL_BERTH) continue
            val lies = Helm.shortestTurn(ship.headingDeg, bearing(ship.position, other.position))
            if (abs(lies) > 100f) continue
            course += (if (lies > 0f) -1f else 1f) * STEER_CLEAR_DEGREES * (1f - off / FOUL_BERTH)
        }
        val hull = if (range < SHORTEN_SAIL_WITHIN) ShortenedSail(ship) else ship
        Pilot.steer(hull, MathUtils.cosDeg(course), MathUtils.sinDeg(course), slice, world.worldMap::isWater)
    }

    /**
     * Two ships that lie broadside to broadside run on side by side, and a fight goes off across the sea at a good
     * pace. Not from a siege: a besieger whose way leads off from her [post] goes about on the other tack, so
     * that it stays where the others can come to her help.
     */
    private fun keepNearPost(fighter: ShipFighter, post: Vector2, towards: Float) {
        val ship = fighter.ship
        if (ship.position.dst(post) < NEAR_HER_POST) return
        val home = bearing(ship.position, post)
        val nowOff = abs(Helm.shortestTurn(towards + fighter.side * SQUARE_TURN, home))
        val thenOff = abs(Helm.shortestTurn(towards - fighter.side * SQUARE_TURN, home))
        if (nowOff <= LEADS_AWAY || thenOff >= 180f - LEADS_AWAY || !openWater(ship, towards - fighter.side * SQUARE_TURN)) return
        fighter.side = -fighter.side
        // And whoever is fighting her goes about with her, or they would lose each other.
        fighter.foe?.takeIf { it.foe === fighter }?.let { it.side = -it.side }
    }

    /** Before the walls there is no going round: a ship takes her place in the line, broadside to the town, and
     *  stays there. */
    private fun drawUp(ship: AiShip, battery: Battery, slice: Float) {
        val place = world.raids.active?.posts?.get(ship) ?: return
        val off = ship.position.dst(place)
        if (off > 10f) {
            val hull = ShortenedSail(ship)
            if (off > 30f) Pilot.steer(hull, place.x - ship.position.x, place.y - ship.position.y, slice, world.worldMap::isWater)
            else Pilot.edgeInto(hull, place, pace = 1f, slice, world.worldMap::isWater)
            return
        }
        val towards = bearing(ship.position, battery.position)
        val toPort = abs(Helm.shortestTurn(ship.headingDeg, towards + SQUARE_TURN))
        val square = towards + if (toPort <= 90f) SQUARE_TURN else -SQUARE_TURN
        ship.headingDeg = Helm.turnToward(ship.headingDeg, square, ship.turnRate * slice)
    }

    /** She is on her course home already, but it takes a while to get all sail on her, and until then she is
     *  in range. */
    private fun makeOff(ship: AiShip, slice: Float) {
        if (ship.pathIndex < ship.path.size) {
            Pilot.follow(ShortenedSail(ship), AI_SHIP_ARRIVE_THRESHOLD, slice, world.worldMap::isWater)
        }
    }

    private fun openWater(ship: AiShip, course: Float): Boolean = world.worldMap.isWater(
        ship.position.x + MathUtils.cosDeg(course) * SHORE_LOOKOUT,
        ship.position.y + MathUtils.sinDeg(course) * SHORE_LOOKOUT
    )

    /** The same ship under less sail, and as handy as ever. */
    private class ShortenedSail(private val ship: AiShip) : Pilot.Hull by ship {
        override val speed: Float get() = ship.speed * FIGHTING_PACE
    }

    private fun serveGuns(fighter: Fighter, slice: Float) {
        fighter.reload -= slice
        if (fighter.reload > 0f) return
        val foe = fighter.foe ?: return
        // Nobody fires on a ship in harbour water, or further off than the guns carry.
        if (fighter.position.dst(foe.position) > (if (fighter is Battery || foe is Battery) FORT_RANGE else GUNSHOT) || isInHarbour(foe)) return
        val offSquare = abs(abs(Helm.shortestTurn(fighter.headingDeg, bearing(fighter, foe))) - SQUARE_TURN)
        if (fighter is ShipFighter && offSquare > BROADSIDE_ARC && fighter.reload > -BROADSIDE_PATIENCE) return
        // What is left of the slice counts towards the next one, so that the rate of fire is the same at
        // any speed of the game; the wait for the enemy to come abeam does not.
        fighter.reload = RELOAD_SECONDS + GameRandom.nextFloat(-RELOAD_SPREAD, RELOAD_SPREAD) + fighter.reload.coerceAtLeast(-slice)
        broadside(fighter, foe)
    }

    private fun broadside(fighter: Fighter, foe: Fighter) {
        val missChance = if (fighter is Battery) FORT_MISS_CHANCE
            else (MISS_CHANCE + foe.maneuverability * EVASION_PER_MANEUVER).coerceAtMost(MAX_ENEMY_MISS_CHANCE)
        val hit = GameRandom.nextFloat() >= missChance
        if (hit) foe.hurt(GameRandom.nextIntInclusive(fighter.minDamage, fighter.maxDamage))
        events.broadside(fighter, foe, hit)
        when {
            foe.hull <= 0 -> goesDown(foe, fighter)
            foe.isLeaving -> Unit
            foe.hasHadEnough -> breakOff(foe, fighter)
            // A pirate at his work does not go on with it while a warship fires into him.
            isAtWork(foe) && fighter is ShipFighter && fighter.ship.role == AiShipRole.MILITARY -> train(foe, fighter)
        }
    }

    private fun isAtWork(fighter: Fighter): Boolean =
        fighter is ShipFighter && fighter.ship.role == AiShipRole.PIRATE &&
            (fighter.foe is Battery || (fighter.foe as? ShipFighter)?.ship?.role == AiShipRole.TRADE)

    private fun goesDown(fighter: Fighter, victor: Fighter) {
        if (fighter is Battery) return silence(fighter.fort) // what becomes of the town is for the raid to say
        remove(fighter)
        world.sunkInFight(fighter, victor)
    }

    /** She has had enough, or knows she soon would. Whoever has her under fire may send one more after her. */
    private fun breakOff(fighter: Fighter, from: Fighter) {
        fighter.leavingFor = PARTING_SECONDS
        fighter.foe = null
        for (enemy in engaged) {
            if (enemy.foe !== fighter || enemy.isLeaving) continue
            enemy.reload = enemy.reload.coerceAtMost(GameRandom.nextFloat(PARTING_SHOT_LEAST, PARTING_SHOT_MOST))
        }
        GameLog.log(GameLog.Category.COMBAT, "${fighter.called} (${fighter.kind}) breaks off from ${from.called} (${from.kind}), ${fighter.hull}/${fighter.maxHull} left")
        world.brokeOff(fighter, from)
    }

    private fun bearing(from: Fighter, to: Fighter): Float = bearing(from.position, to.position)

    private fun bearing(from: Vector2, to: Vector2): Float =
        MathUtils.atan2(to.y - from.y, to.x - from.x) * MathUtils.radDeg
}
