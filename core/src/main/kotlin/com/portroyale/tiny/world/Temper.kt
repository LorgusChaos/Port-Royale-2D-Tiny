package com.portroyale.tiny.world

import com.badlogic.gdx.math.MathUtils
import com.portroyale.tiny.diagnostics.GameRandom

/** The part of her hull at which the most cautious captain has had enough, and the boldest. */
private const val CAUTIOUS_BREAKS_OFF = 0.5f
private const val BOLD_BREAKS_OFF = 0.2f
/** How long the captain quickest to tire stays after a prize, and the one who never lets go. */
private const val SHORT_CHASE_SECONDS = 30f
private const val LONG_CHASE_SECONDS = 120f
/** How long each goes on without gaining on her, against the ordinary [Encounters.CHASE_STALL_SECONDS]. */
private const val LEAST_PATIENCE = 0.6f
private const val MOST_PATIENCE = 1.4f
/** What each makes of the odds, against what the hulls and the trade of the ship would say. */
private const val LEAST_APPETITE = 0.5f
private const val MOST_APPETITE = 1.5f
/** Below this a captain thinks twice before falling on a ship that is a match for theirs. */
private const val CAUTIOUS_BELOW = 0.4f
/** From here on a trait is marked enough to be talked of ashore, one way or the other. */
private const val MARKED_ABOVE = 0.65f
private const val MARKED_BELOW = 0.35f

/**
 * What a ship's captain is like, in two traits from 0 to 1, given when she is fitted out and hers until
 * she sinks.
 *
 * [boldness] says whom she falls on, and how badly she has to be hurt before she breaks off.
 * [persistence] says how long she stays after a ship that runs. They are rolled apart, and that is
 * what makes one pirate different from the next: some fall on anything that sails and soon tire of it,
 * some seldom attack and never let go.
 */
data class Temper(val boldness: Float, val persistence: Float) {

    /** She breaks off a fight once no more than this part of her hull is left. */
    val breaksOffAt: Float get() = MathUtils.lerp(CAUTIOUS_BREAKS_OFF, BOLD_BREAKS_OFF, boldness)

    /** The longest she stays after a ship, whether she gains on her or not. */
    val chaseSeconds: Float get() = MathUtils.lerp(SHORT_CHASE_SECONDS, LONG_CHASE_SECONDS, persistence)

    val patience: Float get() = MathUtils.lerp(LEAST_PATIENCE, MOST_PATIENCE, persistence)

    val appetite: Float get() = MathUtils.lerp(LEAST_APPETITE, MOST_APPETITE, boldness)

    val isCautious: Boolean get() = boldness < CAUTIOUS_BELOW

    /** The same captain with others of the same trade about: nobody in a band hangs back like one alone. */
    fun inCompany(): Temper = copy(boldness = (1f + boldness) / 2f)

    /** What is said of her ashore; null of one there is nothing much to say about. */
    fun reputation(): String? {
        val chase = when {
            persistence > MARKED_ABOVE -> "never gives up a chase"
            persistence < MARKED_BELOW -> "soon tires of a chase"
            else -> null
        }
        return when {
            boldness > MARKED_ABOVE -> "She falls on anything that sails" + (chase?.let { ", and $it." } ?: ".")
            boldness < MARKED_BELOW -> "She picks her prey with care" + (chase?.let { ", and $it." } ?: ".")
            chase != null -> "She $chase."
            else -> null
        }
    }

    companion object {
        /** Neither one thing nor the other: what a ship has that nobody gave a temper. */
        val EVEN = Temper(0.5f, 0.5f)

        fun roll(): Temper = Temper(GameRandom.nextFloat(), GameRandom.nextFloat())
    }
}
