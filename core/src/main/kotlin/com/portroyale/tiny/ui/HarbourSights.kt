package com.portroyale.tiny.ui

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.economy.Captain
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.world.Helm
import com.portroyale.tiny.world.ResolvedPort
import kotlin.math.abs

/** How long a ship takes to fade into a town, or out of it. */
private const val FADE_SECONDS = 0.8f
/** And the whole of its going in: it comes round to the town first, as solid as ever. */
private const val ENTER_SECONDS = 0.4f + FADE_SECONDS
/** How much of the way to the town it makes in that time: enough to be going in, not so much that
 *  it is seen sailing over the roofs. */
private const val LAST_STRETCH = 0.6f
/** By when the bow is on the town, however far round it had to come. */
private const val COME_ABOUT_SECONDS = 0.6f
/** Degrees a second at the least. A few degrees off are put right at once, not drawn out. */
private const val LEAST_TURN_RATE = 90f
/** This near the middle of the town there is no telling which way it lies: the ship holds its course. */
private const val AT_THE_QUAY = 10f
/** Two seconds, as it first was, went by too fast to be read (the author's test of M17a). */
private const val LANDED_SECONDS = 4f
private const val LANDED_SIZE_PX = 34f
private const val LANDED_RISE_PX = 26f
/** From one picture to the next when two are up over a town at once, in widths of a picture. */
private const val LANDED_SPACING = 1.1f
/** Over the roofs of the painted town, in world units. */
private const val LANDED_HEIGHT = 16f

/**
 * What is to be seen of the coming and going of traders: a ship turns in to the town and fades,
 * the good it landed rises over the roofs for a moment, and a ship coming out fades into view.
 *
 * Pictures only. Whether a ship is in port, and for how long, is the world's business (Merchantmen,
 * Captain.isInPort); this is told, and keeps nothing anyone else needs. It runs on real seconds, so
 * it looks the same at every speed, and stands still with the sea.
 */
class HarbourSights {

    /**
     * A ship on its way in, sailing on for a moment after the world has taken it off the sea.
     *
     * It goes the way its bow points, and the bow comes round to the town: a ship is taken off beside
     * the harbour mark, which is in the water, and the town is ashore, more often than not well off
     * the bow. The picture used to be drawn straight across to it with the bow where it was, and ships
     * went into port sideways.
     */
    internal class GoingIn(
        val ship: Any, val spritePath: String, val width: Float,
        val at: Vector2, private val town: Vector2, var headingDeg: Float, private val spriteTurn: Float
    ) {
        private val reach = at.dst(town)
        private val speed = maxOf(reach, AT_THE_QUAY) * LAST_STRETCH / ENTER_SECONDS
        private val turnRate = maxOf(LEAST_TURN_RATE, abs(offTheBow()) / COME_ABOUT_SECONDS)
        private var age = 0f

        val rotation: Float get() = headingDeg + spriteTurn
        val alpha: Float get() = ((ENTER_SECONDS - age) / FADE_SECONDS).coerceIn(0f, 1f)
        val isIn: Boolean get() = age >= ENTER_SECONDS

        /** How far round the town lies from the way the ship is heading, -180 to 180. */
        fun offTheBow(): Float =
            Helm.shortestTurn(headingDeg, MathUtils.atan2(town.y - at.y, town.x - at.x) * MathUtils.radDeg)

        fun sail(delta: Float) {
            age += delta
            if (reach > AT_THE_QUAY) headingDeg += offTheBow().coerceIn(-turnRate * delta, turnRate * delta)
            at.add(MathUtils.cosDeg(headingDeg) * speed * delta, MathUtils.sinDeg(headingDeg) * speed * delta)
        }
    }

    /** [place] is where the picture stands when goods are landed faster than they fade: 0 is over
     *  the middle of the town, the next ones by turns to the right and to the left of it. */
    internal class Landed(val port: ResolvedPort, val good: Good, private val place: Int) {
        var age = 0f

        /** How far from the middle, in pictures. */
        val aside: Int get() = if (place % 2 == 1) (place + 1) / 2 else -place / 2

        fun stands(at: Int): Boolean = place == at
    }

    internal val goingIn = mutableListOf<GoingIn>()
    internal val landed = mutableListOf<Landed>()
    /** Ships on their way out, a trader or a captain, and how long they have been in view. */
    private val comingOut = HashMap<Any, Float>()
    private val captainsInPort = HashMap<Captain, Boolean>()
    /** How each captain's ship was last heading at sea: by the time it is seen to be in port, its
     *  clock is already on the next leg, and the way it would point is the way out again. */
    private val lastHeading = HashMap<Captain, Float>()

    /** [ship] goes into [town] from where it was last seen, heading [headingDeg]. [spriteTurn] is what
     *  its picture is turned by on top of that. */
    fun goesIn(ship: Any, spritePath: String, width: Float, from: Vector2, town: Vector2, headingDeg: Float, spriteTurn: Float) {
        goingIn += GoingIn(ship, spritePath, width, from.cpy(), town.cpy(), headingDeg, spriteTurn)
    }

    fun comesOut(ship: Any) {
        // At twenty times the speed it may be out again before it has been seen to go in.
        goingIn.removeAll { it.ship === ship }
        comingOut[ship] = 0f
    }

    fun lands(port: ResolvedPort, good: Good) {
        val here = landed.filter { it.port === port }
        landed += Landed(port, good, generateSequence(0) { it + 1 }.first { place -> here.none { it.stands(place) } })
    }

    /** A captain's voyage is a clock, not a ship in the world, so nobody announces that it has made
     *  port: it is noticed here, from one frame to the next. The first look only takes note. */
    fun watch(
        captain: Captain, inPort: Boolean, spritePath: String, width: Float, at: Vector2, town: Vector2,
        headingDeg: Float, spriteTurn: Float
    ) {
        val before = captainsInPort.put(captain, inPort)
        if (inPort && before == false) goesIn(captain, spritePath, width, at, town, lastHeading[captain] ?: headingDeg, spriteTurn)
        if (!inPort && before == true) comesOut(captain)
        if (!inPort) lastHeading[captain] = headingDeg
    }

    /** [captain] has no ship at sea any more. The next one he is given starts from port, and is not to
     *  be seen going into it. */
    fun forget(captain: Captain) {
        captainsInPort.remove(captain)
        lastHeading.remove(captain)
        comingOut.remove(captain)
    }

    /** How much of a ship is to be seen: 1 for any that did not just come out of port. */
    fun alphaOf(ship: Any): Float = comingOut[ship]?.let { it / FADE_SECONDS } ?: 1f

    fun update(delta: Float) {
        goingIn.forEach { it.sail(delta) }
        goingIn.removeAll { it.isIn }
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
        lastHeading.clear()
    }

    fun drawGoingIn(batch: SpriteBatch) {
        for (ship in goingIn) {
            val texture = ShipArt.texture(ship.spritePath)
            val height = ship.width * (texture.height.toFloat() / texture.width.toFloat())
            batch.color = Color(1f, 1f, 1f, ship.alpha)
            batch.draw(
                texture,
                ship.at.x - ship.width / 2f, ship.at.y - height / 2f,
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
                cargo.port.worldPos.x - size / 2f + cargo.aside * size * LANDED_SPACING,
                cargo.port.worldPos.y + LANDED_HEIGHT + LANDED_RISE_PX * perPixel * gone,
                size, size
            )
        }
        batch.color = Color.WHITE
    }
}
