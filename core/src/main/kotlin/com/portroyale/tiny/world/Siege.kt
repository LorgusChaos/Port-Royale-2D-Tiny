package com.portroyale.tiny.world

import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.diagnostics.GameLog

/** How many pirates it takes to keep up a siege, or a storm. */
const val SIEGE_NEEDS = 3
/** How near to a post somebody has to come before the ship lying there goes out. */
private const val CHALLENGE_RANGE = 120f
/** And how far she goes: after a prize no further than this from her post, or the cordon would be all over the
 *  sea; after a warship, which comes to them, a little more. */
private const val LEASH = 130f
private const val LEASH_AFTER_WARSHIP = 220f
/** From how far off they come to the help of one who has been attacked. */
private const val COMES_TO_HELP_FROM = 260f
/** How often they look about, in seconds. */
private const val LOOK_EVERY = 0.5f
/** As near to her place as makes no difference, and how near she works herself in when she has the time. */
private const val AT_PLACE = 30f
/** From this far off she steers straight for it, if the water between is open: her course ends as soon as she is
 *  abeam of its last turn, which may be a good way off. */
private const val NEAR_PLACE = 90f
private const val ON_THE_SPOT = 7f
/** How near to the place where the squadron gathers a ship has to be to be there. */
private const val MUSTERED = 75f
/** How far from one another they lie there. */
private const val MUSTER_BERTH = 44f
/** How far off the next one may still be, in seconds of sailing, for the first of them to wait for her; for two
 *  to wait for a third; and how long they wait in all. */
private const val WAITS_ALONE_SECONDS = 150f
private const val WAITS_IN_COMPANY_SECONDS = 45f
private const val WAITS_IN_ALL_SECONDS = 240f
/** One ship does not fight on against this many. */
private const val HOPELESS_ODDS = 3
/** The storm, from the moment they go in: some seconds to get there, and a minute of it. */
private const val STORM_SECONDS = 70f
/** How long a running fight may put it off. */
private const val STORM_WAITS_SECONDS = 60f
private const val LOADING_SECONDS = 10f
/** How many posts there are off a town, and places in the line before it. */
private const val MOST_PLACES = 5
/** As near as this to the town a ship fires on it. */
private const val FIRES_FROM = 84f

/**
 * The siege of a town: what the ships on both sides of it do from the moment the pirates are there.
 *
 * It is meant to be read off the water. The pirates lie across the way in, each at a post of her own
 * ([Cordon]). One goes out after whatever comes too near, and back again. The warships gather out of
 * sight and come in together, straight for the nearest of them. And in the end the pirates draw up before
 * the town and fire on its walls ([Fort]) until one side or the other has had enough.
 *
 * [Raids] calls the band together, brings it here and draws the consequences.
 */
internal class Siege(private val world: GameWorld) {

    private fun townOf(raid: PirateRaid): ResolvedPort? = world.ports.firstOrNull { it.port.name == raid.portA }

    // --- the cordon ---------------------------------------------------------------------------

    /** The water off [town]: the posts and the line before it. It takes some working out, and once a siege is enough. */
    private class Ground(val town: ResolvedPort, val posts: List<Vector2>, val line: List<Vector2>)

    private var ground: Ground? = null

    private fun groundOff(town: ResolvedPort): Ground = ground?.takeIf { it.town === town } ?: Ground(
        town, Cordon.posts(town, world.ports, world.worldMap, MOST_PLACES), Cordon.line(town, world.worldMap, MOST_PLACES)
    ).also { ground = it }

    /** The posts that matter most, as many as there are ships for. */
    fun takePosts(raid: PirateRaid, band: List<AiShip>) {
        val town = townOf(raid) ?: return
        assign(raid, band, groundOff(town).posts.take(band.size))
    }

    private fun areTheBestPostsHeld(raid: PirateRaid, band: List<AiShip>): Boolean {
        val town = townOf(raid) ?: return true
        return groundOff(town).posts.take(band.size).all { post -> band.any { raid.posts[it]?.epsilonEquals(post, 1f) == true } }
    }

    /** Gives each of [places], the most important first, to the nearest ship that has none. Where there is no
     *  room for all, the rest double up. */
    private fun assign(raid: PirateRaid, band: List<AiShip>, places: List<Vector2>) {
        raid.posts.clear()
        val without = band.toMutableList()
        while (without.isNotEmpty() && places.isNotEmpty()) {
            for (place in places) {
                val nearest = without.minByOrNull { it.position.dst(place) } ?: break
                raid.posts[nearest] = place.cpy()
                without -= nearest
            }
        }
    }

    /** One tick of lying off the town. */
    fun keepWatch(raid: PirateRaid, band: List<AiShip>, delta: Float) {
        // One without a post is out of a save from before there were any. With one less the others move up, once
        // whoever is out after somebody has come back.
        val homeless = band.any { it !in raid.posts }
        val closeRanks = homeless || band.none { it.quarry != null || it.isPursuing } && !areTheBestPostsHeld(raid, band)
        if (closeRanks && band.none { world.fights.of(it) != null }) takePosts(raid, band)
        raid.lookCooldown -= delta
        if (raid.lookCooldown > 0f) return
        raid.lookCooldown = LOOK_EVERY
        challenge(raid, band)
        standByEachOther(band)
    }

    private fun isIdle(pirate: AiShip): Boolean =
        world.fights.of(pirate) == null && pirate.quarry == null && !pirate.isPursuing && !world.hasHadEnough(pirate)

    /** Whoever comes too near is met by one of them, the nearest. */
    private fun challenge(raid: PirateRaid, band: List<AiShip>) {
        for (comer in world.aiShips.toList()) {
            if (comer.role == AiShipRole.PIRATE || world.isNearAnyPort(comer.position) || world.fights.of(comer) != null) continue
            if (band.any { it.quarry === comer }) continue
            band.filter { isIdle(it) && (raid.posts[it]?.dst(comer.position) ?: Float.MAX_VALUE) <= CHALLENGE_RANGE }
                .minByOrNull { it.position.dst(comer.position) }
                ?.let { world.goAfter(it, comer) }
        }
    }

    /** The neighbours come to the help of one who is fighting a warship, as many as there is room for: two on each of
     *  them. The rest hold the entrance, and when somebody falls out the next one goes. */
    fun standByEachOther(band: List<AiShip>) {
        val enemies = world.fights.engaged.mapNotNull { fighter ->
            val warship = (fighter as? ShipFighter)?.ship?.takeIf { it.role == AiShipRole.MILITARY && !fighter.isLeaving }
            warship?.takeIf { band.any { pirate -> world.fights.areFoes(pirate, it) } }
        }
        if (enemies.isEmpty()) return
        val (helper, enemy) = band.filter(::isIdle)
            .mapNotNull { pirate -> enemies.filter { hasRoomFor(it, band) }.minByOrNull { it.position.dst(pirate.position) }?.let { pirate to it } }
            .filter { (pirate, enemy) -> pirate.position.dst(enemy.position) <= COMES_TO_HELP_FROM }
            .minByOrNull { (pirate, enemy) -> pirate.position.dst(enemy.position) } ?: return
        world.goAfter(helper, enemy)
    }

    /** Room on [enemy] for one more, counting those who are on their way to her. */
    private fun hasRoomFor(enemy: AiShip, band: List<AiShip>): Boolean =
        world.fights.hasRoomOn(enemy) && band.count { it.quarry === enemy || world.fights.areFoes(it, enemy) } < MOST_ON_ONE

    /** Whether [hunter], if she is a besieger, has gone as far from her post after [quarry] as she will. */
    fun isTooFarOut(raid: PirateRaid, hunter: AiShip, quarry: AiShip): Boolean {
        val post = raid.posts[hunter] ?: return false
        val leash = if (quarry.role == AiShipRole.MILITARY) LEASH_AFTER_WARSHIP else LEASH
        return hunter.position.dst(post) > leash || quarry.position.dst(post) > leash
    }

    /** The same for the player or a captain, at [target] in a ship of [tier]; and whether [ship] is the one to go
     *  out after them. The squadron on its way in has its orders, and turns aside for nobody. */
    fun mayPursue(raid: PirateRaid, ship: AiShip, target: Vector2, tier: Int): Boolean {
        if (ship.role == AiShipRole.MILITARY) return !(raid.reliefUnderWay && raid.holds(ship))
        val post = raid.posts[ship] ?: return true
        if (raid.phase != RaidPhase.RAIDING) return false
        if (ship.isPursuing) return ship.position.dst(post) <= LEASH && target.dst(post) <= LEASH
        if (target.dst(post) > CHALLENGE_RANGE || raid.posts.keys.any { it !== ship && it.isPursuing }) return false
        return raid.posts.keys.none { it !== ship && wouldMeet(raid, it, target, tier) && it.position.dst(target) < ship.position.dst(target) }
    }

    /** Whether [pirate] would go out after them herself. One who has just let them go, or is no match for them,
     *  does not keep the others from it. */
    private fun wouldMeet(raid: PirateRaid, pirate: AiShip, target: Vector2, tier: Int): Boolean =
        isIdle(pirate) && pirate.giveUpCooldown <= 0f && pirate.attackCooldown <= 0f && world.isHostile(pirate, tier) &&
            raid.posts.getValue(pirate).dst(target) <= CHALLENGE_RANGE

    /**
     * Keeps [ship] where she is, if that is where she is wanted and she has nothing else to do: a besieger at
     * her post, a warship waiting for the others. Answers whether it did. She lies with her broadside to the
     * way in, and does not stir for anybody who sails by.
     */
    fun lies(raid: PirateRaid, ship: AiShip, delta: Float): Boolean {
        val place = placeOf(raid, ship) ?: return false
        if (ship.quarry != null || ship.isPursuing || world.fights.of(ship) != null) return false
        val off = ship.position.dst(place)
        if (off > if (ship.role == AiShipRole.MILITARY) MUSTERED else AT_PLACE) {
            return ship.pathIndex >= ship.path.size && off <= NEAR_PLACE && world.worldMap.openRun(ship.position, place, inshore = true) &&
                Pilot.steer(ship, place.x - ship.position.x, place.y - ship.position.y, delta, world.worldMap::isWater)
        }
        // The first to arrive has the pick of the place, and the next one lies clear of her.
        if (ship.role == AiShipRole.MILITARY && off > AT_PLACE && ship.pathIndex < ship.path.size &&
            raid.warships(world.aiShips).any { it !== ship && it.path.isEmpty() && it.position.dst(ship.position) < MUSTER_BERTH }
        ) return false
        dropCourse(ship)
        if (ship.role == AiShipRole.MILITARY) return true
        if (off > ON_THE_SPOT) {
            Pilot.edgeInto(ship, place, pace = 0.5f, delta, world.worldMap::isWater)
            return true
        }
        val square = MathUtils.atan2(raid.centre.y - ship.position.y, raid.centre.x - ship.position.x) * MathUtils.radDeg + 90f
        val nearer = if (kotlin.math.abs(Helm.shortestTurn(ship.headingDeg, square)) <= 90f) square else square + 180f
        ship.headingDeg = Helm.turnToward(ship.headingDeg, nearer, ship.turnRate * 0.4f * delta)
        return true
    }

    private fun placeOf(raid: PirateRaid, ship: AiShip): Vector2? =
        if (ship.role == AiShipRole.PIRATE) raid.posts[ship] else raid.muster?.takeIf { !raid.reliefUnderWay }

    fun destinationFor(raid: PirateRaid, ship: AiShip): Vector2? =
        placeOf(raid, ship) ?: nearestTo(ship, raid.pirates(world.aiShips)).takeIf { ship.role == AiShipRole.MILITARY }?.position ?: raid.centre

    /** The one of [band] whom [warship] makes for: the nearest, unless enough are at that one already. */
    private fun nearestTo(warship: AiShip, band: List<AiShip>): AiShip? =
        band.filter(world.fights::hasRoomOn).ifEmpty { band }.minByOrNull { it.position.dst(warship.position) }

    // --- the squadron -------------------------------------------------------------------------

    /** [squadron] has been called out. They gather some way off, on the side the nearest of them comes from. */
    fun callOut(raid: PirateRaid, squadron: List<AiShip>) {
        val town = townOf(raid) ?: return
        val first = squadron.minByOrNull { it.position.dst(town.approachPoint) } ?: return
        raid.muster = Cordon.muster(town, world.ports, world.worldMap, first.position) ?: first.position.cpy()
        raid.musterPatience = WAITS_IN_ALL_SECONDS
        raid.reliefUnderWay = false
    }

    /** One tick of the squadron: gathering, then straight for the nearest pirate, all of them together. */
    fun relieve(raid: PirateRaid, band: List<AiShip>, delta: Float) {
        val squadron = raid.warships(world.aiShips)
        val muster = raid.muster ?: return
        if (squadron.isEmpty()) return
        if (!raid.reliefUnderWay) {
            val there = squadron.count { it.position.dst(muster) <= MUSTERED }
            if (there == 0) return
            raid.musterPatience -= delta
            val next = raid.squadrons.values.flatten().filter { raid.holds(it) && it.position.dst(muster) > MUSTERED }
                .minOfOrNull { it.position.dst(muster) / it.speed }
            val worthWaiting = next != null && next < if (there > 1) WAITS_IN_COMPANY_SECONDS else WAITS_ALONE_SECONDS
            // Once the guns are heard from the town nobody waits any longer.
            if (worthWaiting && raid.musterPatience > 0f && raid.phase == RaidPhase.RAIDING) return
            raid.reliefUnderWay = true
            squadron.forEach(::dropCourse)
            GameLog.log(GameLog.Category.AI, "raid ${raid.label}: the squadron goes in, $there strong")
        }
        for (warship in squadron) {
            if (world.fights.of(warship) != null || warship.quarry != null || world.hasHadEnough(warship)) continue
            // Until she has them in sight she sails for the nearest of them - see destinationFor.
            nearestTo(warship, band)?.takeIf { it.position.dst(warship.position) <= Encounters.SIGHT_RADIUS }
                ?.let { world.goAfter(warship, it) }
        }
        if (raid.phase >= RaidPhase.STORMING && squadron.any { world.fights.of(it)?.foe != null }) raid.relieved = true
        // The last of them does not wait to be sunk.
        val last = squadron.singleOrNull()?.takeIf { raid.squadrons.values.sumOf { ships -> ships.size } > 1 } ?: return
        if (world.fights.of(last)?.isLeaving != false) return
        if (band.count { it.position.dst(last.position) <= CHALLENGE_RANGE && !world.hasHadEnough(it) } >= HOPELESS_ODDS) world.fights.giveUp(last)
    }

    private fun dropCourse(ship: AiShip) {
        ship.path = emptyList()
        ship.pathIndex = 0
    }

    // --- the storm ----------------------------------------------------------------------------

    /** Whether they can go in now: not in the middle of a fight, but that does not hold them up for ever. */
    fun isReady(raid: PirateRaid, band: List<AiShip>): Boolean =
        raid.secondsRemaining <= -STORM_WAITS_SECONDS || band.none { world.fights.of(it) != null }

    fun goIn(raid: PirateRaid, band: List<AiShip>, newWalls: Boolean) {
        val town = townOf(raid) ?: return
        raid.phase = RaidPhase.STORMING
        raid.secondsRemaining = STORM_SECONDS
        val moored = world.merchantmen.inPort.count { it.port === town && it.ship.role == AiShipRole.MILITARY }
        val fort = Fort.of(town, newWalls, moored)
        raid.fort = fort
        for (pirate in band) {
            world.dropEverything(pirate)
            dropCourse(pirate)
        }
        drawUp(raid, band, town)
        world.fights.man(fort)
        GameLog.log(GameLog.Category.AI, "raid ${raid.label}: ${band.size} pirates go in against ${fort.guns} batteries and walls of ${fort.walls}")
    }

    /** Whoever has no place in the line takes the nearest one that is free. Where there is not room before the
     *  town for all of them, the rest stay at their posts until there is. */
    private fun drawUp(raid: PirateRaid, band: List<AiShip>, town: ResolvedPort) {
        val places = groundOff(town).line
        fun has(pirate: AiShip, place: Vector2) = raid.posts[pirate]?.epsilonEquals(place, 1f) == true
        for (place in places) {
            if (band.any { has(it, place) }) continue
            val next = band.filter { pirate -> places.none { has(pirate, it) } }.minByOrNull { it.position.dst(place) } ?: return
            raid.posts[next] = place.cpy()
        }
    }

    /** One tick of the storm. Answers how it ends, once it does. */
    fun storm(raid: PirateRaid, band: List<AiShip>, delta: Float): RaidEnding? {
        val fort = raid.fort ?: return RaidEnding.BEATEN_BACK
        raid.secondsRemaining -= delta
        if (band.size < SIEGE_NEEDS) return if (raid.relieved) RaidEnding.DRIVEN_OFF else RaidEnding.BEATEN_BACK
        if (fort.left <= 0) {
            raid.phase = RaidPhase.LOADING
            raid.secondsRemaining = LOADING_SECONDS
            world.fights.silence(fort)
            // One of them goes alongside, and the others lie off and watch the sea.
            band.minByOrNull { it.position.dst(raid.centre) }?.let { raid.posts[it] = raid.centre.cpy() }
            GameLog.log(GameLog.Category.AI, "raid ${raid.label}: the walls are down")
            return null
        }
        if (raid.secondsRemaining <= 0f) return RaidEnding.BEATEN_BACK
        townOf(raid)?.let { drawUp(raid, band, it) }
        for (pirate in band) {
            if (!isIdle(pirate) || pirate.position.dst(raid.posts[pirate] ?: raid.centre) > AT_PLACE) continue
            if (pirate.position.dst(fort.town.worldPos) > FIRES_FROM) continue // still at her post, for want of room
            fort.batteries.minByOrNull { it.position.dst(pirate.position) }?.let { world.fights.open(pirate, it) }
        }
        return null
    }

    /** One tick of carrying off what is in the stores. */
    fun load(raid: PirateRaid, band: List<AiShip>, delta: Float): RaidEnding? {
        raid.secondsRemaining -= delta
        if (band.size < SIEGE_NEEDS && raid.relieved) return RaidEnding.DRIVEN_OFF
        return if (raid.secondsRemaining <= 0f) RaidEnding.PLUNDERED else null
    }

    /** Whether [ship] is one of the besiegers, or of those who have come to relieve the town, and in its harbour: a
     *  fight that has got as far as that goes on, and in a storm it is where it is fought. */
    fun isInTheThick(raid: PirateRaid, ship: AiShip): Boolean =
        raid.holds(ship) && raid.phase >= RaidPhase.RAIDING &&
            (townOf(raid)?.worldPos?.dst(ship.position) ?: Float.MAX_VALUE) < WorldScale.PORT_SAFE_RADIUS

    /** That harbour is no safe water for them, and for a squadron on its way in no other is one either. For
     *  everybody else they are all what they always were. */
    fun hasNoRefuge(raid: PirateRaid, ship: AiShip): Boolean =
        isInTheThick(raid, ship) || raid.reliefUnderWay && ship.role == AiShipRole.MILITARY && raid.holds(ship)
}
