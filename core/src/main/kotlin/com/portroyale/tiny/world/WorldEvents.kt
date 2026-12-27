package com.portroyale.tiny.world

import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.economy.Good

/**
 * What the world tells the player. The game implements it and turns each call into a window, a
 * sound or a screen; [GameWorld] never sees any of those, which is what lets a test run the world
 * without a window.
 *
 * Calls are synchronous and made at the moment the thing happens - the same place the game used
 * to show its toast directly. A queue drained after the world's update would shift that moment,
 * and the move out of PortRoyaleGame is meant to change nothing the player can see.
 */
interface WorldEvents {
    fun toast(message: String, icon: ToastIcon)

    /** A ship came alongside without having hunted the player down: the player chooses. The game
     *  answers with [GameWorld.startAiCombat] or [GameWorld.declineEncounter]. */
    fun offerEncounter(ship: AiShip)

    /** The world has committed to a fight with [ship] (see [GameWorld.startAiCombat]): the game
     *  opens the battle. */
    fun startCombat(ship: AiShip)
    /** The player's ship has made [port] (see [GameWorld.arriveAtPort]): the game opens the port. */
    fun arrivedAtPort(port: ResolvedPort)

    /** A trader has gone into [port] and is out of sight until [shipLeftPort]. For the picture
     *  only, like the two below: a world nobody is watching has no use for them. */
    fun shipEnteredPort(ship: AiShip, port: ResolvedPort) {}

    fun shipLeftPort(ship: AiShip) {}

    /** A merchantman has landed its lot of [good] in [port], where it is cheaper for it. */
    fun cargoLanded(port: ResolvedPort, good: Good) {}

    /** [from] has given [at] a broadside, and hit her or not. For the eye and the ear, like the next two. */
    fun broadside(from: Fighter, at: Fighter, hit: Boolean) {}

    /** A ship that looks like [spritePath] is going down where she was, bow at [headingDeg]. */
    fun wentDown(spritePath: String, position: Vector2, headingDeg: Float) {}

    /** [finder] has stopped for what was left of a ship: some [good], or only a sailor. */
    fun salvaged(finder: AiShip, good: Good?) {}
}

/** The picture beside a toast. The world only names it; the textures belong to the game
 *  (IconFactory), and the world must not load one. */
sealed interface ToastIcon {
    data object Coin : ToastIcon
    data object Bottle : ToastIcon
    data object Castaway : ToastIcon
    /** Named after the pictures, not the news: raids borrowed the ledger's debt mark for "pirate
     *  activity reported" and the property mark for the navy's answer and the all-clear. */
    data object Debt : ToastIcon
    data object Property : ToastIcon
    data object Warehouse : ToastIcon
    /** A good's own icon, for anything that hands the player cargo. */
    data class Cargo(val good: Good) : ToastIcon

    /** What a save calls this picture. */
    val key: String
        get() = if (this is Cargo) "$CARGO_KEY${good.name}" else PLAIN.entries.first { it.value == this }.key

    companion object {
        private const val CARGO_KEY = "Cargo:"
        private val PLAIN: Map<String, ToastIcon> = mapOf(
            "Coin" to Coin, "Bottle" to Bottle, "Castaway" to Castaway, "Debt" to Debt,
            "Property" to Property, "Warehouse" to Warehouse
        )

        /** The picture a save called [key]; the property mark for one this build does not know. */
        fun of(key: String): ToastIcon = PLAIN[key]
            ?: Good.entries.firstOrNull { "$CARGO_KEY${it.name}" == key }?.let { Cargo(it) }
            ?: Property
    }
}
