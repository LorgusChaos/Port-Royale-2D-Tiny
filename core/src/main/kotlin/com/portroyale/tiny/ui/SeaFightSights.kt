package com.portroyale.tiny.ui

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.world.AiShip
import com.portroyale.tiny.world.Battery
import com.portroyale.tiny.world.Fighter
import com.portroyale.tiny.world.GameWorld
import com.portroyale.tiny.world.WRECK_FLOATS_SECONDS
import com.portroyale.tiny.world.Wreck
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/** Guns to a broadside, how far along her they stand, and how raggedly they go off. */
private const val GUNS = 5
private const val GUN_DECK_REACH = 5f
private const val RAGGED_SECONDS = 0.34f
/** And to a battery of a fort. */
private const val BATTERY_GUNS = 3
/** One ship's broadsides are drawn no oftener than this, however fast the sea is running. */
private const val LEAST_BETWEEN_BROADSIDES = 1f
private const val FLASH_SECONDS = 0.12f
private const val SMOKE_SECONDS = 2.6f
private const val BALL_SECONDS = 0.45f
private const val SPLASH_SECONDS = 0.7f
private const val SPARKS_SECONDS = 0.6f
/** A ship under half her hull smokes, thickly while she is under fire. */
private const val SMOKES_BELOW = 0.5f
private const val BURNS_BELOW = 0.34f
private const val SMOKE_EVERY_FIGHTING = 0.15f
private const val SMOKE_EVERY_SAILING = 0.4f
private const val SINKING_SECONDS = 2.2f
/** What is left of her shows as she goes, and goes itself in the end as quietly. */
private const val WRECK_SHOWS_AFTER = 1.4f
private const val WRECK_FADE_SECONDS = 1f
private const val WRECK_SINKS_SECONDS = 12f
private const val WRECK_WIDTH = 19f
private const val PLANKS_WIDTH = 15f
private const val WRECK_LEAST_PX = 15f
private const val HULL_BAR_WIDTH = 11f
private const val HULL_BAR_LEAST_PX = 24f
private const val HULL_BAR_HEIGHT_PX = 4f
private const val HULL_BAR_ABOVE = 16f
/** Once a ship is this few pixels wide there is no more to be seen of a fight than that there is one. */
private const val FAR_OFF_SHIP_PX = 9f
private const val SHIP_WIDTH = 13f
private const val BATTLE_MARK_PX = 30f
/** Ships this near each other are in one fight, as far as the mark is concerned. */
private const val ONE_FIGHT = 110f
private const val SALVAGED_SECONDS = 2.5f
private const val SALVAGED_PX = 30f
private const val SALVAGED_RISE_PX = 24f
private const val DISC_SIZE = 64

/** How far from the middle of a town its houses go, across and up, and where the middle of them is above the
 *  town's own point on the chart. */
private const val TOWN_ACROSS = 15f
private const val TOWN_UP = 7f
private const val ROOFS_ABOVE = 6f
/** What is left of the walls is shown over the roofs. */
private const val WALLS_BAR_ABOVE = 25f
private const val WALLS_BAR_WIDTH = 26f
private const val WALLS_BAR_LEAST_PX = 56f
private const val WALLS_BAR_HEIGHT_PX = 6f
/** A plundered town smokes from three places, and from fewer as it is rebuilt. */
private val TOWN_FIRES = listOf(Vector2(-10f, 6f), Vector2(9f, 9f), Vector2(1f, 3f))
private const val TOWN_SMOKE_EVERY = 0.08f
private const val TOWN_SMOKE_SECONDS = 4.6f
/** A flame outlives the next one from the same place by this much, so that the fire flickers and does not blink. */
private const val TOWN_FLAME_OVERLAP = 2.2f
/** Below this much of the damage left it only smokes. */
private const val TOWN_BURNS_ABOVE = 0.35f

private val WHITE_SMOKE = Color(0.93f, 0.92f, 0.89f, 1f)
private val BLACK_SMOKE = Color(0.27f, 0.25f, 0.24f, 1f)
private val DUST = Color(0.62f, 0.55f, 0.47f, 1f)
/** Lighter than a ship's, or it would be lost against the woods behind the town. */
private val TOWN_SMOKE = Color(0.5f, 0.47f, 0.45f, 1f)
private val FLASH = Color(1f, 0.77f, 0.36f, 1f)
private val FIRE = Color(1f, 0.47f, 0.16f, 1f)
private val SHOT = Color(0.11f, 0.09f, 0.08f, 1f)
private val SPLINTER = Color(0.38f, 0.24f, 0.13f, 1f)
private val BAR_BACK = Color(0.09f, 0.07f, 0.05f, 0.9f)
private val HULL_SOUND = Color(0.38f, 0.73f, 0.33f, 1f)
private val HULL_HURT = Color(0.91f, 0.72f, 0.24f, 1f)
private val HULL_FAILING = Color(0.84f, 0.26f, 0.19f, 1f)

/**
 * What is to be seen of the fights at sea, and of what is left of them.
 *
 * Pictures only, like [HarbourSights]: the world says that a broadside was fired and whether it told, and
 * this makes the flash, the smoke and the balls of it. They live on real seconds, so that they look the
 * same at every speed of the game, and stand still with the sea. The scatter of them is worked out from a
 * count of the shots, not drawn from the game's dice: how the sea goes on must not depend on whether
 * anybody was looking.
 *
 * What is told is only noted, and shown from [update]. The half hour the world lives through before a new
 * game fires a good many broadsides, and nobody was there to see them.
 */
class SeaFightSights(private val onBroadside: (Fighter) -> Unit = {}) {

    private class Puff(val x: Float, val y: Float, val driftX: Float, val driftY: Float, val from: Float, val to: Float, val lives: Float, val colour: Color, val alpha: Float) {
        var age = 0f
    }

    /** One gun of a broadside, from the match to where the ball comes down. */
    private class Gun(val from: Fighter, val at: Fighter, val along: Float, val late: Float, val offX: Float, val offY: Float, val tells: Boolean) {
        var age = 0f
        var fired = false
        val muzzle = Vector2()
    }

    private class Fleck(val x: Float, val y: Float, val driftX: Float, val driftY: Float) {
        var age = 0f
    }

    private class GoingDown(val spritePath: String, val x: Float, val y: Float, val headingDeg: Float) {
        var age = 0f
    }

    private class Salvaged(val finder: AiShip, val good: Good?) {
        var age = 0f
    }

    private val reported = mutableListOf<Triple<Fighter, Fighter, Boolean>>()
    private val puffs = mutableListOf<Puff>()
    /** Smoke over towns, which is to be seen from much further off than that of a ship. */
    private val overTowns = mutableListOf<Puff>()
    private val guns = mutableListOf<Gun>()
    private val splashes = mutableListOf<Fleck>()
    private val splinters = mutableListOf<Fleck>()
    private val goingDown = mutableListOf<GoingDown>()
    private val salvaged = mutableListOf<Salvaged>()
    private val lastBroadside = HashMap<Any, Float>()
    private val lastSmoke = HashMap<Any, Float>()
    private var now = 0f
    private var count = 0
    private var townPuffs = 0

    private var discOrNull: Texture? = null
    /** A soft round blot, for smoke and fire of every colour. */
    private val disc: Texture get() = discOrNull ?: buildBlot { off -> ((1f - off) * (1f - off) * (1f + 2f * off) * 1.35f).coerceAtMost(1f) }.also { discOrNull = it }
    private var ringOrNull: Texture? = null
    /** A ring on the water. */
    private val ring: Texture get() = ringOrNull ?: buildBlot { off -> (1f - abs(off - 0.8f) / 0.17f).coerceIn(0f, 1f) }.also { ringOrNull = it }

    fun broadside(from: Fighter, at: Fighter, hit: Boolean) {
        reported += Triple(from, at, hit)
    }

    fun wentDown(spritePath: String, position: Vector2, headingDeg: Float) {
        goingDown += GoingDown(spritePath, position.x, position.y, headingDeg)
    }

    fun found(finder: AiShip, good: Good?) {
        salvaged += Salvaged(finder, good)
    }

    fun clear() {
        reported.clear()
        puffs.clear()
        overTowns.clear()
        guns.clear()
        splashes.clear()
        splinters.clear()
        goingDown.clear()
        salvaged.clear()
        lastBroadside.clear()
        lastSmoke.clear()
    }

    /** One frame of [delta] real seconds. [view] is the part of the sea on the screen: nothing is made of what
     *  happens outside it. */
    fun update(world: GameWorld, delta: Float, view: Rectangle) {
        now += delta
        for ((from, at, hit) in reported) {
            onBroadside(from)
            if (view.contains(from.position) || view.contains(at.position)) runOut(from, at, hit)
        }
        reported.clear()
        for (gun in guns) serve(gun, delta)
        guns.removeAll { it.age >= it.late + BALL_SECONDS }
        smokeFrom(world, view)
        smokeOverTowns(world, view)
        overTowns.age(delta, { it.age += delta }) { it.age >= it.lives }
        puffs.age(delta, { it.age += delta }) { it.age >= it.lives }
        splashes.age(delta, { it.age += delta }) { it.age >= SPLASH_SECONDS }
        splinters.age(delta, { it.age += delta }) { it.age >= SPARKS_SECONDS }
        goingDown.age(delta, { it.age += delta }) { it.age >= SINKING_SECONDS }
        salvaged.age(delta, { it.age += delta }) { it.age >= SALVAGED_SECONDS }
        lastBroadside.values.removeAll { now - it > LEAST_BETWEEN_BROADSIDES }
        lastSmoke.values.removeAll { now - it > SMOKE_EVERY_SAILING }
    }

    private inline fun <T> MutableList<T>.age(delta: Float, step: (T) -> Unit, crossinline over: (T) -> Boolean) {
        if (delta <= 0f) return
        forEach(step)
        removeAll { over(it) }
    }

    private fun runOut(from: Fighter, at: Fighter, hit: Boolean) {
        if (from in lastBroadside) return
        lastBroadside[from] = now
        repeat(if (from is Battery) BATTERY_GUNS else GUNS) {
            val along = scatter()
            guns += Gun(
                from, at, along, (scatter() + 1f) / 2f * RAGGED_SECONDS, scatter() * 2f, scatter() * 2f,
                // A ball or two of the best broadside goes wide.
                tells = hit && abs(along) < 0.82f
            )
        }
    }

    private fun serve(gun: Gun, delta: Float) {
        gun.age += delta
        if (!gun.fired && gun.age >= gun.late) {
            gun.fired = true
            val from = gun.from
            val deckX = MathUtils.cosDeg(from.headingDeg) * gun.along * GUN_DECK_REACH
            val deckY = MathUtils.sinDeg(from.headingDeg) * gun.along * GUN_DECK_REACH
            val aim = Vector2(gun.at.position).sub(from.position).nor()
            gun.muzzle.set(from.position.x + deckX + aim.x * 2.5f, from.position.y + deckY + aim.y * 2.5f)
            puffs += Puff(gun.muzzle.x, gun.muzzle.y, aim.x * 2.4f + 0.9f, aim.y * 2.4f + 0.9f, 2f, 6.4f, SMOKE_SECONDS, WHITE_SMOKE, 0.92f)
            puffs += Puff(gun.muzzle.x, gun.muzzle.y, 0f, 0f, 4f, 4.6f, FLASH_SECONDS, FLASH, 1f)
            puffs += Puff(gun.muzzle.x + aim.x * 2.2f, gun.muzzle.y + aim.y * 2.2f, 0f, 0f, 2.6f, 3f, FLASH_SECONDS, FIRE, 0.9f)
        }
        if (gun.age >= gun.late + BALL_SECONDS) land(gun)
    }

    private fun land(gun: Gun) {
        val end = fallOf(gun)
        if (!gun.tells) {
            splashes += Fleck(end.x, end.y, 0f, 0f)
            return
        }
        puffs += Puff(end.x, end.y, 0f, 0f, 4f, 1.4f, FLASH_SECONDS * 1.6f, FIRE, 0.95f)
        if (gun.at is Battery) puffs += Puff(end.x, end.y, 0.8f, 2.2f, 1.8f, 5.2f, SMOKE_SECONDS * 0.7f, DUST, 0.75f)
        repeat(4) { splinters += Fleck(end.x, end.y, scatter() * 8f, scatter() * 6f) }
    }

    /** Where a ball comes down: on her, or a good way short or over. */
    private fun fallOf(gun: Gun): Vector2 {
        (gun.at as? Battery)?.let { battery ->
            // Anywhere among the houses, or into the water short of them.
            val town = battery.fort.town.worldPos
            val houses = Vector2(town.x + gun.offX / 2f * TOWN_ACROSS, town.y + ROOFS_ABOVE + gun.offY / 2f * TOWN_UP)
            return if (gun.tells) houses else Vector2(gun.muzzle).lerp(houses, 0.62f)
        }
        val wide = if (gun.tells) 1f else 4f
        val over = if (gun.tells) 0f else if (gun.offY >= 0f) 7f else -7f
        return Vector2(gun.at.position.x + gun.offX * wide, gun.at.position.y + gun.offY + over)
    }

    /** Smoke from every ship that is badly hurt, in a fight or limping home from one. */
    private fun smokeFrom(world: GameWorld, view: Rectangle) {
        for (ship in world.aiShips) smoke(ship, ship.position, ship.currentHull.toFloat() / ship.maxHull, world.fights.of(ship) != null, view)
        for (fighter in world.fights.engaged) {
            if (fighter !is com.portroyale.tiny.world.CaptainFighter) continue
            smoke(fighter.captain, fighter.position, fighter.hullLeft, true, view)
        }
    }

    /** A town that has been plundered smokes until it has put itself together again. */
    private fun smokeOverTowns(world: GameWorld, view: Rectangle) {
        for (port in world.ports) {
            val ruin = MarketState.ruin(port.port.name)
            if (ruin <= 0f || !view.contains(port.worldPos)) continue
            if (now - (lastSmoke[port] ?: Float.NEGATIVE_INFINITY) < TOWN_SMOKE_EVERY) continue
            lastSmoke[port] = now
            val burning = MathUtils.ceil(ruin * TOWN_FIRES.size)
            val from = TOWN_FIRES[townPuffs++ % burning]
            val x = port.worldPos.x + from.x + scatter()
            val y = port.worldPos.y + from.y + scatter()
            overTowns += Puff(x, y, 2.8f, 6.4f, 2.4f, 10f, TOWN_SMOKE_SECONDS, TOWN_SMOKE, 0.75f)
            if (ruin > TOWN_BURNS_ABOVE) {
                val lives = TOWN_SMOKE_EVERY * TOWN_FIRES.size * TOWN_FLAME_OVERLAP
                overTowns += Puff(x, y - 1f, 0f, 1.5f, 3.6f, 2.4f, lives, FIRE, 0.95f)
                overTowns += Puff(x, y - 1.5f, 0f, 1f, 1.9f, 1.2f, lives, FLASH, 1f)
            }
        }
    }

    private fun smoke(whose: Any, at: Vector2, hullLeft: Float, fighting: Boolean, view: Rectangle) {
        if (hullLeft >= SMOKES_BELOW || !view.contains(at)) return
        val every = if (fighting) SMOKE_EVERY_FIGHTING else SMOKE_EVERY_SAILING
        if (now - (lastSmoke[whose] ?: Float.NEGATIVE_INFINITY) < every) return
        lastSmoke[whose] = now
        val thick = if (hullLeft < BURNS_BELOW) 1.25f else 0.9f
        puffs += Puff(at.x + scatter() * 1.4f, at.y + scatter() * 1.4f, 2.6f, 3.8f, 1.8f * thick, 5.6f * thick, SMOKE_SECONDS, BLACK_SMOKE, if (fighting) 0.72f else 0.45f)
        if (fighting && hullLeft < BURNS_BELOW) {
            puffs += Puff(at.x + scatter(), at.y + scatter(), 0f, 0f, 2.2f, 1.4f, SMOKE_EVERY_FIGHTING * 1.5f, FIRE, 0.8f)
        }
    }

    /** From -1 to 1, a different one each time and the same ones in every session. */
    private fun scatter(): Float {
        val wave = sin((++count).toDouble() * 12.9898) * 43758.5453
        return ((wave - floor(wave)) * 2.0 - 1.0).toFloat()
    }

    // --- drawing. Everything is in the units of the chart; [perPixel] is how many of them go to a pixel of
    // the screen, for what must not get too small to see. ------------------------------------------------

    /** Under the ships: what floats, and the rings where one is going down. */
    fun drawOnTheWater(batch: SpriteBatch, world: GameWorld, perPixel: Float) {
        for (wreck in world.wreckage.afloat) {
            val alpha = alphaOf(wreck)
            if (alpha <= 0f) continue
            // A barrel among the planks says that there is something to be had, and goes when that has been taken. It can
            // be made out from further off than bare planks as well.
            val worth = wreck.isWorthStoppingFor
            val texture = if (worth) IconFactory.wreckage else IconFactory.planks
            val width = if (worth) maxOf(WRECK_WIDTH, WRECK_LEAST_PX * perPixel) else PLANKS_WIDTH
            val height = width * texture.height / texture.width
            val rock = sin(now * 1.3f + wreck.position.x) * 2.5f
            val bob = sin(now * 1.9f + wreck.position.y) * 0.35f
            batch.setColor(1f, 1f, 1f, alpha)
            batch.draw(
                texture, wreck.position.x - width / 2f, wreck.position.y - height / 2f + bob, width / 2f, height / 2f, width, height,
                1f, 1f, rock, 0, 0, texture.width, texture.height, false, false
            )
        }
        for (ship in goingDown) {
            val gone = ship.age / SINKING_SECONDS
            for (reach in listOf(5f + 11f * gone, 3f + 7f * gone)) drawRing(batch, ship.x, ship.y, reach, 0.6f * (1f - gone))
        }
        batch.color = Color.WHITE
    }

    private fun alphaOf(wreck: Wreck): Float {
        val age = WRECK_FLOATS_SECONDS - wreck.secondsLeft
        return minOf(1f, (age - WRECK_SHOWS_AFTER) / WRECK_FADE_SECONDS, wreck.secondsLeft / WRECK_SINKS_SECONDS)
    }

    /** Over the ships: those that are going down, smoke, shot and fire. */
    fun drawOverShips(batch: SpriteBatch, perPixel: Float) {
        for (ship in goingDown) {
            val gone = ship.age / SINKING_SECONDS
            val texture = ShipArt.texture(ship.spritePath)
            val width = SHIP_WIDTH * (1f - 0.16f * gone)
            val height = width * texture.height / texture.width
            val shade = 1f - 0.5f * gone
            batch.setColor(shade, shade, shade, 1f - gone)
            batch.draw(
                texture, ship.x - width / 2f, ship.y - height / 2f, width / 2f, height / 2f, width, height,
                1f, 1f, ship.headingDeg - 90f + 14f * gone, 0, 0, texture.width, texture.height, false, false
            )
        }
        overTowns.forEach { drawPuff(batch, it) }
        if (SHIP_WIDTH / perPixel >= FAR_OFF_SHIP_PX) {
            puffs.forEach { drawPuff(batch, it) }
            drawShot(batch, perPixel)
        }
        for (find in salvaged) {
            val size = SALVAGED_PX * perPixel
            val gone = find.age / SALVAGED_SECONDS
            batch.setColor(1f, 1f, 1f, ((1f - gone) * 3f).coerceAtMost(1f))
            batch.draw(
                find.good?.let { IconFactory.iconFor(it) } ?: IconFactory.castaway,
                find.finder.position.x - size / 2f, find.finder.position.y + SHIP_WIDTH + SALVAGED_RISE_PX * perPixel * gone, size, size
            )
        }
        batch.color = Color.WHITE
    }

    private fun drawPuff(batch: SpriteBatch, puff: Puff) {
        val gone = puff.age / puff.lives
        // Out fast, and slower and slower after that, as smoke goes.
        val spread = 1f - (1f - gone) * (1f - gone)
        drawBlot(
            batch, puff.x + puff.driftX * puff.age, puff.y + puff.driftY * puff.age,
            puff.from + (puff.to - puff.from) * spread, puff.colour, puff.alpha * (1f - gone)
        )
    }

    private fun drawShot(batch: SpriteBatch, perPixel: Float) {
        val ball = maxOf(0.5f, 1.3f * perPixel)
        for (gun in guns) {
            if (!gun.fired) continue
            val way = ((gun.age - gun.late) / BALL_SECONDS).coerceIn(0f, 1f)
            val end = fallOf(gun)
            drawBlot(batch, gun.muzzle.x + (end.x - gun.muzzle.x) * way, gun.muzzle.y + (end.y - gun.muzzle.y) * way, ball, SHOT, 1f)
        }
        for (splash in splashes) {
            val gone = splash.age / SPLASH_SECONDS
            drawRing(batch, splash.x, splash.y, 1f + 3f * gone, 0.95f * (1f - gone))
            drawBlot(batch, splash.x, splash.y + 2f * sin(gone * MathUtils.PI), 1.1f, Color.WHITE, 0.9f * (1f - gone))
        }
        val size = maxOf(0.7f, 1.6f * perPixel)
        for (splinter in splinters) {
            val gone = splinter.age / SPARKS_SECONDS
            batch.setColor(SPLINTER.r, SPLINTER.g, SPLINTER.b, 1f - gone)
            batch.draw(
                IconFactory.blank, splinter.x + splinter.driftX * splinter.age - size / 2f,
                splinter.y + splinter.driftY * splinter.age - 6f * gone * gone - size / 2f, size, size
            )
        }
    }

    /** Over everything that sails: how much is left of each ship in a fight - or, too far off to make out one
     *  from another, a mark where a fight is. */
    fun drawFighters(batch: SpriteBatch, world: GameWorld, perPixel: Float) {
        if (SHIP_WIDTH / perPixel < FAR_OFF_SHIP_PX) {
            drawBattleMarks(batch, world.fights.engaged, perPixel)
            return
        }
        val width = maxOf(HULL_BAR_WIDTH, HULL_BAR_LEAST_PX * perPixel)
        for (fighter in world.fights.engaged) {
            if (fighter is Battery) continue // they stand behind the same walls: one bar for all of them
            drawBar(batch, fighter.position.x, fighter.position.y + HULL_BAR_ABOVE, width, HULL_BAR_HEIGHT_PX * perPixel, fighter.hullLeft, perPixel)
        }
        world.raids.active?.fort?.let { fort ->
            val town = fort.town.worldPos
            val wide = maxOf(WALLS_BAR_WIDTH, WALLS_BAR_LEAST_PX * perPixel)
            drawBar(batch, town.x, town.y + WALLS_BAR_ABOVE, wide, WALLS_BAR_HEIGHT_PX * perPixel, fort.left.toFloat() / fort.walls, perPixel)
        }
        batch.color = Color.WHITE
    }

    private fun drawBar(batch: SpriteBatch, middle: Float, y: Float, width: Float, height: Float, share: Float, perPixel: Float) {
        val left = share.coerceIn(0f, 1f)
        val x = middle - width / 2f
        batch.color = BAR_BACK
        batch.draw(IconFactory.blank, x - perPixel, y - perPixel, width + 2f * perPixel, height + 2f * perPixel)
        batch.color = if (left > 0.5f) HULL_SOUND else if (left > 0.25f) HULL_HURT else HULL_FAILING
        batch.draw(IconFactory.blank, x, y, width * left, height)
    }

    private fun drawBattleMarks(batch: SpriteBatch, engaged: List<Fighter>, perPixel: Float) {
        val size = BATTLE_MARK_PX * perPixel
        val left = engaged.toMutableList()
        while (left.isNotEmpty()) {
            val one = left.removeAt(0)
            val with = left.filter { it.position.dst(one.position) <= ONE_FIGHT } + one
            left.removeAll(with)
            val x = with.map { it.position.x }.average().toFloat()
            val y = with.map { it.position.y }.average().toFloat()
            batch.draw(IconFactory.battle, x - size / 2f, y - size / 2f, size, size)
        }
    }

    private fun drawBlot(batch: SpriteBatch, x: Float, y: Float, radius: Float, colour: Color, alpha: Float) {
        batch.setColor(colour.r, colour.g, colour.b, alpha.coerceIn(0f, 1f))
        batch.draw(disc, x - radius, y - radius, radius * 2f, radius * 2f)
    }

    /** Lying flat: the sea is looked at from the side a little, like everything on the chart. */
    private fun drawRing(batch: SpriteBatch, x: Float, y: Float, reach: Float, alpha: Float) {
        batch.setColor(1f, 1f, 1f, alpha.coerceIn(0f, 1f))
        batch.draw(ring, x - reach, y - reach * 0.62f, reach * 2f, reach * 1.24f)
    }

    /** A white round thing, as solid at each point as [solid] says for how far from the middle it is, 0 to 1. */
    private fun buildBlot(solid: (Float) -> Float): Texture {
        val pixmap = Pixmap(DISC_SIZE, DISC_SIZE, Pixmap.Format.RGBA8888)
        pixmap.blending = Pixmap.Blending.None
        val centre = DISC_SIZE / 2f
        for (y in 0 until DISC_SIZE) {
            for (x in 0 until DISC_SIZE) {
                val off = Vector2.dst(x + 0.5f, y + 0.5f, centre, centre) / centre
                pixmap.setColor(1f, 1f, 1f, if (off >= 1f) 0f else solid(off))
                pixmap.drawPixel(x, y)
            }
        }
        val texture = Texture(pixmap)
        pixmap.dispose()
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        return texture
    }

    fun dispose() {
        discOrNull?.dispose()
        discOrNull = null
        ringOrNull?.dispose()
        ringOrNull = null
    }
}
