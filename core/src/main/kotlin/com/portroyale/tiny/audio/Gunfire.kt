package com.portroyale.tiny.audio

/** As loud as other people's guns get, against the player's own, and how far off that is still so. */
private const val LOUDEST = 0.8f
private const val CLOSE_BY = 60f
/** Beyond this they are not heard at all: the better part of a minute's sail. */
private const val OUT_OF_EARSHOT = 400f
/** The same ship is not heard again sooner than this, in real seconds: as long as it takes her to load at
 *  ordinary speed, so that at five times the speed a fight is a shot or two and not a drum roll. */
private const val SAME_SHIP_SECONDS = 4f
/** Nor two different ones together: it would only be one loud noise. */
private const val ANY_SHIP_SECONDS = 0.12f
private const val NEVER = Float.NEGATIVE_INFINITY

/**
 * What the player hears of the fights they are not in: nearer is louder. The sound itself is never sped up,
 * whatever the speed of the game.
 *
 * Real seconds, counted while the sea is moving. Only the rule is kept here, and [AudioManager] makes the
 * noise, so that a test can listen without a sound card.
 */
class Gunfire {
    private var now = 0f
    private var lastAny = NEVER
    private val lastBy = HashMap<Any, Float>()

    fun update(delta: Float) {
        now += delta
        lastBy.entries.removeAll { now - it.value >= SAME_SHIP_SECONDS }
    }

    /** How loud a broadside from [ship], [distance] off, is to be: 0 for one that is not heard. */
    fun volumeOf(ship: Any, distance: Float): Float {
        if (distance >= OUT_OF_EARSHOT || ship in lastBy || now - lastAny < ANY_SHIP_SECONDS) return 0f
        lastBy[ship] = now
        lastAny = now
        val near = ((OUT_OF_EARSHOT - distance) / (OUT_OF_EARSHOT - CLOSE_BY)).coerceAtMost(1f)
        return LOUDEST * near * near
    }

    fun clear() {
        lastBy.clear()
        lastAny = NEVER
    }
}
