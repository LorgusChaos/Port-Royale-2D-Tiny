package com.portroyale.tiny.economy

/** How much dearer, or cheaper, a rival has to be to take a town's sign from the good on it.
 *  Without it two goods of much the same price swap places several times an hour. */
private const val SIGN_MARGIN = 0.05f
/** A good leaves its sign when its price has come back this near the ordinary, unless a rival
 *  takes the place first: a little nearer than the 15% that put it there. */
private const val SIGN_LET_GO = 0.12f
private const val SIGN_TAKE = 0.15f
/** A frame turns bold with less than 15% (or more than 85%) of a store left, and thin again only
 *  past 30% (or below 70%), so that it does not blink on the edge. */
private const val BOLD_FROM = 0.7f
private const val BOLD_UNTIL = 0.4f

/**
 * What a town shows a ship out at sea: the good it pays most for and the one it is cheapest in,
 * and which of its goods are nearly gone or nearly bursting the store.
 *
 * Two goods and no more. The map used to show the first four notable ones in the order of the
 * goods list, which left out whichever came last - at Sint Eustatius the cheapest of the lot.
 */
class MarketSigns internal constructor() {

    private class Board {
        var dear: Good? = null
        var cheap: Good? = null
        val bold = BooleanArray(Good.entries.size)
    }

    private val boards = HashMap<String, Board>()

    /** The good in highest demand here, or null if nothing is notably dear. */
    fun dear(port: String): Good? = boards[port]?.dear

    /** The good in lowest demand here, or null if nothing is notably cheap. */
    fun cheap(port: String): Good? = boards[port]?.cheap

    /** Whether [good] is nearly gone, where it is dear, or nearly filling the store, where it is cheap. */
    fun isBold(port: String, good: Good): Boolean = boards[port]?.bold?.get(good.ordinal) == true

    internal fun update(ports: Collection<String>) {
        for (port in ports) {
            val board = boards.getOrPut(port) { Board() }
            var dearest = Good.entries.first()
            var cheapest = Good.entries.first()
            for (good in Good.entries) {
                val price = MarketState.combinedMultiplier(port, good)
                if (price > MarketState.combinedMultiplier(port, dearest)) dearest = good
                if (price < MarketState.combinedMultiplier(port, cheapest)) cheapest = good
                board.bold[good.ordinal] = boldNow(port, good, price, board.bold[good.ordinal])
            }
            val top = MarketState.combinedMultiplier(port, dearest)
            val bottom = MarketState.combinedMultiplier(port, cheapest)
            val keepsDear = board.dear?.let { MarketState.combinedMultiplier(port, it) }
                ?.let { it >= 1f + SIGN_LET_GO && top < it * (1f + SIGN_MARGIN) } == true
            val keepsCheap = board.cheap?.let { MarketState.combinedMultiplier(port, it) }
                ?.let { it <= 1f - SIGN_LET_GO && bottom > it * (1f - SIGN_MARGIN) } == true
            if (!keepsDear) board.dear = dearest.takeIf { top >= 1f + SIGN_TAKE }
            if (!keepsCheap) board.cheap = cheapest.takeIf { bottom <= 1f - SIGN_TAKE }
        }
    }

    private fun boldNow(port: String, good: Good, price: Float, before: Boolean): Boolean {
        // How far the store has gone in the direction its price already points.
        val gone = when {
            price >= 1f + SIGN_TAKE -> 1f - 2f * MarketState.fill(port, good)
            price <= 1f - SIGN_TAKE -> 2f * MarketState.fill(port, good) - 1f
            else -> return false
        }
        return gone >= if (before) BOLD_UNTIL else BOLD_FROM
    }

    internal fun clear() = boards.clear()

    /** Port to "DEAR|CHEAP|BOLD,BOLD": saved because a sign and a bold frame hold on past the
     *  point that put them up, so today's prices alone cannot say what was on the map. */
    fun snapshot(): Map<String, String> = boards.mapValues { (_, board) ->
        val bold = Good.entries.filter { board.bold[it.ordinal] }.joinToString(",") { it.name }
        "${board.dear?.name ?: ""}|${board.cheap?.name ?: ""}|$bold"
    }

    /** Puts [saved] back over what today's prices made of the signs. */
    fun restore(saved: Map<String, String>) {
        for ((port, line) in saved) {
            val parts = line.split("|")
            if (parts.size != 3) continue
            val board = boards[port] ?: continue
            fun good(name: String) = Good.entries.find { it.name == name }
            board.dear = good(parts[0])
            board.cheap = good(parts[1])
            val bold = parts[2].split(",").mapNotNull(::good)
            Good.entries.forEach { board.bold[it.ordinal] = it in bold }
        }
    }
}
