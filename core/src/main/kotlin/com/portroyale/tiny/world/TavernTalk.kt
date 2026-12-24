package com.portroyale.tiny.world

import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import kotlin.math.abs

/** How long the taverns go on with the same news, and how long a port just called at is no news:
 *  ten minutes at ordinary speed. News made up afresh for every visitor would let a player walk in
 *  and out until they had heard the whole sea. */
private const val NEWS_LASTS_SECONDS = 10 * 60f
/** A cargo that never came is talked about for longer. */
private const val LOSS_LASTS_SECONDS = 20 * 60f
private const val NEWS_AT_ONCE = 3
/** How far from half full, on a scale to 1, a store has to be to be worth a word - and to be the
 *  talk of the whole sea: under 15% left, the same as a bold frame on the map. */
private const val WORTH_A_WORD = 0.4f
private const val TALK_OF_THE_SEA = 0.7f
/** What a lost cargo weighs against a shortage. */
private const val LOSS_WEIGHT = 0.6f
/** News from this far off is heard a quarter as readily as news from next door. */
private const val EARSHOT = 500f

/**
 * What a tavern has to say of the rest of the sea: up to three things, and all of them true when
 * they were heard.
 *
 * The first is whatever store is nearest to empty anywhere at all. A town that has run right out of
 * something is talked of from one end of the sea to the other, and such a want lasts long enough to
 * be worth the voyage. The rest are drawn: the sorer the want or the greater the glut, and the
 * nearer the port, the likelier.
 */
class TavernTalk(private val world: GameWorld) {

    enum class Kind { SHORTAGE, GLUT, LOST_CARGO }

    /** One piece of news; [utmost] when the store is all but empty, or all but full. */
    data class News(val kind: Kind, val port: String, val good: Good, val utmost: Boolean = false) {
        fun words(): String {
            val goods = good.displayName.lowercase()
            return when (kind) {
                Kind.SHORTAGE ->
                    if (utmost) "$port is all but out of $goods. Name your price."
                    else "${good.displayName} is running short in $port."
                Kind.GLUT ->
                    if (utmost) "The stores of $port are bursting with $goods."
                    else "$port has more $goods than it can sell."
                Kind.LOST_CARGO -> "A cargo of $goods never reached $port."
            }
        }
    }

    var told: List<News> = emptyList()
    /** When [told] was heard, in game minutes; null before the first question. */
    var toldAt: Float? = null
    /** When the player last called at each port, in game minutes. */
    val lastCalls = mutableMapOf<String, Float>()

    fun calledAt(port: String) {
        lastCalls[port] = GameClock.totalGameMinutes
    }

    fun ask(here: String): List<News> {
        val now = GameClock.totalGameMinutes
        val since = toldAt?.let { now - it }
        if (since == null || since >= GameClock.realSecondsToGameMinutes(NEWS_LASTS_SECONDS)) {
            told = gather(here, now)
            toldAt = now
        }
        return told.filter { it.port != here }
    }

    private class Heard(val news: News, val weight: Float, val extremity: Float)

    private fun gather(here: String, now: Float): List<News> {
        val justSeen = lastCalls.filterValues { now - it < GameClock.realSecondsToGameMinutes(NEWS_LASTS_SECONDS) }.keys + here
        val from = world.ports.firstOrNull { it.port.name == here }?.approachPoint ?: world.shipPosition
        val heard = ArrayList<Heard>()
        for (port in world.ports) {
            val name = port.port.name
            if (name in justSeen) continue
            val nearness = 1f / (1f + port.approachPoint.dst(from) / EARSHOT).let { it * it }
            for (good in Good.entries) {
                val cheap = MarketState.notability(name, good) ?: continue
                // From -1 to 1, how far the store has gone the way its price already points.
                val gone = (2f * MarketState.fill(name, good) - 1f) * if (cheap) 1f else -1f
                if (gone < WORTH_A_WORD) continue
                val news = News(if (cheap) Kind.GLUT else Kind.SHORTAGE, name, good, gone >= TALK_OF_THE_SEA)
                heard += Heard(news, abs(gone) * nearness, gone)
            }
            for (lost in world.merchantmen.lostCargoes) {
                if (lost.port != name || now - lost.atGameMinutes >= GameClock.realSecondsToGameMinutes(LOSS_LASTS_SECONDS)) continue
                if (heard.any { it.news.kind == Kind.LOST_CARGO && it.news.port == name && it.news.good == lost.good }) continue
                heard += Heard(News(Kind.LOST_CARGO, name, lost.good), LOSS_WEIGHT * nearness, 0f)
            }
        }
        val news = ArrayList<News>()
        heard.filter { it.news.kind == Kind.SHORTAGE && it.news.utmost }.maxByOrNull { it.extremity }?.let {
            news += it.news
            heard -= it
        }
        while (news.size < NEWS_AT_ONCE && heard.isNotEmpty()) {
            val next = GameRandom.pickWeighted(heard) { it.weight }
            news += next.news
            heard -= next
        }
        return news
    }
}
