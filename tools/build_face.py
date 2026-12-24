"""Draws the directions face for the realme Watch 5 and writes it as an .iwf file.

    python tools/build_face.py            writes the face into the app, and tools/face-preview.png

The watch fills the face from its weather record: the weather code picks the arrow, and the
temperature is the distance in tens of metres, with the "degrees C" picture drawn as "0 m".
Format facts come from https://github.com/HighwayStar/iwf-tools; this code is separate.
"""
import json, math, os, struct
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "android", "app", "src", "main", "assets", "directions.iwf")
W, H = 390, 450
ARROW = 210
DIGIT, UNIT, TALL = 58, 132, 100
SMALL, SMALL_H = 20, 34
WHITE, TEAL, RED = (255, 255, 255), (79, 219, 224), (255, 82, 82)


def font(size):
    for name in ("segoeuib.ttf", "arialbd.ttf", "DejaVuSans-Bold.ttf"):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            pass
    raise SystemExit("No bold font found")


def glyph(text, w, h, size, colour=WHITE):
    im = Image.new("RGBA", (w, h), colour + (0,))
    ImageDraw.Draw(im).text((w / 2, h / 2), text, font=font(size), fill=colour + (255,), anchor="mm")
    return im


def arrow(points, colour=TEAL, extra=None):
    """A thick line through points (0-100 grid) ending in an arrow head."""
    k = 4
    s = ARROW * k / 100
    mask = Image.new("L", (ARROW * k, ARROW * k), 0)
    d = ImageDraw.Draw(mask)
    if extra:
        extra(d, s)
    p = [(x * s, y * s) for x, y in points]
    if p:
        (x0, y0), (x1, y1) = p[-2], p[-1]
        a = math.atan2(y1 - y0, x1 - x0)
        body = p[:-1] + [(x1 - 14 * s * math.cos(a), y1 - 14 * s * math.sin(a))]
        d.line(body, fill=255, width=int(13 * s), joint="curve")
        for x, y in body[:-1]:
            r = 6.5 * s
            d.ellipse((x - r, y - r, x + r, y + r), fill=255)
        head = [(x1, y1)] + [(x1 - 26 * s * math.cos(a) + q * 21 * s * math.sin(a),
                              y1 - 26 * s * math.sin(a) - q * 21 * s * math.cos(a)) for q in (1, -1)]
        d.polygon(head, fill=255)
    mask = mask.resize((ARROW, ARROW), Image.LANCZOS)
    im = Image.new("RGBA", (ARROW, ARROW), colour + (0,))
    im.putalpha(mask)
    return im


def flip(points):
    return [(100 - x, y) for x, y in points]


def ring(d, s):
    d.ellipse((24 * s, 22 * s, 76 * s, 74 * s), outline=255, width=int(12 * s))


def cross(d, s):
    for a, b in (((22, 22), (78, 78)), ((78, 22), (22, 78))):
        d.line([(a[0] * s, a[1] * s), (b[0] * s, b[1] * s)], fill=255, width=int(14 * s))


def dot(d, s):
    d.ellipse((40 * s, 40 * s, 60 * s, 60 * s), fill=255)


def more_than():
    """Straight ahead, with words that lead into the distance below: "more than 1550 m"."""
    im = Image.new("RGBA", (ARROW, ARROW), TEAL + (0,))
    small = arrow([(50, 94), (50, 6)]).resize((160, 160), Image.LANCZOS)
    im.paste(small, ((ARROW - 160) // 2, 0))
    words = glyph("more than", ARROW, 44, 32)
    im.paste(words, (0, ARROW - 44))
    return im


def arrows():
    """Index = weather code; the app's Directions.Arrow uses the same numbers."""
    right = [(28, 92), (28, 42), (92, 42)]
    slight = [(36, 94), (36, 56), (76, 14)]
    sharp = [(26, 94), (26, 20), (78, 74)]
    keep = [(40, 94), (40, 66), (62, 44), (62, 6)]
    uturn = [(76, 94), (76, 30), (66, 20), (38, 20), (28, 30), (28, 82)]
    blank = lambda: arrow([], extra=dot)
    return [
        blank(), arrow([(50, 94), (50, 6)]),
        arrow(flip(right)), arrow(flip(slight)), arrow(flip(sharp)),
        arrow(right), arrow(slight), arrow(sharp),
        arrow(flip(keep)), arrow(keep), arrow(uturn), arrow(flip(uturn)),
        arrow([], RED, cross), arrow([(50, 97), (50, 80), (50, 74)][:0], extra=ring),
        more_than(),
    ] + [blank() for _ in range(5)]


def lz4(data):
    """One LZ4 block that keeps the end rules: 5 last literals, no match in the last 12 bytes."""
    out, seen, at, anchor, n = bytearray(), {}, 0, 0, len(data)

    def more(v):
        v -= 15
        while v >= 255:
            out.append(255); v -= 255
        out.append(v)

    while at <= n - 12:
        key = data[at:at + 4]
        old = seen.get(key, -1)
        seen[key] = at
        if old < 0 or at - old > 0xFFFF:
            at += 1
            continue
        length, limit = 4, n - 5 - at
        while length < limit and data[old + length] == data[at + length]:
            length += 1
        lit = at - anchor
        out.append(min(lit, 15) << 4 | min(length - 4, 15))
        if lit >= 15: more(lit)
        out += data[anchor:at] + struct.pack("<H", at - old)
        if length - 4 >= 15: more(length - 4)
        at += length
        anchor = at
    lit = n - anchor
    out.append(min(lit, 15) << 4)
    if lit >= 15: more(lit)
    return bytes(out + data[anchor:])


def unlz4(src):
    out, i = bytearray(), 0
    while True:
        t = src[i]; i += 1
        def ext(v):
            nonlocal i
            if v == 15:
                while True:
                    b = src[i]; i += 1; v += b
                    if b != 255: break
            return v
        n = ext(t >> 4); out += src[i:i + n]; i += n
        if i == len(src): return bytes(out)
        off = src[i] | src[i + 1] << 8; i += 2
        for _ in range(ext(t & 15) + 4): out.append(out[-off])


def picture(im):
    alpha = im.mode == "RGBA"
    raw = bytearray()
    for px in im.get_flattened_data() if hasattr(im, "get_flattened_data") else im.getdata():
        raw += struct.pack("<H", px[0] >> 3 << 11 | px[1] >> 2 << 5 | px[2] >> 3)
        if alpha: raw.append(px[3])
    raw = bytes(raw)
    block = lz4(raw)
    assert unlz4(block) == raw
    return struct.pack("<4sHHBBHI", b"RAW\0", im.width, im.height, 0x85, 0x66 if alpha else 0, 0, 0) + block


def main():
    fonts = {
        "turn": arrows(),
        "dist": [glyph(str(i), DIGIT, TALL, 98) for i in range(10)] + [glyph("-", DIGIT, TALL, 98)] +
                [Image.new("RGBA", (UNIT, TALL)) for _ in range(2)],
        "clock": [glyph(c, SMALL, SMALL_H, 30, (170, 170, 170)) for c in "0123456789:"],
    }
    for im in fonts["dist"][11:]:
        im.paste(glyph("0", DIGIT, TALL, 98), (0, 0))
        im.paste(glyph("m", UNIT - DIGIT - 6, TALL, 58), (DIGIT + 6, 13))
    widget = {"widget": "custom", "fgcolor": "0xFFFFFFFF", "fgrender": "0xFFFFFFFF"}
    items = [
        dict(widget, type="time", isShowAddwh=True, x=145, y=16, w=SMALL * 5, h=SMALL_H, align="left", font="clock", fontnum=11),
        {"widget": "custom", "type": "weather", "x": (W - ARROW) // 2, "y": 70, "w": ARROW, "h": ARROW, "style": 1,
         "fgcolor": "0xFFFFFFFF", "font": "turn", "fontnum": 20},
        dict(widget, type="weather", isShowAddwh=True, x=20, y=310, w=350, h=TALL, align="center", font="dist", fontnum=13, style=2, layout=0),
    ]
    layout = {"version": 1, "clouddialversion": 3, "preview": "preview_24bit.png", "name": "Directions", "author": "Watch Link",
              "description": "GTX10", "deviceId": "GTX10", "bluetooth": False, "disturb": False, "battery": False,
              "compress": "LZ4", "bkground": "back_24bit.png", "item": items}
    back = Image.new("RGB", (W, H))

    def compose(code, tens, clock="10:08"):
        im = back.copy()
        for i, c in enumerate(clock):
            g = fonts["clock"][10 if c == ":" else int(c)]; im.paste(g, (145 + i * SMALL, 16), g)
        g = fonts["turn"][code]; im.paste(g, ((W - ARROW) // 2, 70), g)
        run = [fonts["dist"][int(c)] for c in str(tens)] + [fonts["dist"][11]]
        x = 20 + (350 - sum(g.width for g in run)) // 2
        assert x >= 20, "distance does not fit"
        for g in run: im.paste(g, (x, 310), g); x += g.width
        return im

    members = [("iwf.json", json.dumps(layout, indent=4).encode()),
               ("font.json", json.dumps({"item": [{"name": n, "bpp": 16, "format": "png"} for n in fonts]}, indent=4).encode()),
               ("back_24bit.png", picture(back)), ("preview_24bit.png", picture(compose(5, 20).resize((214, 246), Image.LANCZOS)))]
    members += [(f"{n}_{i}_24bit", picture(g)) for n, gs in fonts.items() for i, g in enumerate(gs)]
    head, body, at = struct.pack("<4sHH", b"iwf\0", 1, len(members)), b"", 8 + 40 * len(members)
    for name, data in members:
        head += name.encode().ljust(32, b"\0") + struct.pack("<II", at + len(body), len(data))
        body += data
    with open(OUT, "wb") as f: f.write(head + body)
    print(len(members), "members,", len(head + body), "bytes")

    sheet = Image.new("RGB", (5 * 200, 3 * 235), (70, 70, 70))
    for i in range(15):
        sheet.paste(compose(i, [20, 120, 5, 15, 8, 20, 9, 4, 30, 40, 11, 12, 3, 8, 155][i]).resize((190, 219), Image.LANCZOS), (i % 5 * 200 + 5, i // 5 * 235 + 8))
    sheet.save(os.path.join(HERE, "face-preview.png"))


main()
