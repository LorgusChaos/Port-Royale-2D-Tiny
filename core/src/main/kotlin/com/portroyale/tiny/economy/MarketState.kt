package com.portroyale.tiny.economy

import com.badlogic.gdx.math.MathUtils
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.world.Ports
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** How far one unit bought or sold moves a middling town's store, on its scale from -1 (empty) to
 *  1 (full): seventeen units take it from half full to either end. */
private const val TRADE_IMPACT = 0.06f
/** The same for everything a merchantman of the world lands or loads in one call. */
private const val TRADER_LOT = 0.15f
/** How fast a store goes back to where the town's own making and using keeps it. The distance left
 *  shrinks by half every five minutes. */
private const val SETTLE_SECONDS = 432f
private const val STOCK_SENSITIVITY = 0.3f
private const val NOTABLE_THRESHOLD = 0.15f
private const val BUY_SPREAD = 1.1f
private const val SELL_SPREAD = 0.9f
/** How far a town's nature, left alone, takes a store from half full: a good the table prices at
 *  1.4 rests about a third of the way to empty on an ordinary day. */
private const val TOWN_PULL = 0.9f
/** How widely making and using swing about the ordinary: the spread of [Store.mood]. */
private const val DEMAND_SWING = 0.9f
/** How long a swing lasts: about an hour, up or down. */
private const val DEMAND_MEMORY_SECONDS = 3600f
private const val DEMAND_STEP_SECONDS = 10f
/** A swing this many times the usual one is worth a name, and keeps it until all is as usual again:
 *  something has happened, and what it does to the price lasts an hour or so. Half an hour after
 *  such a thing is told it is still so two times in three. */
private const val SWING_NAMED_FROM = 1.8f
private const val SWING_NAMED_UNTIL = 0f

/** What a plundered town builds with. */
private val TIMBER = Good.WOOD
/** How many of its stores the raiders strip. */
private const val STORES_PLUNDERED = 3
/** A town still picking itself up fills its stores this much more slowly. */
private const val REBUILDING_PACE = 1f / 3f
/** How long a town would take to find all its wood by itself, with nobody bringing any - and, if it
 *  has timber of its own to cut, how much of that time it is spared. */
private const val OWN_TIMBER_SECONDS = 2 * 60 * 60f
private const val LOGGING_TOWN_PACE = 6f

/** What a town's making or using of a good has come to, when it is far out of the ordinary. */
enum class Swing { LIVELY, SLACK }

/**
 * The "current conditions" half of pricing, layered on top of [Market]'s fixed historical bias
 * rather than replacing it.
 *
 * Every town has a store of every good, with a floor and a lid: -1 is empty and the price 30%
 * above what is usual there, 1 is full and 30% below. Three things move it. The town itself makes
 * what the table says it is cheap in and uses up what it is dear in, and how much of either comes
 * and goes from one hour to the next ([Store.mood]). Merchantmen of the world land one good and
 * load another. And the player and their captains buy and sell. A good the town is known for
 * neither way moves by trade alone.
 *
 * It is one number per town and good, not a simulation of who makes what: making less what is used
 * up in proportion to what is there comes to exactly this - a store drawn towards a level the town
 * sets, the faster the further off it is.
 *
 * A town the pirates have been in is a case of its own for a while (see [plunder]): it wants wood,
 * so much and no more, and until it has it pays the top of its price for every load.
 */
object MarketState {

    private class Store(port: String) {
        val stock = FloatArray(Good.entries.size)
        /** How far today's making and using is from the ordinary for each good: 0 is an ordinary
         *  day, one [DEMAND_SWING] up is two and a half times as lively. */
        val mood = FloatArray(Good.entries.size)
        /** Above 0 for what the town makes, below for what it needs, 0 for everything else. */
        val nature = FloatArray(Good.entries.size) { 1f - Market.historicalMultiplier(port, Good.entries[it]) }
        /** Where the store is drawn to on such a day. */
        val rest = FloatArray(Good.entries.size)
        /** The swings far enough out to have a name - see [Swing]. */
        val swing = arrayOfNulls<Swing>(Good.entries.size)
        private val size = Market.townSize(port)
        val impact = 1f / size.scale
        /** Wood still wanted to rebuild with, in units, and how much it was to begin with. */
        var woodWanted = 0f
        var woodAsked = 0f

        init {
            Good.entries.indices.forEach(::settleRest)
        }

        fun wantToRebuild() {
            woodAsked = size.woodToRebuild
            woodWanted = woodAsked
            stock[TIMBER.ordinal] = -1f
        }

        /** Takes [units] of wood off what is still wanted; answers how many were over. */
        fun build(units: Float): Float {
            woodWanted -= units
            if (woodWanted > 0f) return 0f
            val over = -woodWanted
            woodWanted = 0f
            return over
        }

        fun settleSwing(good: Int) {
            val far = mood[good] / DEMAND_SWING
            val before = swing[good]
            swing[good] = when {
                far >= SWING_NAMED_FROM || before == Swing.LIVELY && far > SWING_NAMED_UNTIL -> Swing.LIVELY
                far <= -SWING_NAMED_FROM || before == Swing.SLACK && far < -SWING_NAMED_UNTIL -> Swing.SLACK
                else -> null
            }
        }

        fun settleRest(good: Int) {
            rest[good] = if (nature[good] == 0f) 0f
            else TOWN_PULL * nature[good] * exp(mood[good] - DEMAND_SWING * DEMAND_SWING / 2f)
        }

        fun set(good: Int, value: Float) {
            stock[good] = value.coerceIn(-1f, 1f)
        }
    }

    private val stores = LinkedHashMap<String, Store>()
    private var demandClock = 0f

    /** What each town shows a ship out at sea - see [MarketSigns]. */
    val signs = MarketSigns()

    private fun store(port: String): Store = stores.getOrPut(port) { Store(port) }

    private fun stockAt(port: String, good: Good): Float = stores[port]?.stock?.get(good.ordinal) ?: 0f

    /**
     * [units] of [good] into this town's store, or out of it below zero. Answers what part that was
     * of all the wood a rebuilding town asked for, and 0 for any other bargain.
     *
     * Wood brought to a town that is rebuilding goes into the walls and not into the store, which
     * stays bare and the price at its highest until there is enough. None is to be had there
     * meanwhile - see [sells].
     */
    private fun move(port: String, good: Good, units: Float): Float {
        val store = store(port)
        if (good == TIMBER && store.woodWanted > 0f) {
            if (units <= 0f) return 0f
            val wantedBefore = store.woodWanted
            val over = store.build(units)
            store.set(good.ordinal, -1f + over * TRADE_IMPACT * store.impact)
            return (wantedBefore - store.woodWanted) / store.woodAsked
        }
        store.set(good.ordinal, store.stock[good.ordinal] + units * TRADE_IMPACT * store.impact)
        return 0f
    }

    /** How full this town's store of [good] is: 0 empty, 1 full, a half on an ordinary day in a
     *  town with no leaning either way. */
    fun fill(port: String, good: Good): Float = (1f + stockAt(port, good)) / 2f

    /** > 1 when the port is short on this good (buying up stock pushes it here); < 1 when
     *  flooded with it. */
    fun dynamicMultiplier(port: String, good: Good): Float = dynamicFor(stockAt(port, good))

    private fun dynamicFor(stock: Float): Float = 1f - stock * STOCK_SENSITIVITY

    fun combinedMultiplier(port: String, good: Good): Float =
        combinedFor(port, good, stockAt(port, good))

    private fun combinedFor(port: String, good: Good, stock: Float): Float =
        Market.historicalMultiplier(port, good) * dynamicFor(stock)

    private fun priceFor(good: Good, combined: Float, spread: Float): Int =
        (good.basePrice * combined * spread).toInt().coerceAtLeast(1)

    fun buyPrice(port: String, good: Good): Int =
        priceFor(good, combinedMultiplier(port, good), BUY_SPREAD)

    fun sellPrice(port: String, good: Good): Int =
        priceFor(good, combinedMultiplier(port, good), SELL_SPREAD)

    /** What each of [units] successive sales here would fetch, in order - every sale floods the
     *  port a little further (see [onSell]), so each price is a shade below the one before it.
     *  Nothing is actually sold; this is how a seller can find out what a bulk sale would REALLY
     *  return before committing to it, rather than reading one price off the board and assuming
     *  the whole hold clears at it. See FleetSimulation.attemptSell/attemptBuy. */
    fun projectedSellPrices(port: String, good: Good, units: Int): List<Int> {
        var stock = stockAt(port, good)
        var wanted = if (good == TIMBER) woodWanted(port) else 0f
        val step = TRADE_IMPACT / Market.townSize(port).scale
        return List(units) {
            val price = priceFor(good, combinedFor(port, good, stock), SELL_SPREAD)
            if (wanted > 0f) wanted -= 1f else stock = (stock + step).coerceIn(-1f, 1f)
            price
        }
    }

    /** Buying a good depletes the port's stock of it (price rises); selling floods it (price
     *  falls) - by less in a big town than in a small one (see [TownSize]). A sale answers what
     *  part of the town's rebuilding it was: see Player.recordHelp. */
    fun onBuy(port: String, good: Good) {
        move(port, good, -1f)
    }

    fun onSell(port: String, good: Good): Float = move(port, good, 1f)

    /** Whether [good] is to be had here at all. A town that is rebuilding parts with no wood, to the
     *  player, a captain or a merchantman - a logging town would sell the roofs off its houses. */
    fun sells(port: String, good: Good): Boolean = good != TIMBER || woodWanted(port) <= 0f

    /** What a merchantman of the world pays, or is paid, for a unit of its lot here: the price
     *  half way through the bargain, since the bargain itself moves it. */
    fun lotBuyPrice(port: String, good: Good): Float = lotPrice(port, good, -TRADER_LOT / 2f, BUY_SPREAD)
    fun lotSellPrice(port: String, good: Good): Float = lotPrice(port, good, TRADER_LOT / 2f, SELL_SPREAD)

    private fun lotPrice(port: String, good: Good, halfLot: Float, spread: Float): Float {
        val stock = (stockAt(port, good) + halfLot / Market.townSize(port).scale).coerceIn(-1f, 1f)
        return good.basePrice * combinedFor(port, good, stock) * spread
    }

    /** A merchantman of the world loads its lot here, or lands it. */
    fun onTraderLoads(port: String, good: Good) {
        move(port, good, -TRADER_LOT / TRADE_IMPACT)
    }

    fun onTraderLands(port: String, good: Good) {
        move(port, good, TRADER_LOT / TRADE_IMPACT)
    }

    // --- a town the pirates have been in ------------------------------------------------------

    /** How much wood this town still wants to rebuild with, in units; 0 for a town that is whole. */
    fun woodWanted(port: String): Float = stores[port]?.woodWanted ?: 0f

    /** How much of what the raiders did to [port] is still to be mended: 1 when they have just left, 0 for a
     *  town that is whole. */
    fun ruin(port: String): Float = stores[port]?.let { if (it.woodAsked > 0f) (it.woodWanted / it.woodAsked).coerceIn(0f, 1f) else 0f } ?: 0f

    /**
     * The raiders are in the town: the richest of its stores are carried off to the last crate,
     * and it wants wood to put itself together again. Answers what was taken, the richest first.
     *
     * Richest by what is in them, not by the price of the good alone - that would be silver and
     * spices everywhere, and never the sugar of a sugar town.
     */
    fun plunder(port: String): List<Good> {
        val store = store(port)
        val taken = Good.entries.sortedByDescending { good ->
            val full = fill(port, good)
            good.basePrice * Market.historicalMultiplier(port, good) * full * full
        }.take(STORES_PLUNDERED)
        for (good in taken) store.set(good.ordinal, -1f)
        store.wantToRebuild()
        signs.update(stores.keys)
        return taken
    }

    /** What has been far out of the ordinary in this town's making or using of [good], and for
     *  long enough to last a while yet; null on an ordinary day, and for a good it neither makes
     *  nor needs. */
    fun swing(port: String, good: Good): Swing? = stores[port]?.swing?.get(good.ordinal)

    /** Of the goods with a [swing] to their name here, the one furthest out of the ordinary. A
     *  town that needs less than usual of something has nothing to tell of it. */
    fun strongestSwing(port: String): Good? {
        val store = stores[port] ?: return null
        return Good.entries
            .filter { store.swing[it.ordinal] == Swing.LIVELY || store.swing[it.ordinal] == Swing.SLACK && makes(port, it) == true }
            .maxByOrNull { abs(store.mood[it.ordinal]) }
    }

    /** Whether the town is known for making [good] (true), for needing it (false), or for neither. */
    fun makes(port: String, good: Good): Boolean? {
        val leaning = Market.historicalMultiplier(port, good)
        return if (leaning == 1f) null else leaning < 1f
    }

    fun update(delta: Float) {
        everyTown()
        demandClock += delta
        while (demandClock >= DEMAND_STEP_SECONDS) {
            demandClock -= DEMAND_STEP_SECONDS
            stepDemand()
        }
        val left = exp(-delta / SETTLE_SECONDS)
        val leftRebuilding = exp(-delta * REBUILDING_PACE / SETTLE_SECONDS)
        for (store in stores.values) {
            val rebuilding = store.woodWanted > 0f
            for (good in store.stock.indices) {
                if (rebuilding && good == TIMBER.ordinal) continue // bare until the walls are up
                val rest = store.rest[good]
                store.set(good, rest + (store.stock[good] - rest) * if (rebuilding) leftRebuilding else left)
            }
            if (rebuilding) {
                val own = 1f + LOGGING_TOWN_PACE * store.nature[TIMBER.ordinal].coerceAtLeast(0f)
                store.build(store.woodAsked * own * delta / OWN_TIMBER_SECONDS)
            }
        }
        signs.update(stores.keys)
    }

    private fun everyTown() {
        if (stores.size < Ports.ALL.size) Ports.ALL.forEach { store(it.name) }
    }

    /** One small step of every town's making and using: mostly where it was, a little nearer the
     *  ordinary, and a nudge either way. */
    private fun stepDemand() {
        val kept = exp(-DEMAND_STEP_SECONDS / DEMAND_MEMORY_SECONDS)
        val nudge = DEMAND_SWING * sqrt(1f - kept * kept)
        for (store in stores.values) {
            for (good in store.mood.indices) {
                if (store.nature[good] == 0f) continue
                store.mood[good] = store.mood[good] * kept + nudge * bellCurve()
                store.settleRest(good)
                store.settleSwing(good)
            }
        }
    }

    /** A draw from the normal distribution, out of the game's one source of chance. */
    private fun bellCurve(): Float =
        sqrt(-2f * ln(1f - GameRandom.nextFloat())) * MathUtils.cos(MathUtils.PI2 * GameRandom.nextFloat())

    /** Markets that have been going since long before the player came: every town somewhere in its
     *  own ups and downs, its stores where those have brought them. For a new game. */
    fun openForTrade() {
        reset()
        everyTown()
        for (store in stores.values) {
            for (good in store.mood.indices) {
                if (store.nature[good] == 0f) continue
                store.mood[good] = DEMAND_SWING * bellCurve()
                store.settleRest(good)
                store.settleSwing(good)
                store.set(good, store.rest[good])
            }
        }
        signs.update(stores.keys)
    }

    /** Whether a good is notably cheap (true), notably expensive (false), or neither (null) at
     *  this port right now. */
    fun notability(port: String, good: Good): Boolean? = when {
        combinedMultiplier(port, good) <= 1f - NOTABLE_THRESHOLD -> true
        combinedMultiplier(port, good) >= 1f + NOTABLE_THRESHOLD -> false
        else -> null
    }

    fun reset() {
        stores.clear()
        demandClock = 0f
        signs.clear()
    }

    /** "port|GOOD" to how far its store is from half full; a store that is exactly that is left out. */
    fun snapshot(): Map<String, Float> = snapshotOf { it.stock }

    /** "port|GOOD" to how far today's making or using of it is from the ordinary. */
    fun demandSnapshot(): Map<String, Float> = snapshotOf { it.mood }

    /** "port|GOOD" to the name of its [Swing]: kept because a swing holds its name on past the
     *  point that gave it one, so the making and using of the moment alone cannot say. */
    fun swingSnapshot(): Map<String, String> = buildMap {
        for ((port, store) in stores) {
            store.swing.forEachIndexed { good, swing -> if (swing != null) put("$port|${Good.entries[good].name}", swing.name) }
        }
    }

    /** Each rebuilding town to the wood it still wants, and to what it asked for to begin with. */
    fun woodWantedSnapshot(): Map<String, Float> =
        stores.filterValues { it.woodWanted > 0f }.mapValues { it.value.woodWanted }
    fun woodAskedSnapshot(): Map<String, Float> =
        stores.filterValues { it.woodWanted > 0f }.mapValues { it.value.woodAsked }

    private fun snapshotOf(values: (Store) -> FloatArray): Map<String, Float> = buildMap {
        for ((port, store) in stores) {
            values(store).forEachIndexed { good, value ->
                if (value != 0f) put("$port|${Good.entries[good].name}", value)
            }
        }
    }

    /**
     * Puts back what [snapshot] and [demandSnapshot] took.
     *
     * No [demand] at all means a save from before towns made and used goods of their own. In it a
     * store at 0 was a store left alone, so that is what it becomes here: each town is given an
     * ordinary spread of ups and downs, and the save's own numbers count as what trade had done on
     * top of that. A save that knows no [swings] or no wood wanted is simply one without any.
     */
    fun restore(
        stock: Map<String, Float>,
        demand: Map<String, Float> = emptyMap(),
        swings: Map<String, String> = emptyMap(),
        woodWanted: Map<String, Float> = emptyMap(),
        woodAsked: Map<String, Float> = emptyMap()
    ) {
        reset()
        if (demand.isEmpty()) openForTrade() else everyTown()
        for ((port, good, value) in demand.entries.mapNotNull(::entryOf)) {
            store(port).mood[good.ordinal] = value
            store(port).settleRest(good.ordinal)
            store(port).swing[good.ordinal] = Swing.entries.firstOrNull { it.name == swings["$port|${good.name}"] }
            store(port).settleSwing(good.ordinal)
        }
        for ((port, good, value) in stock.entries.mapNotNull(::entryOf)) {
            store(port).set(good.ordinal, if (demand.isEmpty()) stockAt(port, good) + value else value)
        }
        for ((port, wanted) in woodWanted) {
            if (!wanted.isFinite() || wanted <= 0f || Ports.ALL.none { it.name == port }) continue
            val store = store(port)
            store.wantToRebuild()
            store.woodWanted = wanted
            store.woodAsked = woodAsked[port]?.takeIf { it.isFinite() && it > 0f } ?: store.woodAsked
        }
        signs.update(stores.keys)
    }

    private fun entryOf(entry: Map.Entry<String, Float>): Triple<String, Good, Float>? {
        val parts = entry.key.split("|")
        if (parts.size != 2 || !entry.value.isFinite()) return null
        val good = Good.entries.find { it.name == parts[1] } ?: return null
        return Triple(parts[0], good, entry.value)
    }
}
