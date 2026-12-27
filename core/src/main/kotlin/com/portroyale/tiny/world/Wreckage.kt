package com.portroyale.tiny.world

import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.Good

/** How long what is left of a ship floats. Five minutes at ordinary speed, and then the sea is as empty as
 *  it was: nothing is allowed to gather on it for good. */
const val WRECK_FLOATS_SECONDS = 5 * 60f
/** How near the player has to sail: over it, as near as makes no difference. */
const val SALVAGE_RADIUS = 20f
/** How near any other ship has to pass to stop for it, and how long it is before anybody does. The sea
 *  lanes are narrow and the ships on them many: with twice the reach and no wait, two cargoes in three
 *  were gone before the player could have got there. As it is, it is fewer than half. */
private const val PASSING_RADIUS = 10f
private const val SETTLES_SECONDS = 60f
/** What floats up out of a hold. */
private const val CARGO_LEAST = 1
private const val CARGO_MOST = 3
private const val PLUNDER_MOST = 2
/** How often a pirate had something aboard worth fishing out, and a merchantman somebody. */
private const val PLUNDER_CHANCE = 0.5f
private const val SAILOR_CHANCE = 0.34f

/** What is left on the water where the ship called [of] went down: planks, and sometimes something of
 *  worth among them. [sailorFor] is the port somebody clinging to them wants to be taken to, "" for
 *  nobody; [sunkBy] is the id of the ship of the world that sank her, 0 for none. */
class Wreck(
    val position: Vector2,
    val of: String,
    var good: Good? = null,
    var units: Int = 0,
    var sailorFor: String = "",
    val sunkBy: Int = 0,
    var secondsLeft: Float = WRECK_FLOATS_SECONDS,
    /** The player has been told that there is no room for it, and need not be told again. */
    var refused: Boolean = false
) {
    val hasCargo: Boolean get() = good != null && units > 0
    val isWorthStoppingFor: Boolean get() = hasCargo || sailorFor.isNotEmpty()
}

/**
 * What the sea gives back. The only finds there are lie where a ship went down: part of a merchantman's
 * cargo, a sailor of hers, something of what a pirate had taken.
 *
 * There used to be thirty places with a chest or a bottle or a castaway, scattered at random and to be
 * seen by nobody until they were sailed over. A find has a cause now, and can be seen from afar.
 *
 * It does not gather. After [WRECK_FLOATS_SECONDS] it is gone, and before that whoever sails by may have
 * fished it out: any ship of the world but the one that sank her, who had her chance. The captains of
 * the player leave it alone, being paid to keep to their route.
 */
class Wreckage(private val world: GameWorld, private val events: WorldEvents) {

    val afloat = mutableListOf<Wreck>()

    /** One of the ships of the world has gone down. [hold] is a merchantman's cargo as she sank. */
    fun left(ship: AiShip, hold: Good?, by: AiShip?) {
        val wreck = Wreck(ship.position.cpy(), ship.called, sunkBy = by?.id ?: 0)
        when (ship.role) {
            AiShipRole.TRADE -> {
                wreck.load(hold, CARGO_MOST)
                if (GameRandom.nextFloat() < SAILOR_CHANCE) wreck.sailorFor = homeOf(ship)
            }
            AiShipRole.PIRATE -> if (GameRandom.nextFloat() < PLUNDER_CHANCE) wreck.load(GameRandom.pick(Good.entries), PLUNDER_MOST)
            AiShipRole.MILITARY -> Unit
        }
        afloat += wreck
    }

    /** The ship of one of the player's captains has gone down [at] this place, with whatever was in her. */
    fun leftByCaptain(captain: Captain, at: Vector2, by: AiShip?) {
        val wreck = Wreck(at.cpy(), "the ship of ${captain.name}", sunkBy = by?.id ?: 0)
        if (captain.cargoUnits > 0) wreck.load(captain.cargoGood, CARGO_MOST.coerceAtMost(captain.cargoUnits))
        afloat += wreck
    }

    private fun Wreck.load(what: Good?, most: Int) {
        if (what == null) return
        good = what
        units = GameRandom.nextIntInclusive(CARGO_LEAST, most)
    }

    private fun homeOf(ship: AiShip): String =
        world.ports.minByOrNull { it.approachPoint.dst(ship.anchor) }?.port?.name ?: ""

    fun update(delta: Float) {
        if (afloat.isEmpty()) return
        val each = afloat.iterator()
        while (each.hasNext()) {
            val wreck = each.next()
            wreck.secondsLeft -= delta
            if (wreck.secondsLeft <= 0f || fishedOut(wreck)) each.remove()
        }
    }

    private fun fishedOut(wreck: Wreck): Boolean {
        if (!wreck.isWorthStoppingFor) return false
        if (!world.playerInPort && world.shipPosition.dst(wreck.position) <= SALVAGE_RADIUS) return foundByPlayer(wreck)
        if (wreck.secondsLeft > WRECK_FLOATS_SECONDS - SETTLES_SECONDS) return false
        val finder = world.aiShips.firstOrNull {
            it.id != wreck.sunkBy && it.position.dst(wreck.position) <= PASSING_RADIUS && !world.fights.holds(it)
        } ?: return false
        events.salvaged(finder, wreck.good)
        return true
    }

    /** What the player can use is taken, and the rest stays where it is: a second sailor waits for the
     *  berth of the first, and cargo for room in the hold. Planks alone are nobody's business. */
    private fun foundByPlayer(wreck: Wreck): Boolean {
        val finds = ArrayList<String>()
        var icon: ToastIcon? = null
        val good = wreck.good
        if (good != null && wreck.units > 0) {
            val taken = world.player.takeAboard(good, wreck.units)
            wreck.units -= taken
            if (taken > 0) {
                finds += "You fish $taken ${good.displayName} out of what is left of ${wreck.of}."
                icon = ToastIcon.Cargo(good)
            } else if (!wreck.refused) {
                wreck.refused = true
                finds += "${good.displayName} floats among what is left of ${wreck.of}, but your hold is full."
                icon = ToastIcon.Cargo(good)
            }
        }
        if (wreck.sailorFor.isNotEmpty() && world.takePassenger(wreck.sailorFor)) {
            finds += "A half-drowned sailor of ${wreck.of} is pulled aboard, and begs to be taken home to ${wreck.sailorFor}."
            icon = icon ?: ToastIcon.Castaway
            wreck.sailorFor = ""
        }
        if (finds.isNotEmpty()) events.toast(finds.joinToString(" "), icon ?: ToastIcon.Castaway)
        return false // the planks stay
    }
}
