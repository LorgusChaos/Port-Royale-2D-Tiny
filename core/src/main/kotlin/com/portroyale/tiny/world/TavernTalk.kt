package com.portroyale.tiny.world

import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Swing
import kotlin.math.abs
import kotlin.math.ceil

/** How long the taverns go on with the same news, and how long a port just called at is no news:
 *  ten minutes at ordinary speed. News made up afresh for every visitor would let a player walk in
 *  and out until they had heard the whole sea. */
private const val NEWS_LASTS_SECONDS = 10 * 60f
/** A cargo that never came is talked about for longer. */
private const val LOSS_LASTS_SECONDS = 20 * 60f
private const val NEWS_AT_ONCE = 3
/** How many sinkings are remembered, and with them the names nobody gives a new ship yet. */
private const val SINKINGS_KEPT = 8
/** How much of that may be about pirates, so that there is always something of the markets too. */
private const val PIRATE_NEWS_AT_ONCE = 2
/** How far from half full, on a scale to 1, a store has to be to be worth a word - and to be the
 *  talk of the whole sea: under 15% left, the same as a bold frame on the map. */
private const val WORTH_A_WORD = 0.4f
private const val TALK_OF_THE_SEA = 0.7f
/** What a lost cargo weighs against a shortage. */
private const val LOSS_WEIGHT = 0.6f
/** The same for a bad year in a town known for the good, which only makes it less of a bargain than
 *  usual; and how much readier people are to talk of a price with a story behind it. */
private const val POOR_YEAR_WEIGHT = 0.35f
private const val STORY_WEIGHT = 1.2f
/** News from this far off is heard a quarter as readily as news from next door. */
private const val EARSHOT = 500f

/** A ship of the world has gone down off [near]. The names and what sort of ships they were are kept, and not
 *  the ships: by the time it is told both may be gone. [victor] is "" where it was the player's doing, or a
 *  captain's: no news to the player, but nobody gives a new ship that name for a while. */
class Sinking(
    val victor: String, val victorKind: String, val victim: String, val victimKind: String,
    val near: String, val atGameMinutes: Float
)

/** The latest sinkings, oldest first. */
class Sinkings(private val world: GameWorld) : Iterable<Sinking> {
    val entries = mutableListOf<Sinking>()

    override fun iterator(): Iterator<Sinking> = entries.iterator()

    fun record(victim: AiShip, victor: AiShip?) {
        val near = world.portNearest(victim.position) ?: return
        entries += Sinking(
            victor?.name ?: "", victor?.kind ?: "", victim.name, victim.kind, near.port.name, GameClock.totalGameMinutes
        )
        while (entries.size > SINKINGS_KEPT) entries.removeAt(0)
    }
}

/**
 * What a tavern has to say of the rest of the sea: up to three things, and all of them true when
 * they were heard.
 *
 * What the pirates are about comes before anything else: a raid, and one of them everybody has heard of, or
 * who was the last to go down and by whose guns. Then whatever store is nearest to empty
 * anywhere at all: a town that has run right out of something is talked of from one end of the sea
 * to the other, and such a want lasts long enough to be worth the voyage. The rest are drawn: the
 * sorer the want or the greater the glut, and the nearer the port, the likelier.
 *
 * A price that has a reason behind it is told with the reason, and that is the point of telling it:
 * it will still be so in half an hour, while a store that has merely been bought empty fills again.
 */
class TavernTalk(private val world: GameWorld) {

    enum class Kind { SHORTAGE, GLUT, POOR_YEAR, LOST_CARGO }

    /** One piece of news of the markets; [utmost] when the store is all but empty, or all but
     *  full, and [lasting] when there is a reason that will keep the price there for a good while. */
    data class News(
        val kind: Kind, val port: String, val good: Good, val utmost: Boolean = false, val lasting: Boolean = false
    ) {
        fun words(): String {
            val goods = good.displayName.lowercase()
            return when (kind) {
                Kind.SHORTAGE -> when {
                    lasting && utmost -> "In $port ${Reasons.forDear(good)}. There is hardly any left: name your price."
                    lasting -> "In $port ${Reasons.forDear(good)}. ${good.displayName} will be dear there for a good while."
                    utmost -> "$port is all but out of $goods. Name your price."
                    else -> "${good.displayName} is running short in $port."
                }
                Kind.GLUT -> when {
                    lasting && utmost -> "In $port ${Reasons.forCheap(good)}. The stores are bursting with it."
                    lasting -> "In $port ${Reasons.forCheap(good)}. ${good.displayName} will be cheap there for a good while."
                    utmost -> "The stores of $port are bursting with $goods."
                    else -> "$port has more $goods than it can sell."
                }
                Kind.POOR_YEAR -> "In $port ${Reasons.forPoor(good)}. ${good.displayName} is not as cheap there as usual."
                Kind.LOST_CARGO -> "A cargo of $goods never reached $port."
            }
        }
    }

    var told: List<News> = emptyList()
    /** When [told] was heard, in game minutes; null before the first question. */
    var toldAt: Float? = null
    /** Who has sunk whom of late. */
    val sinkings = Sinkings(world)
    /** When the player last called at each port, in game minutes. */
    val lastCalls = mutableMapOf<String, Float>()

    fun calledAt(port: String) {
        lastCalls[port] = GameClock.totalGameMinutes
    }

    /** All there is to be heard in [here], in words. */
    fun tell(here: String): List<String> {
        val pirates = (ofPirates(here).take(1) + ofNames() + ofPirates(here).drop(1)).take(PIRATE_NEWS_AT_ONCE)
        return pirates + ask(here).take(NEWS_AT_ONCE - pirates.size).map { it.words() }
    }

    /** What the pirates are about, the most pressing first: where they are now, a town they have
     *  been in, and only if there is neither, how the last raid came out. Not kept for ten minutes
     *  like the news of the markets: a raid is over in less. */
    private fun ofPirates(here: String): List<String> = buildList {
        world.raids.active?.takeIf { it.announced && here !in it.places }?.let { raid ->
            add(
                if (raid.kind == RaidKind.SIEGE) "Pirates lie off ${raid.portA}, and hardly a ship goes in or out."
                else "Pirates are hunting between ${raid.portA} and ${raid.portB}."
            )
        }
        val from = world.ports.firstOrNull { it.port.name == here }?.approachPoint ?: world.shipPosition
        world.ports.filter { it.port.name != here && MarketState.woodWanted(it.port.name) > 0f }
            .minByOrNull { it.approachPoint.dst(from) }
            ?.let { add("Pirates have plundered ${it.port.name}. The town is rebuilding, and buys all the wood it can get.") }
        if (isNotEmpty()) return@buildList
        val past = world.raids.recentOutcome()?.takeIf { it.portA != here } ?: return@buildList
        val where = if (past.kind == RaidKind.SIEGE) "off ${past.portA}" else "between ${past.portA} and ${past.portB}"
        when (past.ending) {
            RaidEnding.DRIVEN_OFF -> add("The pirates $where have been driven off.")
            RaidEnding.BEATEN_BACK -> add("${past.portA} has beaten the pirates off.")
            RaidEnding.LADEN -> add("The pirates $where have gone home with their plunder.")
            // Told as a town rebuilding, above; and of the other two there is nothing to tell.
            RaidEnding.PLUNDERED, RaidEnding.EMPTY_HANDED, RaidEnding.CALLED_OFF -> Unit
        }
    }

    /**
     * Names. A pirate who is known for it comes first: what she has done, what she is like, and where she is
     * just now, which is worth a good deal to whoever means to go after her. Failing that, the last ship
     * to go down.
     */
    private fun ofNames(): List<String> {
        val famous = world.aiShips.filter { it.isFamous }.maxByOrNull { it.sunk }
        if (famous != null) {
            val where = world.portNearest(famous.position)?.let { " She was last seen off ${it.port.name}." } ?: ""
            val like = famous.temper.reputation()?.let { " $it" } ?: ""
            return listOf(
                "They talk of ${famous.introduced}: ${numberOf(famous.sunk)} ships sunk, and " +
                    "${famous.goldReward}g to whoever sinks her.$like$where"
            )
        }
        val last = sinkings.lastOrNull { it.victor.isNotEmpty() && GameClock.totalGameMinutes - it.atGameMinutes < GameClock.realSecondsToGameMinutes(LOSS_LASTS_SECONDS) }
            ?: return emptyList()
        return listOf("The ${last.victor}, ${withArticle(last.victorKind)}, has sunk the ${last.victim}, ${withArticle(last.victimKind)}, off ${last.near}.")
    }

    private fun numberOf(count: Int): String =
        listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").getOrElse(count) { "$count" }

    /** What there is to say of a town to somebody standing in it; null on an ordinary day. */
    fun ofTown(port: String): String? {
        if (world.raids.besieged == port) return "Pirates lie off the harbour. Hardly a ship goes in or out."
        val wood = MarketState.woodWanted(port)
        if (wood > 0f) return "Rebuilding after the raid: ${ceil(wood).toInt()} wood still wanted."
        val good = MarketState.strongestSwing(port) ?: return null
        val story = when {
            MarketState.swing(port, good) == Swing.SLACK -> "${Reasons.forPoor(good)}: not as cheap as usual."
            MarketState.makes(port, good) == true -> "${Reasons.forCheap(good)}: cheap for a good while."
            else -> "${Reasons.forDear(good)}: dear for a good while."
        }
        return story.replaceFirstChar { it.uppercase() }
    }

    fun ask(here: String): List<News> {
        val now = GameClock.totalGameMinutes
        val since = toldAt?.let { now - it }
        if (since == null || since >= GameClock.realSecondsToGameMinutes(NEWS_LASTS_SECONDS)) {
            told = gather(here, now)
            toldAt = now
        }
        return told.filter { it.port != here && stillSo(it) }
    }

    /** News grows old, and that is no lie - but nobody goes on talking of stores bursting with silver
     *  in a town that has just been stripped of it. */
    private fun stillSo(news: News): Boolean = when (news.kind) {
        Kind.SHORTAGE -> MarketState.fill(news.port, news.good) <= 0.5f
        Kind.GLUT -> MarketState.fill(news.port, news.good) >= 0.5f
        Kind.POOR_YEAR, Kind.LOST_CARGO -> true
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
                // Told already, with what the pirates did there.
                if (good == Good.WOOD && MarketState.woodWanted(name) > 0f) continue
                val swing = MarketState.swing(name, good)
                val makes = MarketState.makes(name, good)
                if (makes == true && swing == Swing.SLACK) {
                    heard += Heard(News(Kind.POOR_YEAR, name, good, lasting = true), POOR_YEAR_WEIGHT * nearness, 0f)
                }
                val cheap = MarketState.notability(name, good) ?: continue
                // From -1 to 1, how far the store has gone the way its price already points.
                val gone = (2f * MarketState.fill(name, good) - 1f) * if (cheap) 1f else -1f
                if (gone < WORTH_A_WORD) continue
                val lasting = swing == Swing.LIVELY && makes == cheap
                val news = News(if (cheap) Kind.GLUT else Kind.SHORTAGE, name, good, gone >= TALK_OF_THE_SEA, lasting)
                heard += Heard(news, abs(gone) * nearness * if (lasting) STORY_WEIGHT else 1f, gone)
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

/** Why a town pays so much for a good, has so much of it, or has none of it to spare this year. Each
 *  is the middle of a sentence: "In Havana ... ." or, to somebody standing there, a sentence itself.
 *  Each names its good, and is short enough to go on one line of the market with what it means. */
private object Reasons {
    fun forDear(good: Good): String = when (good) {
        Good.SUGAR -> "the distillers are buying up all the sugar"
        Good.RUM -> "the fleet is in and drinking all the rum"
        Good.TOBACCO -> "a convoy is loading tobacco for Europe"
        Good.COTTON -> "the weavers cannot get cotton enough"
        Good.SPICES -> "there is fever about and a call for spices"
        Good.WOOD -> "they are building a fort and want wood"
        Good.COFFEE -> "a convoy is loading coffee for Europe"
        Good.CACAO -> "a convoy is loading cacao for Europe"
        Good.CLOTH -> "a new garrison has come and wants cloth"
        Good.SILVER -> "the governor wants silver for the Crown"
    }

    fun forCheap(good: Good): String = when (good) {
        Good.SUGAR -> "the cane stands high and sugar is everywhere"
        Good.RUM -> "the stills never stop and rum is everywhere"
        Good.TOBACCO, Good.COTTON, Good.SPICES, Good.COFFEE, Good.CACAO ->
            "it has been a great year for ${good.displayName.lowercase()}"
        Good.WOOD -> "the loggers have cut more wood than ever"
        Good.CLOTH -> "the merchant fleet has landed its cloth"
        Good.SILVER -> "the mule trains have come in with the silver"
    }

    fun forPoor(good: Good): String = when (good) {
        Good.SUGAR -> "the cane has failed and there is little sugar"
        Good.RUM -> "the stills stand cold and there is little rum"
        Good.TOBACCO, Good.COTTON, Good.SPICES, Good.COFFEE, Good.CACAO ->
            "it has been a poor year for ${good.displayName.lowercase()}"
        Good.WOOD -> "fever has the loggers and wood is short"
        Good.CLOTH -> "the merchant fleet is late with its cloth"
        Good.SILVER -> "the mule trains are late with the silver"
    }
}
