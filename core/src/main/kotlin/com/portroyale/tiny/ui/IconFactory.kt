package com.portroyale.tiny.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.math.Vector2
import com.portroyale.tiny.economy.Good
import com.portroyale.tiny.world.ToastIcon
import kotlin.math.abs

/** Small hand-drawn pictograms (Pixmap primitives only, no external art dependency) used as
 *  icons in the port hub and its sub-screens. Every icon gets a 1px dark outline traced
 *  automatically around its silhouette in [finish] - the single biggest thing that made these
 *  read as "pixel art" instead of flat vector shapes, and it's applied uniformly so every icon
 *  shares the same look regardless of how each one is drawn. Built once on first use and cached
 *  for the lifetime of the app, same lazy-singleton pattern as AudioManager. */
object IconFactory {
    private const val SIZE = 64
    /** Twice the ordinary frame. It is drawn that much larger too, so it grows outwards and the
     *  picture inside keeps its room. */
    private const val BOLD_FRAME = 14
    private val OUTLINE_COLOR = Color.valueOf("1A120A")
    /** The ring round a hunted ship, in pixels of its own picture. */
    private const val RING_SIZE = 128
    private const val RING_HALF_WIDTH = 3.5f
    private const val RING_RIM = 2f
    private val RING_COLOR = Color.valueOf("FFD24A")

    val market: Texture by lazy { buildArtIcon("sprites/icons/market.png") }
    val shipyard: Texture by lazy { buildArtIcon("sprites/icons/shipyard.png") }
    val fortress: Texture by lazy { buildArtIcon("sprites/icons/fortress.png") }
    val tavern: Texture by lazy { buildArtIcon("sprites/icons/tavern.png") }
    /** A painted colonial town rather than the drawn-in-code stone tower below. Kept as art
     *  because a whole harbour town reads at a glance where an abstract marker does not. */
    val port: Texture by lazy { buildArtIcon("sprites/icons/port_town.png") }
    /** Drawn behind a good icon on the map to flag it as notably cheap (surplus) or notably
     *  expensive (shortage) at that port - see MarketState.notability. The bold ones say the
     *  town's store is nearly full, or nearly empty - see MarketSigns. */
    val surplusFrame: Texture by lazy { buildFrameIcon(Color.valueOf("3E8E41")) }
    val shortageFrame: Texture by lazy { buildFrameIcon(Color.valueOf("A61C1C")) }
    val surplusFrameBold: Texture by lazy { buildFrameIcon(Color.valueOf("3E8E41"), BOLD_FRAME) }
    val shortageFrameBold: Texture by lazy { buildFrameIcon(Color.valueOf("A61C1C"), BOLD_FRAME) }
    /** Soft, smoothly-filtered glow marking the port the player's ship is currently docked at -
     *  deliberately not run through [finish]'s pixel-art outline, since a glow should be soft. */
    val dockedGlow: Texture by lazy { buildGlowIcon() }
    /** What is left on the water where a ship went down: planks and a barrel, when there is something among them to
     *  be had, and planks alone when there is not, or not any more - see tools/art/wreckage.py. */
    val wreckage: Texture by lazy { buildArtIcon("sprites/sea/wreckage.png") }
    val planks: Texture by lazy { buildArtIcon("sprites/sea/planks.png") }
    /** Stands for a whole fight too far off to be made out. */
    val battle: Texture by lazy { buildBattleIcon() }
    /** One white pixel, for bars and splinters of any colour. */
    val blank: Texture by lazy { buildBlank() }
    /** The ring round the ship the player is after - hollow, so that the ship in it is seen as she is. */
    val huntRing: Texture by lazy { buildRingIcon() }
    /** Reward icons for the sea-event toast (see EventToastUI) - gold/goods chests reuse
     *  [coin]/a good's own icon, so these two cover the bottle and castaway cases specifically. */
    /** The purse: painted art now, not the drawn-in-code disc it used to be. It stands in for the
     *  word "Gold" everywhere a screen used to spell it out. */
    val coin: Texture by lazy { buildArtIcon("sprites/icons/gold.png") }

    /** The hold, standing in for the word "Cargo" the same way. */
    val cargo: Texture by lazy { buildArtIcon("sprites/icons/cargo.png") }
    val bottle: Texture by lazy { buildBottleIcon() }
    val castaway: Texture by lazy { buildCastawayIcon() }
    val warehouse: Texture by lazy { buildArtIcon("sprites/icons/warehouse.png") }
    val property: Texture by lazy { buildPropertyIcon() }
    val debt: Texture by lazy { buildDebtIcon() }
    /** The game-speed HUD control (see HudOverlayUI.setGameSpeed/GameSpeed) - a plain clock face,
     *  no motion cues drawn in since the speed VALUE is shown as a label next to it. */
    val clock: Texture by lazy { buildClockIcon() }

    private val goodIcons = mutableMapOf<Good, Texture>()
    private val captainPortraits = mutableMapOf<Int, Texture>()

    /** A good's painted icon, from sprites/goods/ - named after the enum constant, so adding a
     *  good means adding one file with the matching name. AssetIntegrityTest will not catch a
     *  missing one (the path is built at runtime), but the market screen will, loudly. */
    fun iconFor(good: Good): Texture =
        goodIcons.getOrPut(good) { buildArtIcon("sprites/goods/${good.name.lowercase()}.png") }

    /** The picture for a toast the world raised - the world names the icon (it may not load a
     *  texture, see GameWorld), this is where the name becomes a picture. */
    fun iconFor(icon: ToastIcon): Texture = when (icon) {
        ToastIcon.Coin -> coin
        ToastIcon.Bottle -> bottle
        ToastIcon.Castaway -> castaway
        ToastIcon.Debt -> debt
        ToastIcon.Property -> property
        ToastIcon.Warehouse -> warehouse
        is ToastIcon.Cargo -> iconFor(icon.good)
    }

    /** A simple procedural bust portrait for a hired-captain candidate (see TavernUI) - [seed]
     *  (e.g. the candidate's own name.hashCode()) deterministically picks skin/hair/coat color so
     *  the same captain always shows the same face, without needing commissioned portrait art. */
    fun portraitFor(seed: Int): Texture = captainPortraits.getOrPut(seed) { buildCaptainPortrait(seed) }

    fun dispose() {
        market.dispose()
        shipyard.dispose()
        fortress.dispose()
        tavern.dispose()
        port.dispose()
        surplusFrame.dispose()
        shortageFrame.dispose()
        surplusFrameBold.dispose()
        shortageFrameBold.dispose()
        dockedGlow.dispose()
        huntRing.dispose()
        wreckage.dispose()
        planks.dispose()
        battle.dispose()
        blank.dispose()
        coin.dispose()
        cargo.dispose()
        bottle.dispose()
        castaway.dispose()
        warehouse.dispose()
        property.dispose()
        debt.dispose()
        goodIcons.values.forEach { it.dispose() }
        captainPortraits.values.forEach { it.dispose() }
    }

    private fun blank(): Pixmap {
        val pixmap = Pixmap(SIZE, SIZE, Pixmap.Format.RGBA8888)
        pixmap.setColor(0f, 0f, 0f, 0f)
        pixmap.fill()
        return pixmap
    }

    private fun finish(pixmap: Pixmap): Texture {
        outline(pixmap)
        val texture = Texture(pixmap)
        pixmap.dispose()
        return texture
    }

    /** Traces a 1px outline around whatever's already drawn: any transparent pixel that's
     *  4-directionally adjacent to an opaque one gets painted [OUTLINE_COLOR]. Works on any
     *  silhouette automatically, no matter how many primitives it's built from. */
    private fun outline(pixmap: Pixmap) {
        val w = pixmap.width
        val h = pixmap.height
        val opaque = Array(w) { x -> BooleanArray(h) { y -> (pixmap.getPixel(x, y) and 0xFF) != 0 } }
        pixmap.setColor(OUTLINE_COLOR)
        for (x in 0 until w) {
            for (y in 0 until h) {
                if (opaque[x][y]) continue
                val touchesShape =
                    (x > 0 && opaque[x - 1][y]) || (x < w - 1 && opaque[x + 1][y]) ||
                        (y > 0 && opaque[x][y - 1]) || (y < h - 1 && opaque[x][y + 1])
                if (touchesShape) pixmap.drawPixel(x, y)
            }
        }
    }

    /** Loads one of the hand-painted (AI-generated, background-removed) port-menu icons from
     *  disk - unlike the other icons here, these are not built from Pixmap primitives, so they
     *  skip [finish]'s pixel-art outline pass. Mipmapped + linearly filtered since the source art
     *  is ~5x the 64x64 display size and would alias badly under nearest-neighbor minification. */
    private fun buildArtIcon(path: String): Texture {
        val texture = Texture(Gdx.files.internal(path), true)
        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
        return texture
    }

    /** Map marker for a port: a couple of house silhouettes plus a small flagged dock post,
     *  standing in for real city art (drawn at a fixed world size, same technique as the ship
     *  sprite) until the map has room for actual settlement art. */
    /** Map marker for a port: one bold watchtower silhouette (not the 3-turret Fortress icon -
     *  distinguishable at a glance, same "stone castle" language) with simple two-tone shading
     *  for volume. Drawn big and simple on purpose, since this renders tiny on the world map. */
    /** The original hand-coded marker. Superseded by the painted town above; kept for the
     *  moment so the two can be compared without digging through history. */
    @Suppress("unused")
    private fun buildPortIcon(): Texture {
        val pm = blank()
        val stoneDark = Color.valueOf("6E695F")
        val stoneLit = Color.valueOf("9C958A")
        val stoneShadow = Color.valueOf("4E4A42")

        // tower body: dark base, lit face on the left, shadow strip down the right edge
        pm.setColor(stoneDark)
        pm.fillRectangle(16, 20, 32, 38)
        pm.setColor(stoneLit)
        pm.fillRectangle(18, 22, 22, 36)
        pm.setColor(stoneShadow)
        pm.fillRectangle(42, 22, 6, 36)

        // crenellations along the top
        pm.setColor(stoneDark)
        pm.fillRectangle(16, 12, 8, 10)
        pm.fillRectangle(28, 12, 8, 10)
        pm.fillRectangle(40, 12, 8, 10)

        // doorway
        pm.setColor(Color.valueOf("241609"))
        pm.fillRectangle(25, 42, 14, 16)

        // flagpole + flag
        pm.setColor(Color.valueOf("5A4530"))
        pm.fillRectangle(31, 2, 2, 12)
        pm.setColor(Color.valueOf("A61C1C"))
        pm.fillTriangle(33, 3, 33, 11, 46, 6)

        return finish(pm)
    }

    /** A hollow colored square ring - a good icon is drawn on top of this (smaller, centered)
     *  wherever it's shown as notably cheap/expensive on the map. */
    private fun buildFrameIcon(color: Color, thickness: Int = 8): Texture {
        val pm = blank()
        pm.setColor(color)
        pm.fillRectangle(0, 0, SIZE, thickness)
        pm.fillRectangle(0, SIZE - thickness, SIZE, thickness)
        pm.fillRectangle(0, 0, thickness, SIZE)
        pm.fillRectangle(SIZE - thickness, 0, thickness, SIZE)
        return finish(pm)
    }

    private fun buildGlowIcon(): Texture {
        val pm = blank()
        val center = SIZE / 2
        pm.setColor(Color(0.55f, 0.1f, 0.85f, 0.28f))
        pm.fillCircle(center, center, SIZE / 2)
        pm.setColor(Color(0.68f, 0.15f, 0.95f, 0.55f))
        pm.fillCircle(center, center, SIZE / 3)
        pm.setColor(Color(0.88f, 0.55f, 1f, 0.9f))
        pm.fillCircle(center, center, SIZE / 6)
        val texture = Texture(pm)
        pm.dispose()
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        return texture
    }

    /** Worked out pixel by pixel: the hairline of drawCircle breaks up when it is drawn small. Gold
     *  between two dark rims, because gold alone is lost over sand and shallows. */
    private fun buildRingIcon(): Texture {
        val pm = Pixmap(RING_SIZE, RING_SIZE, Pixmap.Format.RGBA8888)
        pm.blending = Pixmap.Blending.None
        val centre = RING_SIZE / 2f
        for (y in 0 until RING_SIZE) {
            for (x in 0 until RING_SIZE) {
                val out = Vector2.dst(x + 0.5f, y + 0.5f, centre, centre)
                val off = abs(out - (centre - RING_HALF_WIDTH - RING_RIM - 1f))
                val colour = if (off <= RING_HALF_WIDTH) RING_COLOR else OUTLINE_COLOR
                val alpha = (RING_HALF_WIDTH + RING_RIM + 0.5f - off).coerceIn(0f, 1f)
                pm.setColor(colour.r, colour.g, colour.b, alpha)
                pm.drawPixel(x, y)
            }
        }
        val texture = Texture(pm, true)
        pm.dispose()
        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
        return texture
    }

    private fun buildBlank(): Texture {
        val pm = Pixmap(1, 1, Pixmap.Format.RGBA8888)
        pm.setColor(Color.WHITE)
        pm.fill()
        val texture = Texture(pm)
        pm.dispose()
        return texture
    }

    /** Two cutlasses crossed. */
    private fun buildBattleIcon(): Texture {
        val pm = blank()
        for (flip in listOf(false, true)) {
            fun x(at: Int) = if (flip) SIZE - 1 - at else at
            pm.setColor(Color.valueOf("E9E4D8"))
            for (i in 0..38) pm.fillCircle(x(12 + i), 50 - i + (i * i) / 190, if (i > 34) 1 else 3)
            pm.setColor(Color.valueOf("D9A24A"))
            for (i in -7..7) pm.fillCircle(x(17 + i), 45 + i, 2)
            pm.setColor(Color.valueOf("6E4A2E"))
            for (i in 0..8) pm.fillCircle(x(12 - i), 50 + i, 2)
        }
        return finish(pm)
    }

    private fun buildBottleIcon(): Texture {
        val pm = blank()
        pm.setColor(Color.valueOf("2E6E4A"))
        pm.fillRectangle(27, 8, 10, 12)
        pm.fillTriangle(20, 20, 44, 20, 32, 12)
        pm.fillRectangle(18, 20, 28, 34)
        pm.setColor(Color.valueOf("4A9E6E"))
        pm.fillRectangle(21, 26, 22, 24)
        pm.setColor(Color.valueOf("D8C8A8"))
        pm.fillRectangle(25, 6, 14, 6)
        return finish(pm)
    }

    private fun buildCastawayIcon(): Texture {
        val pm = blank()
        val skin = Color.valueOf("C98A5E")
        val water = Color.valueOf("3E7EA8")
        pm.setColor(water)
        pm.fillRectangle(4, 44, 56, 12)
        pm.setColor(skin)
        pm.fillCircle(32, 22, 12)
        pm.fillRectangle(22, 32, 20, 16)
        pm.setColor(Color.valueOf("8A5A2E"))
        pm.fillRectangle(12, 40, 14, 6)
        pm.fillRectangle(38, 40, 14, 6)
        return finish(pm)
    }

    private fun buildPropertyIcon(): Texture {
        val pm = blank()
        pm.setColor(Color.valueOf("6E4A2E"))
        pm.fillRectangle(10, 20, 44, 10)
        pm.setColor(Color.valueOf("9C6E3E"))
        pm.fillRectangle(10, 30, 44, 26)
        pm.setColor(Color.valueOf("D9A24A"))
        pm.fillRectangle(14, 34, 15, 10)
        pm.fillRectangle(35, 34, 15, 10)
        pm.fillRectangle(14, 48, 15, 6)
        pm.fillRectangle(35, 48, 15, 6)
        pm.setColor(Color.valueOf("5A3A20"))
        pm.drawRectangle(10, 20, 44, 10)
        return finish(pm)
    }

    private fun buildDebtIcon(): Texture {
        val pm = blank()
        pm.setColor(Color.valueOf("2E2A24"))
        pm.fillRectangle(16, 8, 32, 48)
        pm.setColor(Color.valueOf("D9CBA8"))
        pm.fillRectangle(19, 11, 26, 42)
        pm.setColor(Color.valueOf("8A1C1C"))
        pm.fillRectangle(23, 18, 18, 3)
        pm.fillRectangle(23, 26, 18, 3)
        pm.fillRectangle(23, 34, 12, 3)
        pm.setColor(Color.valueOf("D9A24A"))
        pm.fillCircle(32, 48, 8)
        pm.setColor(Color.valueOf("6E4A0E"))
        pm.drawCircle(32, 48, 8)
        return finish(pm)
    }

    private fun buildClockIcon(): Texture {
        val pm = blank()
        pm.setColor(Color.valueOf("6E4A2E"))
        pm.fillCircle(32, 32, 24)
        pm.setColor(Color.valueOf("D9CBA8"))
        pm.fillCircle(32, 32, 19)
        pm.setColor(Color.valueOf("2E2A24"))
        pm.fillRectangle(31, 16, 2, 17)
        pm.fillRectangle(32, 31, 12, 2)
        pm.setColor(Color.valueOf("D9A24A"))
        pm.fillCircle(32, 32, 3)
        return finish(pm)
    }

    private val PORTRAIT_SKIN_TONES = listOf("E8B48C", "C68642", "8D5524", "FFDBAC", "A9702E")
    private val PORTRAIT_HAIR_COLORS = listOf("2B1B0E", "5C4033", "1A1A1A", "B8860B", "D3D3D3", "7B3F00")
    private val PORTRAIT_COAT_COLORS = listOf("2E4E6E", "6E2E2E", "2E6E4A", "5A3E7A", "6E5A2E", "2E2E6E")

    /** A small bust: hair drawn as a wider circle behind/above a smaller, lower face circle so it
     *  only peeks out around the top and sides, plus a coat-colored shoulder block - randomized
     *  by [seed] from a few hand-picked palettes so candidates read as visually distinct people. */
    private fun buildCaptainPortrait(seed: Int): Texture {
        val rng = kotlin.random.Random(seed)
        val pm = blank()
        val skin = Color.valueOf(PORTRAIT_SKIN_TONES[rng.nextInt(PORTRAIT_SKIN_TONES.size)])
        val hair = Color.valueOf(PORTRAIT_HAIR_COLORS[rng.nextInt(PORTRAIT_HAIR_COLORS.size)])
        val coat = Color.valueOf(PORTRAIT_COAT_COLORS[rng.nextInt(PORTRAIT_COAT_COLORS.size)])

        pm.setColor(coat)
        pm.fillRectangle(8, 48, 48, 16)

        pm.setColor(hair)
        pm.fillCircle(32, 29, 17)

        pm.setColor(skin)
        pm.fillCircle(32, 33, 14)

        pm.setColor(Color.valueOf("1A120A"))
        pm.fillCircle(27, 33, 1)
        pm.fillCircle(37, 33, 1)

        return finish(pm)
    }
}
