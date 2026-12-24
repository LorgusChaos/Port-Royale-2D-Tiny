package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.economy.Swing
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.BeforeAll
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the taverns know: true things, the sorest want of the whole sea first, and the same ones
 *  for a while whoever asks and wherever. */
class TavernTalkTest {

    companion object {
        private lateinit var ports: List<ResolvedPort>
        private lateinit var worldMap: WorldMap

        @JvmStatic
        @BeforeAll
        fun loadRealMap() {
            GdxNativesLoader.load()
            val bytes = File("../assets/maps/caribbean_mask.png").readBytes()
            val pixmap = Pixmap(bytes, 0, bytes.size)
            worldMap = WorldMap(pixmap, MapProjection.MAP_WIDTH, MapProjection.MAP_HEIGHT, 10f)
            pixmap.dispose()
            ports = resolvePorts(worldMap)
        }
    }

    private object Silent : WorldEvents {
        override fun toast(message: String, icon: ToastIcon) = Unit
        override fun offerEncounter(ship: AiShip) = Unit
        override fun startCombat(ship: AiShip) = Unit
        override fun arrivedAtPort(port: ResolvedPort) = Unit
    }

    private lateinit var world: GameWorld
    private val talk get() = world.tavernTalk

    @BeforeTest
    fun setUp() {
        MarketState.reset()
        GameClock.reset()
        world = GameWorld(worldMap, ports, Player(), Silent)
    }

    private fun drain(port: String, good: Good, units: Int) = repeat(units) { MarketState.onBuy(port, good) }

    private fun minutesPass(minutes: Int) = GameClock.update(minutes * 60f)

    @Test
    fun `the sorest want of the whole sea is told first, however far off it is`() {
        drain("Oranjestad", Good.SUGAR, 11) // small town: 11 units leave next to nothing
        drain("Santiago de Cuba", Good.CLOTH, 9) // next door to Havana, and only half gone
        repeat(20) { seed ->
            GameRandom.withSeed(seed.toLong()) {
                talk.toldAt = null
                assertEquals(
                    TavernTalk.News(TavernTalk.Kind.SHORTAGE, "Oranjestad", Good.SUGAR, utmost = true),
                    talk.ask("Havana").first()
                )
            }
        }
    }

    @Test
    fun `never more than three things, and each of them true`() {
        GameRandom.withSeed(5L) {
            MarketState.openForTrade()
            repeat(10) {
                talk.toldAt = null
                val news = talk.ask("Havana")
                assertTrue(news.size in 1..3, "$news")
                assertEquals(news.toSet().size, news.size, "said twice: $news")
                for (item in news) {
                    if (item.lasting) assertNotNull(MarketState.swing(item.port, item.good), "$item with nothing behind it")
                    if (item.kind == TavernTalk.Kind.POOR_YEAR) {
                        assertEquals(Swing.SLACK, MarketState.swing(item.port, item.good), "$item is not so")
                        assertEquals(true, MarketState.makes(item.port, item.good), "$item, in a town that never had any")
                        continue
                    }
                    val cheap = MarketState.notability(item.port, item.good)
                    assertEquals(item.kind == TavernTalk.Kind.GLUT, cheap, "$item is not so")
                    val fill = MarketState.fill(item.port, item.good)
                    if (item.utmost) assertTrue(fill <= 0.151f || fill >= 0.849f, "$item with the store at $fill")
                }
            }
        }
    }

    @Test
    fun `the same news goes round for ten minutes, in every port, and then there is other news`() {
        GameRandom.withSeed(5L) {
            drain("Oranjestad", Good.SUGAR, 11)
            val first = talk.ask("Havana")
            drain("Campeche", Good.CLOTH, 20)
            minutesPass(9)
            assertEquals(first, talk.ask("Nassau"), "walked next door and heard something new")
            minutesPass(2)
            assertTrue(talk.ask("Nassau").any { it.port == "Campeche" }, "eleven minutes on and nobody has heard of Campeche")
        }
    }

    @Test
    fun `a port is no news to someone standing in it, or just back from it`() {
        drain("Oranjestad", Good.SUGAR, 11)
        assertTrue(talk.ask("Oranjestad").none { it.port == "Oranjestad" })

        talk.toldAt = null
        talk.calledAt("Oranjestad")
        assertTrue(talk.ask("Havana").none { it.port == "Oranjestad" }, "told the player what they had just seen")

        minutesPass(11)
        assertTrue(talk.ask("Havana").any { it.port == "Oranjestad" })
    }

    @Test
    fun `a cargo that went down is told of, and in time forgotten`() {
        world.merchantmen.lostCargoes += LostCargo(Good.TOBACCO, "Santo Domingo", GameClock.totalGameMinutes)
        assertEquals(
            listOf("A cargo of tobacco never reached Santo Domingo."),
            talk.ask("Havana").map { it.words() }
        )
        minutesPass(21)
        assertTrue(talk.ask("Havana").isEmpty(), "still talking about it")
    }

    // --- what the pirates are about --------------------------------------------------------------

    private fun raid(kind: RaidKind, a: String, b: String = "") = PirateRaid(
        a, b, Vector2(), 240f, 600f, 600f, Vector2(), kind
    ).also {
        it.phase = RaidPhase.RAIDING
        it.markAnnounced()
        world.raids.active = it
    }

    @Test
    fun `pirates are told of before anything else, and at once`() {
        drain("Oranjestad", Good.SUGAR, 11)
        assertEquals(listOf("Oranjestad is all but out of sugar. Name your price."), talk.tell("Havana").take(1))

        raid(RaidKind.SIEGE, "Portobelo")
        assertEquals(
            listOf("Pirates lie off Portobelo, and hardly a ship goes in or out.", "Oranjestad is all but out of sugar. Name your price."),
            talk.tell("Havana").take(2),
            "a siege that has begun since the last question is no news yet"
        )
        raid(RaidKind.LANE, "Havana", "Nassau")
        assertTrue(talk.tell("Campeche").first().startsWith("Pirates are hunting between Havana and Nassau"))
        assertTrue(talk.tell("Nassau").none { "Pirates" in it }, "told of what can be seen from the quay")
    }

    @Test
    fun `a raid still gathering is nobody's news`() {
        world.raids.active = PirateRaid(
            "Portobelo", "", Vector2(), 240f, 600f, 600f, Vector2(), RaidKind.SIEGE
        )
        assertTrue(talk.tell("Havana").isEmpty())
    }

    @Test
    fun `a plundered town is told of with what it wants, and its bare wood store is not news twice`() {
        GameRandom.withSeed(5L) {
            MarketState.plunder("Cartagena")
            val told = talk.tell("Havana")
            assertEquals("Pirates have plundered Cartagena. The town is rebuilding, and buys all the wood it can get.", told.first())
            assertTrue(told.drop(1).none { "wood" in it }, "$told")
            assertTrue(told.size > 1 && told.drop(1).all { "Cartagena" in it }, "its bare stores are news too: $told")
        }
    }

    @Test
    fun `nobody goes on talking of full stores in a town that has just been stripped of them`() {
        GameRandom.withSeed(5L) {
            repeat(12) { MarketState.onTraderLands("Portobelo", Good.SILVER) }
            assertTrue(talk.tell("Havana").any { "Portobelo" in it && "silver" in it }, "the sample has nothing to say")
            assertTrue(Good.SILVER in MarketState.plunder("Portobelo"))
            assertEquals(
                listOf("Pirates have plundered Portobelo. The town is rebuilding, and buys all the wood it can get."),
                talk.tell("Havana").filter { "Portobelo" in it }
            )
        }
    }

    @Test
    fun `how a raid came out is told for a while`() {
        world.raids.latest = RaidOutcome(RaidKind.SIEGE, "Portobelo", "", RaidEnding.BEATEN_BACK, GameClock.totalGameMinutes)
        assertEquals(listOf("Portobelo has beaten the pirates off."), talk.tell("Havana"))
        assertTrue(talk.tell("Portobelo").isEmpty(), "told the town its own story")
        minutesPass(21)
        assertTrue(talk.tell("Havana").isEmpty())
    }

    @Test
    fun `never more than three things in all, whatever is going on`() {
        GameRandom.withSeed(5L) {
            MarketState.openForTrade()
            MarketState.plunder("Cartagena")
            world.raids.latest = RaidOutcome(RaidKind.SIEGE, "Portobelo", "", RaidEnding.BEATEN_BACK, GameClock.totalGameMinutes)
            raid(RaidKind.SIEGE, "Nassau")
            val told = talk.tell("Havana")
            assertEquals(3, told.size, "$told")
            assertEquals(2, told.count { "irates" in it }, "nothing but pirates: $told")
            assertTrue(told.none { "Portobelo has beaten" in it }, "old news, with Nassau under siege: $told")
        }
    }

    // --- reasons -----------------------------------------------------------------------------------

    private fun swing(port: String, good: Good, mood: Float) = MarketState.restore(emptyMap(), mapOf("$port|${good.name}" to mood))

    @Test
    fun `a price with a reason to it is told with the reason`() {
        GameRandom.withSeed(5L) {
            swing("Havana", Good.CLOTH, 1.9f)
            repeat(24) { MarketState.update(10f) } // four minutes of a garrison buying cloth
            var news = talk.ask("Cartagena").first { it.good == Good.CLOTH && it.port == "Havana" }
            assertTrue(news.lasting && !news.utmost)
            assertEquals("In Havana a new garrison has come and wants cloth. Cloth will be dear there for a good while.", news.words())

            drain("Havana", Good.CLOTH, 20) // and then somebody buys up what there was
            talk.toldAt = null
            news = talk.ask("Cartagena").first { it.good == Good.CLOTH && it.port == "Havana" }
            assertTrue(news.lasting && news.utmost)
            assertEquals("In Havana a new garrison has come and wants cloth. There is hardly any left: name your price.", news.words())
        }
    }

    @Test
    fun `a store merely bought empty has no reason to it`() {
        drain("Havana", Good.CLOTH, 40)
        assertEquals(false, talk.ask("Cartagena").first { it.port == "Havana" }.lasting)
    }

    @Test
    fun `a bad year in a town known for the good is news although nothing there is dear`() {
        GameRandom.withSeed(5L) {
            swing("Veracruz", Good.SILVER, -1.9f)
            assertEquals(
                listOf("In Veracruz the mule trains are late with the silver. Silver is not as cheap there as usual."),
                talk.ask("Cartagena").filter { it.kind == TavernTalk.Kind.POOR_YEAR }.map { it.words() }
            )
        }
    }

    @Test
    fun `every good has a reason to be dear, cheap and short, and each makes a sentence`() {
        for (good in Good.entries) {
            for (kind in listOf(TavernTalk.Kind.SHORTAGE, TavernTalk.Kind.GLUT, TavernTalk.Kind.POOR_YEAR)) {
                for (utmost in listOf(false, true)) {
                    val words = TavernTalk.News(kind, "Santiago de Cuba", good, utmost, lasting = true).words()
                    assertTrue(words.startsWith("In Santiago de Cuba ") && words.endsWith("."), words)
                    assertTrue(words.length < 130, "${words.length}: $words")
                }
            }
        }
        // And the same in the town itself, where it has one line of the market to go on.
        for (port in ports) for (good in Good.entries) for (mood in listOf(1.9f, -1.9f)) {
            swing(port.port.name, good, mood)
            val line = talk.ofTown(port.port.name) ?: continue
            assertTrue(good.displayName.lowercase() in line, "which good is it? $line")
            assertTrue(line.length <= 69, "${line.length} letters, and the market has room for 69: $line")
        }
    }

    // --- the town one is standing in ----------------------------------------------------------------

    @Test
    fun `a town has its own line to say, the most pressing thing first`() {
        assertNull(talk.ofTown("Havana"), "an ordinary day")

        swing("Havana", Good.CLOTH, 1.9f)
        assertEquals("A new garrison has come and wants cloth: dear for a good while.", talk.ofTown("Havana"))
        swing("Havana", Good.TOBACCO, -1.9f)
        assertEquals("It has been a poor year for tobacco: not as cheap as usual.", talk.ofTown("Havana"))
        swing("Havana", Good.CLOTH, -1.9f)
        assertNull(talk.ofTown("Havana"), "nobody wants cloth, and that is no news")

        MarketState.plunder("Havana")
        repeat(3) { MarketState.onSell("Havana", Good.WOOD) }
        assertEquals("Rebuilding after the raid: 37 wood still wanted.", talk.ofTown("Havana"))
        raid(RaidKind.SIEGE, "Havana")
        assertTrue(talk.ofTown("Havana")!!.startsWith("Pirates lie off the harbour"))
        assertNull(talk.ofTown("Nassau"))
    }
}
