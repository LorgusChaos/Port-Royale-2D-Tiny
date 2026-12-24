package com.portroyale.tiny.ui

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.portroyale.tiny.audio.AudioManager
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.economy.MarketState
import com.portroyale.tiny.economy.Player
import com.portroyale.tiny.factions.Faction
import com.portroyale.tiny.factions.buyPriceMultiplier
import com.portroyale.tiny.factions.sellPriceMultiplier
import com.portroyale.tiny.world.Ports

// Columns and row heights on the frame's design canvas. PortFrameArt.MARKET leaves 828x621 of
// clear parchment between the stalls, and ten goods, two header lines and what there is to say of
// the town have to fit in it without a scroll bar - no other screen here has one.
// 40 + 32 + 10x49 + 54 = 616 of the 621.
private const val BUY_PRICE_COL = 92f
private const val BUY_COL = 120f
private const val ICON_COL = 46f
private const val NAME_COL = 230f
private const val SELL_PRICE_COL = 92f
private const val SELL_COL = 120f
private const val HOLD_COL = 78f
private const val CELL_PAD = 4f
private const val HEADER_H = 40f
private const val CAPTION_H = 32f
private const val ROW_H = 49f
/** The painted Buy/Sell plates are 452x139, so their height follows from the column width - a
 *  plate stretched to a taller cell would just look stretched. */
private const val BUTTON_H = 36f
private const val BUTTON_FONT_SCALE = 0.72f
/** The word or two under the goods on the town itself. As wide as the rows and no wider, or a long
 *  one pushes the columns apart; two lines hold the longest there is. */
private const val TOWN_LINE_W = BUY_PRICE_COL + BUY_COL + ICON_COL + NAME_COL + SELL_PRICE_COL + SELL_COL + HOLD_COL
private const val TOWN_LINE_H = 54f
private const val TOWN_LINE_FONT_SCALE = 0.8f
private const val LIVE_TEXT_INTERVAL = 0.25f

/** Goods market sub-screen: buy/sell one unit at a time. Price = port's historical bias x
 *  current supply/demand (MarketState) x buy/sell spread x reputation with the port's faction -
 *  buying nudges that good's stock down (price rises), selling nudges it up (price falls).
 *  Selling also takes a side: it raises standing with this port's faction and lowers it with the
 *  other three (see Player.recordSale); buying is neutral. Drawn inside the market's own painted
 *  shopfront ([PortFrameArt.MARKET]) - the nameplate carries the port and the purse, the
 *  parchment carries the rows, and the frame's painted (X) returns to the hub.
 *
 *  Under the rows stands what [townNews] has to say of the port: pirates off the harbour, wood
 *  wanted to rebuild, why a price will stay where it is. Nothing at all on an ordinary day. */
class MarketUI(private val player: Player, private val townNews: (String) -> String?, private val onBack: () -> Unit) {

    val stage = Stage(UiScale.viewport())

    private val skin = UiSkinFactory.build()
    private val frame = PortFrame(skin, PortFrameArt.MARKET) { leave() }

    private lateinit var standingLabel: Label
    private lateinit var townLabel: Label
    private val buyPriceLabels = mutableMapOf<Good, Label>()
    private val sellPriceLabels = mutableMapOf<Good, Label>()
    private val holdLabels = mutableMapOf<Good, Label>()
    private val notabilityFrames = mutableMapOf<Good, Image>()
    private var currentPort = ""
    private var portFaction: Faction? = null
    private var liveTextTimer = 0f

    // Same visual language as the map's surplus/shortage icons (see IconFactory) - built once
    // and reused rather than re-wrapped every refresh().
    private val surplusDrawable = TextureRegionDrawable(TextureRegion(IconFactory.surplusFrame))
    private val shortageDrawable = TextureRegionDrawable(TextureRegion(IconFactory.shortageFrame))
    private val surplusBoldDrawable = TextureRegionDrawable(TextureRegion(IconFactory.surplusFrameBold))
    private val shortageBoldDrawable = TextureRegionDrawable(TextureRegion(IconFactory.shortageFrameBold))

    init {
        stage.addActor(frame.group)
        buildLayout()
        layoutFrame()
    }

    fun open(portName: String) {
        currentPort = portName
        portFaction = Ports.ALL.firstOrNull { it.name == portName }?.faction
        refresh()
    }

    fun render(delta: Float) {
        // Prices drift while game time runs, so the shown numbers follow the live state every
        // 0.25 s of real time instead of only on open and after a trade (REVIEW.md, finding 21).
        liveTextTimer += delta
        if (liveTextTimer >= LIVE_TEXT_INTERVAL) {
            liveTextTimer = 0f
            if (currentPort.isNotEmpty()) updateTexts()
        }
        stage.viewport.apply()
        stage.act(delta)
        stage.draw()
    }

    fun resize(width: Int, height: Int) {
        UiScale.applyResize(stage, width, height)
        layoutFrame()
    }

    fun dispose() {
        stage.dispose()
        skin.dispose()
    }

    private fun layoutFrame() = frame.layout(stage.viewport.worldWidth, stage.viewport.worldHeight)

    private fun leave() {
        AudioManager.playClick()
        onBack()
    }

    private fun buildLayout() {
        val panel = Table()
        panel.top().left()
        val columns = 7

        standingLabel = frame.bodyLabel()
        panel.add(standingLabel).colspan(columns).height(HEADER_H).left().row()

        // Captions on their own line rather than a currency letter in every cell: the old screen
        // told buy from sell by which side of the row the price pill sat on, which stops working
        // once both are plain text on parchment.
        panel.add(caption("buy")).width(BUY_PRICE_COL + BUY_COL).colspan(2).height(CAPTION_H)
        panel.add().colspan(2).width(ICON_COL + NAME_COL).height(CAPTION_H)
        panel.add(caption("sell")).width(SELL_PRICE_COL + SELL_COL).colspan(2).height(CAPTION_H)
        panel.add(caption("hold")).width(HOLD_COL).height(CAPTION_H).row()

        for (good in Good.entries) {
            val buyPriceLabel = frame.bodyLabel(Align.center)
            buyPriceLabels[good] = buyPriceLabel
            panel.add(buyPriceLabel).width(BUY_PRICE_COL).height(ROW_H)

            val buyButton = frame.plateButton("Buy", "button_buy", BUTTON_FONT_SCALE) {
                val price = buyPrice(good)
                if (MarketState.sells(currentPort, good) && player.buy(good, price)) {
                    MarketState.onBuy(currentPort, good)
                    // Buying takes no side and so moves no reputation - see Player.recordSale.
                    AudioManager.playCoins()
                }
                refresh()
            }
            panel.add(buyButton).width(BUY_COL - CELL_PAD).height(BUTTON_H).padRight(CELL_PAD)

            // A surplus/shortage frame sits behind the icon (same visual language as the map),
            // toggled per-refresh via notabilityFrames rather than swapping the icon Image itself.
            val icon = Image(TextureRegionDrawable(TextureRegion(IconFactory.iconFor(good))))
            val notability = Image()
            notabilityFrames[good] = notability
            val iconInset = Table()
            iconInset.add(icon).size(ICON_COL - CELL_PAD * 2)
            panel.add(Stack(notability, iconInset)).size(ICON_COL).height(ROW_H)

            panel.add(frame.bodyLabel().apply { setText(good.displayName) })
                .width(NAME_COL).height(ROW_H).left()

            val sellPriceLabel = frame.bodyLabel(Align.center)
            sellPriceLabels[good] = sellPriceLabel
            panel.add(sellPriceLabel).width(SELL_PRICE_COL).height(ROW_H)

            val sellButton = frame.plateButton("Sell", "button_sell", BUTTON_FONT_SCALE) {
                val price = sellPrice(good)
                if (player.sell(good, price)) {
                    player.recordHelp(portFaction, MarketState.onSell(currentPort, good))
                    player.recordSale(portFaction, price)
                    AudioManager.playCoins()
                }
                refresh()
            }
            panel.add(sellButton).width(SELL_COL - CELL_PAD).height(BUTTON_H).padRight(CELL_PAD)

            val holdLabel = frame.bodyLabel(Align.center)
            holdLabels[good] = holdLabel
            panel.add(holdLabel).width(HOLD_COL).height(ROW_H).row()
        }

        townLabel = frame.bodyLabel(Align.center)
        townLabel.setFontScale(TOWN_LINE_FONT_SCALE)
        townLabel.setWrap(true)
        panel.add(townLabel).colspan(columns).width(TOWN_LINE_W).height(TOWN_LINE_H).row()

        frame.content.add(panel).grow()
    }

    private fun caption(text: String) = frame.bodyLabel(Align.center).apply { setText(text) }

    private fun buyPrice(good: Good): Int {
        val base = MarketState.buyPrice(currentPort, good)
        val faction = portFaction ?: return base
        val rep = player.reputation[faction] ?: 0
        return (base * buyPriceMultiplier(rep)).toInt().coerceAtLeast(1)
    }

    private fun sellPrice(good: Good): Int {
        val base = MarketState.sellPrice(currentPort, good)
        val faction = portFaction ?: return base
        val rep = player.reputation[faction] ?: 0
        return (base * sellPriceMultiplier(rep)).toInt().coerceAtLeast(1)
    }

    private fun refresh() {
        frame.setTitle("Market")
        updateTexts()
    }

    /** Only sets texts on the existing labels - no table rebuild, no new actors - so it is cheap
     *  enough for the live timer in [render] as well as for [refresh]. */
    private fun updateTexts() {
        frame.setStatus(currentPort, player.gold, player.cargoUsed to player.cargoCapacity)
        val faction = portFaction
        standingLabel.setText(
            if (faction != null) {
                "${faction.displayName} standing: ${player.reputationTier(faction).label} " +
                    "(${player.reputation[faction]})   -   ${player.ship.name}"
            } else {
                player.ship.name
            }
        )
        townLabel.setText(townNews(currentPort) ?: "")
        for (good in Good.entries) {
            buyPriceLabels.getValue(good).setText(if (MarketState.sells(currentPort, good)) buyPrice(good).toString() else "-")
            sellPriceLabels.getValue(good).setText(sellPrice(good).toString())
            val held = player.cargo[good] ?: 0
            holdLabels.getValue(good).setText("x$held")
            // Bold as on the map: the store is nearly bursting with it, or all but out of it.
            val bold = MarketState.signs.isBold(currentPort, good)
            notabilityFrames.getValue(good).drawable = when (MarketState.notability(currentPort, good)) {
                true -> if (bold) surplusBoldDrawable else surplusDrawable
                false -> if (bold) shortageBoldDrawable else shortageDrawable
                null -> null
            }
        }
    }
}
