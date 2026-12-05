#!/usr/bin/env python3
"""Generate Player Portals' mod menu icon: two portals tied to each other.

Two obsidian frames stand at either side, one on grass and one on end stone,
both lit the same light blue: a tied pair wears one dye colour, and two ends
in different places is what the mod is for. An arc of portal particles in that
colour runs out of one frame and into the other, and the Portal Striker that
tied them, the mod's one item, stands in the gap between.

The frames are front-on, every pixel a texture pixel at 1:1: vanilla obsidian,
and the mod's own grey portal texture tinted with the light blue dye's colour
the way the mod tints it in game. The particles are vanilla's generic portal
sprites in the same tint, the striker the mod's item sprite at x3. A dark slate
ground and black rims keep obsidian apart from the background at 32px.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite.
Deterministic: re-running produces identical bytes.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/player-portals-justfatlard/icon.png")

_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


def shade(px, factor):
    return (min(255, int(px[0] * factor)), min(255, int(px[1] * factor)),
            min(255, int(px[2] * factor)), px[3])



def tint(px, colour):
    return (px[0] * colour[0] // 255, px[1] * colour[1] // 255,
            px[2] * colour[2] // 255, px[3])


SIZE = 128
ASSETS = os.path.join(HERE, "src/main/resources/assets/player-portals-justfatlard/textures")
BACKGROUND = (0x2E, 0x36, 0x4A, 0xFF)
RIM = (0x08, 0x08, 0x0C, 0xFF)
LIGHT_BLUE = (0x3A, 0xB3, 0xDA)     # DyeColor.LIGHT_BLUE's texture diffuse colour
BLOCK = 16                          # one block, one texture, 1:1
GROUND = 8                          # height of the ground strip
INSET = 16                          # how far each frame's outer column runs off the edge
ARC = (5, 6, 7, 7, 6, 7, 7, 6, 7, 7, 6, 7, 7, 6, 5)   # generic_N particle per step
ARC_HEIGHT = 46
STRIKER_SCALE = 3


def mod_texture(name):
    with open(os.path.join(ASSETS, name), "rb") as f:
        return decode_png(f.read())


def at(tex, x, y):
    return tex[y % len(tex)][x % len(tex[0])]


class Picture:
    def __init__(self):
        self.px = [[BACKGROUND] * SIZE for _ in range(SIZE)]

    def set(self, x, y, colour):
        if 0 <= x < SIZE and 0 <= y < SIZE and colour[3]:
            self.px[y][x] = (colour[0], colour[1], colour[2], 255)

    def sprite(self, tex, x0, y0, scale=1, colour=None, rim=False):
        """Lay a sprite at x0, y0 at a whole-number scale, optionally tinted
        and with a one-pixel dark outline round it."""
        cells = {}
        for v, row in enumerate(tex):
            for u, p in enumerate(row):
                if p[3]:
                    for a in range(scale):
                        for b in range(scale):
                            cells[(x0 + u * scale + b, y0 + v * scale + a)] = (
                                tint(p, colour) if colour else p)
        if rim:
            for (x, y) in cells:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    if (x + dx, y + dy) not in cells:
                        self.set(x + dx, y + dy, RIM)
        for (x, y), p in cells.items():
            self.set(x, y, p)

    def frame(self, x0, y0, obsidian, portal, colour):
        """A minimum portal frame, four blocks by five, lit in colour, with a
        dark rim round it."""
        w, h = 4 * BLOCK, 5 * BLOCK
        for y in range(-1, h + 1):
            for x in range(-1, w + 1):
                if x in (-1, w) or y in (-1, h):
                    self.set(x0 + x, y0 + y, RIM)
                elif BLOCK <= x < w - BLOCK and BLOCK <= y < h - BLOCK:
                    self.set(x0 + x, y0 + y, tint(at(portal, x - BLOCK, y - BLOCK), colour))
                else:
                    self.set(x0 + x, y0 + y, at(obsidian, x0 + x, y0 + y))


def build_icon():
    obsidian = vanilla("block/obsidian.png")
    grass = vanilla("block/grass_block_side.png")
    end_stone = vanilla("block/end_stone.png")
    particles = {n: vanilla("particle/generic_%d.png" % n) for n in set(ARC)}
    portal = mod_texture("block/nether_portal_grey.png")[:16]   # first animation frame
    striker = mod_texture("item/portal_striker.png")

    pic = Picture()
    floor = SIZE - GROUND
    top = floor - 5 * BLOCK
    left = -INSET
    right = SIZE + INSET - 4 * BLOCK
    for y in range(floor, SIZE):
        for x in range(SIZE):
            pic.set(x, y, at(grass if x < SIZE // 2 else end_stone, x, y - floor))
    pic.frame(left, top, obsidian, portal, LIGHT_BLUE)
    pic.frame(right, top, obsidian, portal, LIGHT_BLUE)

    # one arc of particles, rising out of the first frame and into the second
    x0, x1, y = left + 2 * BLOCK, right + 2 * BLOCK, top + 12
    for k, n in enumerate(ARC):
        t = (k + 0.5) / len(ARC)
        px = x0 + (x1 - x0) * t
        py = y - ARC_HEIGHT * 4 * t * (1 - t)
        pic.sprite(particles[n], int(px) - 4, int(py) - 4, colour=LIGHT_BLUE)

    s = STRIKER_SCALE
    pic.sprite(striker, SIZE // 2 - 8 * s, floor - 16 * s, s, rim=True)
    return pic.px


if __name__ == "__main__":
    write_png(OUT, build_icon())
