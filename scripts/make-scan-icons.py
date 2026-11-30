"""Scan-type icons for the "What are you scanning?" grid, cut from the plant reference art
(res/drawable/tomato_stages_*.png and eggplant_stages_*.png, as CLAUDE.md requires).
Pixels are copied unchanged at the art's native scale; only the background parts are removed.
Run: python3 scripts/make-scan-icons.py"""
import colorsys, os
from collections import deque
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'res')
SRC = os.path.join(ROOT, 'drawable')
OUT = os.path.join(ROOT, 'drawable-nodpi')

def load(name):
    return Image.open(os.path.join(SRC, name + '.png')).convert('RGBA')

def opaque(p):
    return p[3] > 40

def neighbours(x, y, w, h):
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        if 0 <= x + dx < w and 0 <= y + dy < h:
            yield x + dx, y + dy

def leaf_mask(img, box, seed, erode=1):
    """Flood fill from seed after eroding thin stems, then grow back to the original edge."""
    crop = img.crop(box); w, h = crop.size; px = crop.load()
    solid = {(x, y) for x in range(w) for y in range(h) if opaque(px[x, y])}
    core = set(solid)
    for _ in range(erode):
        core = {p for p in core if all(n in core for n in neighbours(*p, w, h))}
    sx, sy = seed[0] - box[0], seed[1] - box[1]
    region, queue = {(sx, sy)}, deque([(sx, sy)])
    assert (sx, sy) in core, 'seed must be inside the leaf'
    while queue:
        p = queue.popleft()
        for n in neighbours(*p, w, h):
            if n in core and n not in region:
                region.add(n); queue.append(n)
    for _ in range(erode + 1):
        region |= {n for p in region for n in neighbours(*p, w, h) if n in solid}
    # Drop stray flower pixels (lavender) that sit on the leaf edge in the eggplant art.
    region = {p for p in region if not is_eggplant(px[p[0], p[1]])}
    return crop, region

def fruit_mask(img, box, is_fruit, calyx_rows=4):
    """Fruit-coloured pixels plus their outline, and the green calyx just above the fruit."""
    crop = img.crop(box); w, h = crop.size; px = crop.load()
    fruit = {(x, y) for x in range(w) for y in range(h) if opaque(px[x, y]) and is_fruit(px[x, y])}
    region = set(fruit)
    # Fill gaps inside the fruit (the pale highlight isn't "fruit-coloured").
    for y in {y for _, y in fruit}:
        row = [x for x, yy in fruit if yy == y]
        region |= {(x, y) for x in range(min(row), max(row) + 1) if opaque(px[x, y])}
    region |= {n for p in list(region) for n in neighbours(*p, w, h) if opaque(px[n[0], n[1]])}  # outline ring
    xs = [x for x, _ in fruit]; top = min(y for _, y in fruit)
    cx0, cx1 = min(xs) + (max(xs) - min(xs)) // 4, max(xs) - (max(xs) - min(xs)) // 4
    for y in range(max(0, top - calyx_rows), top + 3):
        for x in range(cx0, cx1 + 1):
            r, g, b, a = px[x, y]
            if a > 40 and g >= r and g > b:
                region.add((x, y))
    return crop, region

def hue(p):
    return colorsys.rgb_to_hsv(p[0] / 255, p[1] / 255, p[2] / 255)

def is_tomato(p):
    h, s, v = hue(p)
    # Red/orange skin; the ratio check leaves out the tan wooden stake.
    return (h < 0.11 or h > 0.93) and s > 0.35 and p[0] > 1.6 * p[1]

def is_eggplant(p):
    h, s, v = hue(p)
    return 0.68 < h < 0.95 and s > 0.25

def save(name, crop, region, pad=2):
    w, h = crop.size; px = crop.load()
    xs = [x for x, _ in region]; ys = [y for _, y in region]
    x0, y0, x1, y1 = min(xs), min(ys), max(xs), max(ys)
    side = max(x1 - x0, y1 - y0) + 1 + 2 * pad
    out = Image.new('RGBA', (side, side), (0, 0, 0, 0))
    ox = (side - (x1 - x0 + 1)) // 2 - x0; oy = (side - (y1 - y0 + 1)) // 2 - y0
    for (x, y) in region:
        out.putpixel((x + ox, y + oy), px[x, y])
    out.save(os.path.join(OUT, f'scan_{name}.png'))
    print(name, out.size)

os.makedirs(OUT, exist_ok=True)
save('tomato_leaf', *leaf_mask(load('tomato_stages_vegetative'), (6, 104, 74, 164), seed=(30, 130), erode=2))
save('tomato_fruit', *fruit_mask(load('tomato_stages_ripening'), (30, 82, 86, 132), is_tomato))
save('eggplant_leaf', *leaf_mask(load('eggplant_stages_vegetative'), (116, 28, 166, 66), seed=(140, 46), erode=2))
save('eggplant_fruit', *fruit_mask(load('eggplant_stages_ripening'), (44, 88, 72, 136), is_eggplant))
