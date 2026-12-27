"""
The land and sea the game sails on, made from the painted map.

The game never asks the picture where the water is (see WorldMap.kt): it reads a mask, a file of its
own, white for sea. That leaves the painting free to be painted any way at all - and it leaves the two
free to disagree. The first mask (0.4.5.9) was made once, apart from the painting, and was a couple of
pixels out along most of the coast; in squares ten units wide that was enough for ships to sail over
the tip of every other cape.

So the mask is made from the painting, by this script, and never touched by hand. Repaint the map, or
any piece of its coast, and run it again; LandMaskTest fails if somebody forgets.

Usage (from the repo root; needs: pip install -r tools/art/requirements.txt):

  python tools/art/land_mask.py                      # writes assets/maps/caribbean_mask.png
  python tools/art/land_mask.py --preview mask.png   # writes nothing but the land laid over the map

How it tells land from water: sea, shallows and surf are bluer than they are red, sand and forest are
not. The pale banks of the Bahamas are neither, being nearly white, and are taken for shallows: that
is what they are. And an islet a dozen units across is mostly surf, with too little sand in the middle of it to
count: it is known by being small, pale all over, and sand at heart.

One square of the mask is one square of the game's own chart, CELL units wide, and is land as soon as
a tenth of it is painted land - a ship is steered by squares, and a square that is mostly water still
has the beach in it. What is left of the sea is one piece: a lake, or a lagoon with no way out, is
where a ship could be put and never leave.
"""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

WORLD_W, WORLD_H = 4000, 2688  # MapProjection.MAP_WIDTH and MAP_HEIGHT, in world units
CELL = 10  # the cell size WorldMap is built with
MASK_PER_UNIT = 0.5  # mask pixels to a world unit

BLUER_THAN_RED = 12
PALE = 185  # no channel darker than this: the white of a bank, not of sand
PALE_LEAST_BLUE = -14
LAND_SHARE = 0.10
WATER_SPECK, LAND_SPECK = 60, 12  # square units: a puddle ashore, a stroke of the brush at sea
SURF_BLUE, SURF_LIGHT = 80, 55  # surf: no bluer than this over red, and no channel darker than this
ISLET_LEAST, ISLET_MOST = 45, 300  # square units, surf and all
ISLET_ON_THE_CHART = 0.25  # with this much of it painted land it is found without this


def painted_water(painting: Image.Image) -> np.ndarray:
    """What the eye takes for water, one pixel to a world unit, north at the top."""
    rgb = np.asarray(painting.convert("RGB").resize((WORLD_W, WORLD_H), Image.BOX)).astype(int)
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    pale = (np.min(rgb, axis=2) > PALE) & (b - r > PALE_LEAST_BLUE)
    water = (b - r > BLUER_THAN_RED) | pale
    water &= ~specks(water, WATER_SPECK)
    water |= specks(~water, LAND_SPECK)
    return water & ~islets(rgb, water)


def islets(rgb: np.ndarray, water: np.ndarray) -> np.ndarray:
    """The islets that are more surf than sand, with their surf: a ship is not to be seen lying on one."""
    redness = rgb[..., 2] - rgb[..., 0]
    surf = (redness < SURF_BLUE) & (rgb.min(axis=2) > SURF_LIGHT)
    labels, _ = ndimage.label(ndimage.binary_closing(surf, iterations=2))
    size = np.bincount(labels.ravel())
    found = np.zeros(water.shape, bool)
    for number, place in enumerate(ndimage.find_objects(labels), 1):
        if not ISLET_LEAST <= size[number] <= ISLET_MOST:
            continue
        here = labels[place] == number
        if redness[place][here].min() <= BLUER_THAN_RED and (~water)[place][here].mean() < ISLET_ON_THE_CHART:
            found[place] |= here
    return found


def specks(what: np.ndarray, smaller_than: int) -> np.ndarray:
    labels, _ = ndimage.label(what)
    size = np.bincount(labels.ravel())
    size[0] = smaller_than
    return (size < smaller_than)[labels]


def sea_squares(water: np.ndarray) -> np.ndarray:
    """The game's chart: a row of squares for every CELL units, the southernmost first."""
    rows, cols = WORLD_H // CELL, WORLD_W // CELL
    chart = water[WORLD_H - rows * CELL :].reshape(rows, CELL, cols, CELL).mean((1, 3))[::-1]
    sea = chart >= 1 - LAND_SHARE
    # Joined by their sides: a ship cannot be steered through the point where two squares touch.
    labels, _ = ndimage.label(sea)
    size = np.bincount(labels.ravel())
    size[0] = 0
    return labels == np.argmax(size)


def mask_picture(sea: np.ndarray) -> Image.Image:
    square = int(CELL * MASK_PER_UNIT)
    pixels = np.repeat(np.repeat(sea[::-1], square, 0), square, 1)
    over = int(WORLD_H * MASK_PER_UNIT) - pixels.shape[0]  # the strip north of the last whole row
    pixels = np.vstack([np.repeat(pixels[:1], over, 0), pixels])
    return Image.fromarray(np.where(pixels, 255, 0).astype(np.uint8)).convert("RGB")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--painting", type=Path, default=Path("assets/maps/caribbean.jpg"))
    parser.add_argument("--out", type=Path, default=Path("assets/maps/caribbean_mask.png"))
    parser.add_argument("--preview", type=Path, help="write the painting with the land laid over it, and no mask")
    args = parser.parse_args()

    painting = Image.open(args.painting)
    sea = sea_squares(painted_water(painting))
    mask = mask_picture(sea)
    print(f"{sea.sum()} squares of sea, {sea.size - sea.sum()} of land")
    if args.preview:
        under = np.asarray(painting.convert("RGB").resize(mask.size, Image.LANCZOS)).astype(int)
        land = np.asarray(mask)[..., :1] == 0
        Image.fromarray(np.where(land, (under + (255, 0, 0)) // 2, under).astype(np.uint8)).save(args.preview)
        print(f"wrote {args.preview}")
        return
    mask.save(args.out, optimize=True)
    print(f"wrote {args.out}")


if __name__ == "__main__":
    main()
