package com.portroyale.tiny.world

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.utils.GdxNativesLoader
import com.portroyale.tiny.diagnostics.GameRandom
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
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
}
