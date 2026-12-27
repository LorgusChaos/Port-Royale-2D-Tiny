package com.portroyale.tiny.world

import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.economy.Market
import com.portroyale.tiny.economy.TownSize

/** What a town's walls stand and how many batteries fire from them, by its size. */
private const val WALLS_SMALL = 500
private const val WALLS_MEDIUM = 550
private const val WALLS_LARGE = 600
private const val BATTERIES_SMALL = 1
private const val BATTERIES_MEDIUM = 2
private const val BATTERIES_LARGE = 3
/** A town that has rebuilt after a raid has walls half as strong again, and a battery more. */
private const val NEW_WALLS = 1.5f
/** What one battery does to a hull. A pirate's is 50 to 150, and a warship's broadside 18 to 30. */
private const val SHOT_LEAST = 4
private const val SHOT_MOST = 9
/** How far apart along the waterfront the batteries stand, and how far down towards the quay. */
private const val BATTERY_SPACING = 9f
private const val WATERFRONT = 0.4f
private const val WATERFRONT_MOST = 8f

/** The walls of [town] while pirates are firing on them, and the guns on them. */
class Fort(val town: ResolvedPort, val walls: Int, val guns: Int, var left: Int = walls) {

    val batteries: List<Battery> = List(guns) { Battery(this, (it - (guns - 1) / 2f) * BATTERY_SPACING) }

    companion object {
        /** The fort of [town] as it stands today. [warships] are those the siege has caught in the harbour: each
         *  is as good as a battery. */
        fun of(town: ResolvedPort, newWalls: Boolean, warships: Int): Fort {
            val size = Market.townSize(town.port.name)
            val walls = when (size) {
                TownSize.SMALL -> WALLS_SMALL
                TownSize.MEDIUM -> WALLS_MEDIUM
                TownSize.LARGE -> WALLS_LARGE
            }
            val guns = when (size) {
                TownSize.SMALL -> BATTERIES_SMALL
                TownSize.MEDIUM -> BATTERIES_MEDIUM
                TownSize.LARGE -> BATTERIES_LARGE
            }
            return Fort(town, if (newWalls) (walls * NEW_WALLS).toInt() else walls, guns + warships + if (newWalls) 1 else 0)
        }
    }
}

/** One battery of a fort: one more fighter, that does not move and does not run. All of them stand behind the
 *  same walls. */
class Battery(val fort: Fort, along: Float) : Fighter() {
    override val position: Vector2 = Vector2(fort.town.approachPoint).sub(fort.town.worldPos).let { toQuay ->
        val down = (toQuay.len() * WATERFRONT).coerceAtMost(WATERFRONT_MOST)
        toQuay.nor()
        Vector2(fort.town.worldPos).mulAdd(toQuay, down).add(-toQuay.y * along, toQuay.x * along)
    }
    override val headingDeg: Float get() = 0f
    override val hull: Int get() = fort.left
    override val maxHull: Int get() = fort.walls
    override val minDamage: Int get() = SHOT_LEAST
    override val maxDamage: Int get() = SHOT_MOST
    override val maneuverability: Int get() = 0
    override val breaksOffAt: Float get() = -1f
    override val called: String get() = "the fort of ${fort.town.port.name}"
    override val kind: String get() = "fort"
    override fun hurt(damage: Int) {
        fort.left = (fort.left - damage).coerceAtLeast(0)
    }
}
