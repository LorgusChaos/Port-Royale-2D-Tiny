package com.portroyale.tiny.world

import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.factions.Faction

/** How long it is before the loss of a ship is made good: a pirate is soon found, a trader or a warship has
 *  to be fitted out. */
private const val PIRATE_LEAST_SECONDS = 3 * 60f
private const val PIRATE_MOST_SECONDS = 5 * 60f
private const val OTHERS_LEAST_SECONDS = 5 * 60f
private const val OTHERS_MOST_SECONDS = 10 * 60f
/** How often a new pirate comes from over the horizon rather than out of the lair. */
private const val FROM_AFAR_CHANCE = 0.5f
/** How far inside the edge of the chart that is, and how far down its two seaward sides there is nothing
 *  but ocean beyond: north of the Antilles and east of them. */
private const val HORIZON_INSET = 20f
private const val OPEN_NORTH_FROM = 0.5f
private const val OPEN_EAST_FROM = 0.3f
private const val HORIZON_ATTEMPTS = 4

/** A ship that is to take the place of one that is gone, and in how many seconds. [home] is where the lost
 *  one lived. */
class Newcomer(val role: AiShipRole, val faction: Faction?, val home: Vector2, var secondsLeft: Float)

/**
 * Who comes in the place of the ships that are lost.
 *
 * There used to be a new one the same moment, and a pirate in the middle of the sea at that: sinking one
 * changed nothing for anybody. Now the water a ship is gone from stays clear for some minutes, and
 * whoever comes instead has to come from somewhere - a harbour of her own flag, the pirates' lair, or
 * from beyond the edge of the chart.
 */
class Newcomers(private val world: GameWorld) {

    val awaited = mutableListOf<Newcomer>()

    fun takePlaceOf(lost: AiShip) {
        val seconds = if (lost.role == AiShipRole.PIRATE) GameRandom.nextFloat(PIRATE_LEAST_SECONDS, PIRATE_MOST_SECONDS)
            else GameRandom.nextFloat(OTHERS_LEAST_SECONDS, OTHERS_MOST_SECONDS)
        awaited += Newcomer(lost.role, lost.faction, lost.anchor.cpy(), seconds)
    }

    fun update(delta: Float) {
        for (newcomer in awaited) newcomer.secondsLeft -= delta
        // One that cannot come just now - no course to be had this frame - comes the next.
        awaited.removeAll { it.secondsLeft <= 0f && comes(it) }
    }

    private fun comes(newcomer: Newcomer): Boolean {
        val flag = newcomer.faction
        when (newcomer.role) {
            AiShipRole.TRADE -> world.merchantmen.fitOutAgain(flag, newcomer.home)
            AiShipRole.MILITARY -> {
                val harbours = world.ports.filter { it.port.faction == flag }
                if (flag == null || harbours.isEmpty()) return true
                val home = GameRandom.pick(harbours)
                val ship = world.commission(AiShipFactory.military(flag, home.approachPoint.cpy()))
                ship.anchor = home.approachPoint.cpy()
                world.merchantmen.inPort += ShipInPort(ship, home, PortStay.roll())
            }
            AiShipRole.PIRATE -> return pirateComes()
        }
        return true
    }

    private fun pirateComes(): Boolean {
        val ground = world.pickCruisingGround()
        val from = if (ground != null && GameRandom.nextFloat() < FROM_AFAR_CHANCE) fromAfar(ground) else null
        if (from == null && world.routeBudget <= 0) return false
        val at = from ?: world.pirateBerth()
        val ship = world.commission(AiShipFactory.pirate(at.cpy()))
        ship.anchor = at.cpy()
        ship.cruisingGround = ground
        world.aiShips += ship
        return true
    }

    /** Somewhere on the open sides of the chart from which there is a way to [ground]; null if none was
     *  found, or there is no course left to ask for this frame. */
    private fun fromAfar(ground: Vector2): Vector2? {
        repeat(HORIZON_ATTEMPTS) {
            val mark = if (GameRandom.nextFloat() < 0.5f) {
                Vector2(GameRandom.nextFloat(OPEN_NORTH_FROM, 1f) * MapProjection.MAP_WIDTH, MapProjection.MAP_HEIGHT - HORIZON_INSET)
            } else {
                Vector2(MapProjection.MAP_WIDTH - HORIZON_INSET, GameRandom.nextFloat(OPEN_EAST_FROM, 1f) * MapProjection.MAP_HEIGHT)
            }
            if (!world.worldMap.isWater(mark.x, mark.y)) return@repeat
            if (!world.routeTo(mark, ground).isNullOrEmpty()) return mark
        }
        return null
    }
}
