"""
Makes assets/sprites/sea/wreckage.png, broken planks and a barrel, half under water: there is something among
them worth stopping for. And assets/sprites/sea/planks.png, the planks alone: there is not, or not any more.

    python tools/art/wreckage.py
    python tools/art/art.py bleed assets/sprites/sea/wreckage.png
    python tools/art/art.py bleed assets/sprites/sea/planks.png

It is put together out of the barrel the game already has (assets/sprites/icons/cargo.png), and the
planks are cut from its staves, so that the hand is the same as in everything around it. Change what
you like here and run it again rather than touching up the picture. A painted one can take its place
any time: same name, transparent background.
"""
import math
import random
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageEnhance, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
BARREL = Image.open(ROOT / "assets/sprites/icons/cargo.png").convert("RGBA")
OUT = ROOT / "assets/sprites/sea/wreckage.png"
BARE = ROOT / "assets/sprites/sea/planks.png"
CANVAS = (960, 760)
WIDTH = 256  # of the finished sprite: several times what it is ever drawn at

# Left edge and width of the staves worth cutting a plank from, and the rows between the two hoops.
STAVES = ((158, 40), (205, 40), (262, 38), (345, 40), (392, 42), (470, 40), (575, 40), (640, 40))
STAVE_ROWS = (466, 696)
OUTLINE = (30, 19, 12)
RAW_WOOD = (222, 172, 106)
DEEP = (24, 92, 140)
FOAM = (228, 244, 248)


def under_water(im, depth):
    """What is below the surface goes blue and thin; depth(x, y) runs from 0 at the surface to 1."""
    w, h = im.size
    n = 64
    shade = Image.new("L", (n, n))
    shade.putdata([int(255 * max(0, min(1, depth((i % n + .5) * w / n, (i // n + .5) * h / n)))) for i in range(n * n)])
    shade = shade.resize((w, h), Image.BICUBIC)
    alpha = im.getchannel("A")
    im.paste(Image.composite(Image.new("RGB", (w, h), DEEP), im.convert("RGB"), shade.point(lambda v: int(v * .72))))
    im.putalpha(ImageChops.multiply(alpha, shade.point(lambda v: 255 - int(v * .8))))


def plank(length, width, seed, tone, sunk):
    """A board out of one stave: the painted grain runs along it, both ends are splintered, and `sunk` is
    how much of its far end is under."""
    r = random.Random(seed)
    left_edge, stave = r.choice(STAVES)
    grain = BARREL.crop((left_edge, STAVE_ROWS[0], left_edge + stave, STAVE_ROWS[1])).convert("RGB")
    grain = grain.rotate(90, expand=True).resize((length, width), Image.LANCZOS)
    pad = 34
    size = (length + pad * 2, width + pad * 2)
    steps = 5

    def broken_end(x, outward):
        return [(x + outward * (r.uniform(4, 26) if i % 2 else -r.uniform(12, 46)), pad + width * i / steps) for i in range(steps + 1)]

    left, right = broken_end(pad + 22, -1), broken_end(pad + length - 22, 1)
    shape = Image.new("L", size, 0)
    ImageDraw.Draw(shape).polygon(left + right[::-1], fill=255)
    wood = Image.new("RGB", size)
    wood.paste(ImageEnhance.Brightness(grain).enhance(tone), (pad, pad))
    out = Image.new("RGBA", size)
    out.paste(OUTLINE + (255,), (0, 0), shape.filter(ImageFilter.MaxFilter(15)))
    out.paste(wood, (0, 0), shape)
    d = ImageDraw.Draw(out)
    for end in (left, right):
        for p, q in zip(end, end[1:]):
            d.line((*p, *q), fill=RAW_WOOD + (255,), width=8)
    d.line((pad + 46, pad + 7, pad + length - 50, pad + 7), fill=(212, 158, 90, 170), width=6)
    for along in (.17, .8):
        for across in (.3, .7):
            x, y = pad + length * along, pad + width * across
            d.ellipse((x - 7, y - 7, x + 7, y + 7), fill=(38, 26, 20, 255))
    under_water(out, lambda x, y: (x / size[0] - (1 - sunk)) / sunk)
    return out


def barrel(height, angle):
    """The barrel out of its icon, which has a dark halo painted round it, tipped over and half under."""
    cask = BARREL.crop((18, 14, 830, 966))
    w, h = cask.size
    outline = [(.085, .05), (.25, .012), (.5, .002), (.75, .012), (.905, .05), (.95, .2), (.985, .23), (.993, .5), (.985, .66),
               (.94, .86), (.85, .93), (.5, .99), (.15, .93), (.06, .86), (.015, .66), (.007, .5), (.015, .23), (.05, .2)]
    shape = Image.new("L", cask.size, 0)
    ImageDraw.Draw(shape).polygon([(int(w * x), int(h * y)) for x, y in outline], fill=255)
    cask.putalpha(ImageChops.multiply(shape.filter(ImageFilter.GaussianBlur(3)), cask.getchannel("A")))
    cask = cask.resize((int(height * w / h), height), Image.LANCZOS).rotate(angle, expand=True, resample=Image.BICUBIC)
    tall = cask.height
    under_water(cask, lambda x, y: (y / tall - .66) / .2 + .05 * math.sin(x / 26))
    return cask


def put(base, im, x, y, angle=0):
    if angle:
        im = im.rotate(angle, expand=True, resample=Image.BICUBIC)
    base.alpha_composite(im, (int(x - im.width / 2), int(y - im.height / 2)))


def foam(im, seed=2):
    """Broken water along the edges of what floats, more of it on the near side."""
    r = random.Random(seed)
    solid = im.getchannel("A").point(lambda v: 255 if v > 110 else 0)
    ring = ImageChops.subtract(solid.filter(ImageFilter.MaxFilter(31)), solid.filter(ImageFilter.MaxFilter(13)))
    patches = Image.new("L", (30, 24))
    patches.putdata([r.choice((0, 0, 90, 200, 255)) for _ in range(30 * 24)])
    ring = ImageChops.multiply(ring, patches.resize(im.size, Image.BICUBIC)).filter(ImageFilter.GaussianBlur(3.2))
    ring = ImageChops.multiply(ring, Image.linear_gradient("L").resize(im.size).point(lambda v: 90 + int(v * .64)))
    out = Image.new("RGBA", im.size, FOAM + (0,))
    out.putalpha(ring.point(lambda v: int(v * .8)))
    out.alpha_composite(im)
    return out


def finish(base, out):
    done = foam(base)
    done = done.crop(done.getbbox())
    done = done.resize((WIDTH, round(WIDTH * done.height / done.width)), Image.LANCZOS)
    framed = Image.new("RGBA", (done.width + 4, done.height + 4))
    framed.paste(done, (2, 2))
    out.parent.mkdir(parents=True, exist_ok=True)
    framed.save(out)
    print(f"{out.relative_to(ROOT)}  {framed.width}x{framed.height}")


def main():
    base = Image.new("RGBA", CANVAS)
    put(base, plank(520, 92, seed=5, tone=.86, sunk=.3), 330, 300, 157)
    put(base, plank(610, 96, seed=8, tone=.98, sunk=.22), 470, 500, -11)
    put(base, barrel(330, -66), 585, 300)
    put(base, plank(300, 84, seed=12, tone=1.04, sunk=.35), 250, 470, 38)
    put(base, plank(250, 74, seed=3, tone=.95, sunk=.4), 790, 470, 64)
    finish(base, OUT)

    # Nothing left worth taking: the same boards, adrift by themselves.
    bare = Image.new("RGBA", CANVAS)
    put(bare, plank(520, 92, seed=5, tone=.86, sunk=.34), 360, 290, 157)
    put(bare, plank(560, 96, seed=8, tone=.98, sunk=.26), 520, 470, -14)
    put(bare, plank(260, 80, seed=12, tone=1.04, sunk=.38), 250, 500, 34)
    finish(bare, BARE)


if __name__ == "__main__":
    main()
