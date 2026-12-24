package com.portroyale.tiny.ui

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.world.ResolvedPort

/** How long a ship takes to fade into a town, or out of it. */
private const val FADE_SECONDS = 0.8f
/** How much of the way to the town it still makes while it fades: enough to be going in, not so
 *  much that it is seen sailing over the roofs. */
private const val LAST_STRETCH = 0.6f
private const val LANDED_SECONDS = 2f
private const val LANDED_SIZE_PX = 34f
private const val LANDED_RISE_PX = 26f
/** Over the roofs of the painted town, in world units. */
private const val LANDED_HEIGHT = 16f

/**
 * What is to be seen of the coming and going of traders: a ship slides in to the town and fades,
 * the good it landed rises over the roofs for a moment, and a ship coming out fades into view.
 *
 * Pictures only. Whether a ship is in port, and for how long, is the world's business (Merchantmen,
 * Captain.isInPort); this is told, and keeps nothing anyone else needs. It runs on real seconds, so
 * it looks the same at every speed, and stands still with the sea.
 */
class HarbourSights {

    private class GoingIn(
        val spritePath: String, val width: Float, val from: Vector2, val to: Vector2, val rotation: Float
    ) {
        var age = 0f
    }

    private class Landed(val port: ResolvedPort, val good: Good) {
        var age = 0f
    }

    private val goingIn = mutableListOf<GoingIn>()
    private val landed = mutableListOf<Landed>()
    /** Ships on their way out, a trader or a captain, and how long they have been in view. */
    private val comingOut = HashMap<Any, Float>()
    private val captainsInPort = HashMap<Captain, Boolean>()
    /** How each captain's ship was last heading at sea: by the time it is seen to be in port, its
     *  clock is already on the next leg, and the way it would point is the way out again. */
    private val lastRotation = HashMap<Captain, Float>()

    /** [rotation] is the sprite's own, as it was last drawn at sea. */
    fun goesIn(spritePath: String, width: Float, from: Vector2, town: Vector2, rotation: Float) {
        goingIn += GoingIn(spritePath, width, from.cpy(), town.cpy(), rotation)
    }

    fun comesOut(ship: Any) {
        comingOut[ship] = 0f
    }

    fun lands(port: ResolvedPort, good: Good) {
        landed += Landed(port, good)
    }

    /** A captain's voyage is a clock, not a ship in the world, so nobody announces that it has made
     *  port: it is noticed here, from one frame to the next. The first look only takes note. */
    fun watch(captain: Captain, inPort: Boolean, spritePath: String, width: Float, at: Vector2, town: Vector2, rotation: Float) {
        val before = captainsInPort.put(captain, inPort)
        if (inPort && before == false) goesIn(spritePath, width, at, town, lastRotation[captain] ?: rotation)
        if (!inPort && before == true) comesOut(captain)
        if (!inPort) lastRotation[captain] = rotation
    }

    /** How much of a ship is to be seen: 1 for any that did not just come out of port. */
    fun alphaOf(ship: Any): Float = comingOut[ship]?.let { it / FADE_SECONDS } ?: 1f

    fun update(delta: Float) {
        goingIn.forEach { it.age += delta }
        goingIn.removeAll { it.age >= FADE_SECONDS }
        landed.forEach { it.age += delta }
        landed.removeAll { it.age >= LANDED_SECONDS }
        comingOut.entries.forEach { it.setValue(it.value + delta) }
        comingOut.entries.removeAll { it.value >= FADE_SECONDS }
    }

    fun clear() {
        goingIn.clear()
        landed.clear()
        comingOut.clear()
        captainsInPort.clear()
        lastRotation.clear()
    }

    fun drawGoingIn(batch: SpriteBatch) {
        for (ship in goingIn) {
            val gone = ship.age / FADE_SECONDS
            val x = ship.from.x + (ship.to.x - ship.from.x) * gone * LAST_STRETCH
            val y = ship.from.y + (ship.to.y - ship.from.y) * gone * LAST_STRETCH
            val texture = ShipArt.texture(ship.spritePath)
            val height = ship.width * (texture.height.toFloat() / texture.width.toFloat())
            batch.color = Color(1f, 1f, 1f, 1f - gone)
            batch.draw(
                texture,
                x - ship.width / 2f, y - height / 2f,
                ship.width / 2f, height / 2f,
                ship.width, height,
                1f, 1f,
                ship.rotation,
                0, 0, texture.width, texture.height,
                false, false
            )
        }
        batch.color = Color.WHITE
    }

    /** The goods just landed, over the towns whose news reaches the player ([inReach]). [perPixel]
     *  is world units to a screen pixel, so the picture is the same size at any zoom. */
    fun drawLanded(batch: SpriteBatch, inReach: Set<ResolvedPort>, perPixel: Float) {
        val size = LANDED_SIZE_PX * perPixel
        for (cargo in landed) {
            if (cargo.port !in inReach) continue
            val gone = cargo.age / LANDED_SECONDS
            batch.color = Color(1f, 1f, 1f, ((1f - gone) * 3f).coerceAtMost(1f))
            batch.draw(
                IconFactory.iconFor(cargo.good),
                cargo.port.worldPos.x - size / 2f,
                cargo.port.worldPos.y + LANDED_HEIGHT + LANDED_RISE_PX * perPixel * gone,
                size, size
            )
        }
        batch.color = Color.WHITE
    }
}
