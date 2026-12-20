#!/usr/bin/env python3
"""
Draws the pictures for the README and the GitHub profile, in the app's own look: indigo manuscript, gold
astrolabe and Kufic calligraphy. Text is turned into outlines with HarfBuzz from the fonts inside the app, so the
pictures look the same everywhere. Run from the repository root:

  python3 tools/brand/gen_brand.py                       # docs/banner.svg and docs/download.svg
  python3 tools/brand/gen_brand.py --card out.svg        # the project card for the profile page
  python3 tools/brand/gen_brand.py --screens DIR         # docs/screens.jpg from the CI screen pictures
"""
import argparse
import math
import os
import re
import sys

import uharfbuzz as hb
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
FONT_DIR = os.path.join(ROOT, "app", "src", "main", "res", "font")
ART = os.path.join(ROOT, "app", "src", "main", "java", "com", "zaidsuhail", "samt", "ui", "art", "ArtData.kt")
DOCS = os.path.join(ROOT, "docs")
sys.path.insert(0, os.path.join(ROOT, "tools", "art"))
import gen_icon  # noqa: E402

FONTS = {
    "title": "cormorant_bold.ttf",
    "display": "cormorant_semibold.ttf",
    "body": "ebgaramond_regular.ttf",
    "medium": "ebgaramond_medium.ttf",
    "naskh": "amiri_regular.ttf",
}
_fonts = {}

QIBLA_SLOUGH = 118.357       # from Slough, used in the pictures
GOLD = "#D9B45F"
GOLD_PALE = "#F1D896"
GOLD_DEEP = "#C9A04E"
TEXT = "#EFE4CB"
TEXT2 = "#BBAF95"
TEXT3 = "#A2977D"
GREEN = "#6DB38A"


def num(v):
    return ("%.2f" % v).rstrip("0").rstrip(".")


def font(key):
    if key not in _fonts:
        path = os.path.join(FONT_DIR, FONTS[key])
        data = open(path, "rb").read()
        tt = TTFont(path)
        _fonts[key] = (tt, hb.Font(hb.Face(data)), tt["head"].unitsPerEm)
    return _fonts[key]


def shape(text, key, size, spacing=0.0):
    """Outline of [text] with its baseline at y = 0, starting at x = 0. Returns (path, advance width)."""
    tt, f, upem = font(key)
    buf = hb.Buffer()
    buf.add_str(text)
    buf.guess_segment_properties()
    hb.shape(f, buf, {"kern": True, "liga": True})
    gs = tt.getGlyphSet()
    order = tt.getGlyphOrder()
    k = size / upem
    pen = SVGPathPen(gs, ntos=num)
    x = 0.0
    infos, poss = buf.glyph_infos, buf.glyph_positions
    for i, (info, pos) in enumerate(zip(infos, poss)):
        gs[order[info.codepoint]].draw(TransformPen(pen, (k, 0, 0, -k, x + pos.x_offset * k, -pos.y_offset * k)))
        x += pos.x_advance * k
        if spacing and i < len(infos) - 1:
            x += spacing
    return pen.getCommands(), x


# Characters used per font in the picture being drawn, so only those go into its embedded fonts.
USED = {}


def text(s, key, size, x, y, fill, anchor="start", spacing=0.0, extra=""):
    """
    Latin text is real text in an embedded subset of the app's font. Arabic is drawn as outlines shaped by
    HarfBuzz, so its letters join correctly in any viewer.
    """
    _, w = shape(s, key, size, spacing)
    if key == "naskh":
        d, _ = shape(s, key, size, spacing)
        if anchor == "middle":
            x -= w / 2
        elif anchor == "end":
            x -= w
        return f'<path transform="translate({num(x)},{num(y)})" d="{d}" fill="{fill}"{extra}/>', w
    USED.setdefault(key, set()).update(s)
    ls = f' letter-spacing="{num(spacing)}"' if spacing else ""
    if anchor == "middle":
        x -= w / 2
    elif anchor == "end":
        x -= w
    esc = s.replace("&", "&amp;").replace("<", "&lt;").replace("'", "&#39;")
    return (f'<text x="{num(x)}" y="{num(y)}" font-family="SQ-{key}" font-size="{num(size)}" fill="{fill}"{ls}{extra}>{esc}</text>', w)


def font_faces():
    """@font-face rules for the characters drawn so far, as WOFF2 subsets, then forget them."""
    import base64
    import io
    from fontTools import subset
    rules = []
    for key, chars in sorted(USED.items()):
        opts = subset.Options()
        opts.flavor = "woff2"
        opts.layout_features = ["kern", "liga"]
        opts.name_IDs = []
        opts.notdef_outline = True
        f = subset.load_font(os.path.join(FONT_DIR, FONTS[key]), opts)
        sub = subset.Subsetter(opts)
        sub.populate(text="".join(sorted(chars | {" "})))
        sub.subset(f)
        buf = io.BytesIO()
        subset.save_font(f, buf, opts)
        b64 = base64.b64encode(buf.getvalue()).decode()
        rules.append(f'@font-face{{font-family:"SQ-{key}";src:url(data:font/woff2;base64,{b64}) format("woff2")}}')
    USED.clear()
    return "".join(rules)


def finish(svg):
    """Puts the embedded fonts into the picture's style sheet."""
    return svg.replace("<style>", "<style>" + font_faces(), 1)


def art_entries():
    """The calligraphy outlines the app uses, read from ArtData.kt."""
    src = open(ART, encoding="utf-8").read()
    pat = r'Art\("([^"]+)", ([-\d.]+)f, ([-\d.]+)f, ([-\d.]+)f, ([-\d.]+)f, ([-\d.]+)f\)'
    named = {}
    for m in re.finditer(r"val (\w+) = " + pat, src):
        named[m.group(1)] = (m.group(2), *map(float, m.groups()[2:]))
    maps = {}
    for block in ("rimNumerals", "cardinalArabic"):
        body = src[src.index(f"val {block}"):]
        body = body[:body.index("\n    )")]
        maps[block] = {int(m.group(1)): (m.group(2), *map(float, m.groups()[2:]))
                       for m in re.finditer(r"(\d+) to " + pat, body)}
    return named, maps


NAMED, MAPS = art_entries()


def art_at(entry, x, y, height, fill, anchor="start"):
    """A calligraphy outline scaled to [height], its box starting at x (or centred) with its bottom on y."""
    d, adv, x0, y0, x1, y1 = entry
    s = height / (y1 - y0)
    w = (x1 - x0) * s
    if anchor == "middle":
        x -= w / 2
    elif anchor == "end":
        x -= w
    return f'<path transform="translate({num(x - x0 * s)},{num(y - y1 * s)}) scale({num(s)})" d="{d}" fill="{fill}"/>', w


def art_on_ring(entry, angle, radius, height, fill):
    """Outline placed on a ring at [angle] degrees, upright towards the outside, as the app draws its dial."""
    d, adv, x0, y0, x1, y1 = entry
    s = height / (y1 - y0)
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    return (f'<path transform="rotate({num(angle)}) translate(0,{num(-radius)}) scale({num(s)}) translate({num(-cx)},{num(-cy)})" '
            f'd="{d}" fill="{fill}"/>')


def kaaba(cx, cy, size):
    """The Kaaba in a 24 unit box, centred on (cx, cy)."""
    k = size / 24.0
    out = []
    for fill, _, pts in gen_icon.KAABA:
        p = " ".join(f"{num(cx + (x - 12) * k)},{num(cy + (y - 12.5) * k)}" for x, y in pts)
        out.append(f'<polygon points="{p}" fill="#{fill[3:]}"/>')
    outline = " ".join(f"{num(cx + (x - 12) * k)},{num(cy + (y - 12.5) * k)}" for x, y in gen_icon.KAABA_OUTLINE)
    out.append(f'<polygon points="{outline}" fill="none" stroke="{GOLD}" stroke-opacity=".55" stroke-width="{num(0.5 * k)}"/>')
    return "".join(out)


def gold_defs(uid):
    return (f'<linearGradient id="{uid}gv" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#F8E7B0"/>'
            f'<stop offset=".35" stop-color="#E2C175"/><stop offset=".75" stop-color="#B88D3B"/><stop offset="1" stop-color="#8C6A2B"/></linearGradient>'
            f'<linearGradient id="{uid}gh" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#8C6A2B"/><stop offset=".25" stop-color="#F1D896"/>'
            f'<stop offset=".5" stop-color="#B88D3B"/><stop offset=".75" stop-color="#FCE7A6"/><stop offset="1" stop-color="#7A5413"/></linearGradient>'
            f'<radialGradient id="{uid}face" cx=".5" cy=".42" r=".6"><stop offset="0" stop-color="#22366E"/><stop offset=".65" stop-color="#121E45"/>'
            f'<stop offset="1" stop-color="#0A1230"/></radialGradient>'
            f'<radialGradient id="{uid}glow"><stop offset="0" stop-color="{GREEN}" stop-opacity=".55"/><stop offset="1" stop-color="{GREEN}" stop-opacity="0"/></radialGradient>')


def lattice(uid, tile, opacity):
    """The faint eight-pointed star lattice of the app's background (Blue Quran style)."""
    h = tile / 2
    q = tile * 0.207
    return (f'<pattern id="{uid}lat" width="{num(tile)}" height="{num(tile)}" patternUnits="userSpaceOnUse">'
            f'<path d="M{num(h)},0 L{num(tile)},{num(h)} L{num(h)},{num(tile)} L0,{num(h)} Z M{num(q)},{num(q)} H{num(tile - q)} V{num(tile - q)} H{num(q)} Z" '
            f'fill="none" stroke="{GOLD}" stroke-opacity="{opacity}" stroke-width="1"/></pattern>')


def star8(r):
    a = []
    for k in range(16):
        ang = math.radians(k * 22.5)
        rr = r if k % 2 == 0 else r * 0.72
        a.append(f"{num(rr * math.sin(ang))},{num(-rr * math.cos(ang))}")
    return "M" + " L".join(a) + " Z"


def dial(uid, R, qibla=QIBLA_SLOUGH, cls=""):
    """
    The astrolabe compass of the app, centred on 0,0. The card (ticks, numerals, Kufic cardinals and the Kaaba)
    is in group [cls] so it can turn; the bezel and the index at the top stay still.
    """
    o = []
    o.append(f'<circle r="{num(R * 1.06)}" fill="url(#{uid}glowring)"/>')
    o.append(f'<circle r="{num(R)}" fill="url(#{uid}face)"/>')
    card = []
    for deg in range(0, 360, 5):
        major = deg % 30 == 0
        mid = deg % 10 == 0
        r1 = R * 0.875
        r2 = R * (0.795 if major else 0.83 if mid else 0.85)
        a = math.radians(deg)
        card.append(f'<line x1="{num(r1 * math.sin(a))}" y1="{num(-r1 * math.cos(a))}" x2="{num(r2 * math.sin(a))}" y2="{num(-r2 * math.cos(a))}" '
                    f'stroke="{GOLD_PALE if major else GOLD}" stroke-opacity="{1 if major else .75}" stroke-width="{num(R * (0.012 if major else 0.007))}"/>')
    # As in the app, nothing is written where the Kaaba sits.
    def clear(deg, span):
        return abs((deg - qibla + 180) % 360 - 180) > span
    for deg in range(30, 360, 30):
        if deg % 90 == 0 or not clear(deg, 16):
            continue
        card.append(art_on_ring(MAPS["rimNumerals"][deg], deg, R * 0.715, R * 0.075, f"url(#{uid}gv)"))
    for deg in (0, 90, 180, 270):
        if clear(deg, 20):
            card.append(art_on_ring(MAPS["cardinalArabic"][deg], deg, R * 0.69, R * 0.115, f"url(#{uid}gv)"))
    card.append(f'<path d="{star8(R * 0.42)}" fill="none" stroke="{GOLD}" stroke-opacity=".35" stroke-width="{num(R * 0.006)}"/>')
    card.append(f'<circle r="{num(R * 0.52)}" fill="none" stroke="{GOLD}" stroke-opacity=".22" stroke-width="{num(R * 0.005)}"/>')
    # The Qibla: a gold line from the centre to the Kaaba on the rim.
    a = math.radians(qibla)
    rk = R * 0.6
    card.append(f'<line x1="0" y1="0" x2="{num(rk * math.sin(a))}" y2="{num(-rk * math.cos(a))}" stroke="url(#{uid}gh)" '
                f'stroke-width="{num(R * 0.022)}" stroke-linecap="round"/>')
    card.append(f'<g transform="rotate({num(qibla)}) translate(0,{num(-rk)})">{kaaba(0, 0, R * 0.2)}</g>')
    o.append(f'<g class="{cls}">{"".join(card)}</g>')
    # Bezel.
    o.append(f'<circle r="{num(R * 0.94)}" fill="none" stroke="url(#{uid}gh)" stroke-width="{num(R * 0.085)}"/>')
    o.append(f'<circle r="{num(R * 0.985)}" fill="none" stroke="#7A5413" stroke-width="{num(R * 0.012)}"/>')
    o.append(f'<circle r="{num(R * 0.895)}" fill="none" stroke="{GOLD_PALE}" stroke-opacity=".7" stroke-width="{num(R * 0.008)}"/>')
    # The index at the top, green while facing the Qibla.
    tri = f"M0,{num(-R * 0.86)} L{num(R * 0.055)},{num(-R * 1.0)} L{num(-R * 0.055)},{num(-R * 1.0)} Z"
    o.append(f'<path d="{tri}" fill="{GOLD_PALE}" stroke="#7A5413" stroke-width="{num(R * 0.008)}"/>')
    o.append(f'<path class="{cls}-on" d="{tri}" fill="{GREEN}"/>')
    o.append(f'<circle class="{cls}-on" cy="{num(-R * 0.6)}" r="{num(R * 0.2)}" fill="url(#{uid}glow)"/>')
    # Centre jewel.
    o.append(f'<circle r="{num(R * 0.045)}" fill="url(#{uid}gh)"/><circle r="{num(R * 0.018)}" fill="#0A1230"/>')
    return "".join(o)


def dial_defs(uid):
    return (gold_defs(uid) + f'<radialGradient id="{uid}glowring"><stop offset=".86" stop-color="{GOLD}" stop-opacity=".18"/>'
            f'<stop offset="1" stop-color="{GOLD}" stop-opacity="0"/></radialGradient>')


def turn_css(cls, cx, cy, period=10):
    """The phone turns right until it faces the Qibla, holds, then turns away again."""
    q = QIBLA_SLOUGH
    return (f'.{cls}{{transform-box:view-box;transform-origin:{num(cx)}px {num(cy)}px;animation:{cls} {period}s cubic-bezier(.45,0,.25,1) infinite}}'
            f'@keyframes {cls}{{0%{{transform:rotate(-66deg)}}30%{{transform:rotate({num(-q - 5.5)}deg)}}39%{{transform:rotate({num(-q + 2.2)}deg)}}'
            f'46%{{transform:rotate({num(-q - 0.7)}deg)}}52%,84%{{transform:rotate({num(-q)}deg)}}100%{{transform:rotate(-66deg)}}}}'
            f'.{cls}-on{{opacity:0;animation:{cls}-on {period}s linear infinite}}'
            f'@keyframes {cls}-on{{0%,51%{{opacity:0}}55%,82%{{opacity:1}}87%,100%{{opacity:0}}}}'
            f'.{cls}-off{{animation:{cls}-off {period}s linear infinite}}'
            f'@keyframes {cls}-off{{0%,51%{{opacity:1}}55%,82%{{opacity:0}}87%,100%{{opacity:1}}}}')


def icon(x, y, size):
    """The launcher icon as a rounded square, from tools/art/gen_icon.py."""
    s = gen_icon.preview_svg()
    s = s.replace('id="', 'id="ic').replace("url(#", "url(#ic")
    s = s.replace('<circle cx="54" cy="54" r="36"/>', '<rect x="18" y="18" width="72" height="72" rx="16"/>')
    s = s.replace('viewBox="0 0 108 108"', 'viewBox="18 18 72 72"')
    s = re.sub(r'width="\d+" height="\d+"', f'x="{num(x)}" y="{num(y)}" width="{num(size)}" height="{num(size)}"', s, count=1)
    s = s.replace(' xmlns="http://www.w3.org/2000/svg"', "")
    border = f'<rect x="{num(x + 0.5)}" y="{num(y + 0.5)}" width="{num(size - 1)}" height="{num(size - 1)}" rx="{num(size * 16 / 72)}" fill="none" stroke="{GOLD}" stroke-opacity=".55"/>'
    return s + border


def svg_open(w, h, label):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}" role="img" aria-label="{label}">'
            f'<title>{label}</title>')


REDUCED = "@media (prefers-reduced-motion: reduce){*{animation:none!important}}"


# --- the README banner ---

def banner():
    W, H = 1280, 640
    uid = "b"
    label = ("Samt Qibla. An offline Qibla compass with exact prayer times, developed by Muhammad Zaid Suhail. "
             "It finds the shortest path to the Kaaba over the real shape of the Earth.")
    cx, cy, R = 348, 296, 228
    css = turn_css("bturn", 0, 0) + REDUCED
    o = [svg_open(W, H, label), f"<style>{css}</style><defs>{dial_defs(uid)}{lattice(uid, 56, .07)}"
         f'<radialGradient id="{uid}bg" cx="300" cy="300" r="1100" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#1D2E60"/>'
         f'<stop offset=".5" stop-color="#121E45"/><stop offset="1" stop-color="#0A1230"/></radialGradient>'
         f'<clipPath id="{uid}frame"><rect width="{W}" height="{H}" rx="18"/></clipPath></defs>'
         f'<g clip-path="url(#{uid}frame)"><rect width="{W}" height="{H}" fill="url(#{uid}bg)"/><rect width="{W}" height="{H}" fill="url(#{uid}lat)"/>']
    # Manuscript frame: a double ruled border.
    o.append(f'<rect x="22" y="22" width="{W - 44}" height="{H - 44}" fill="none" stroke="{GOLD}" stroke-opacity=".55" stroke-width="1.5"/>')
    o.append(f'<rect x="30" y="30" width="{W - 60}" height="{H - 60}" fill="none" stroke="{GOLD}" stroke-opacity=".22" stroke-width="1"/>')
    o.append(f'<g transform="translate({cx},{cy})">{dial(uid, R, cls="bturn")}</g>')
    # The line under the dial, as in the app.
    o.append(cartouche(cx, 578, 300, 46, uid, "bturn"))

    x0 = 660
    mark, _ = art_at(NAMED["titleQibla"], x0, 150, 64, f"url(#{uid}gv)")
    o.append(mark)
    t, _ = text("Samt Qibla", "title", 112, x0 - 4, 282, f"url(#{uid}gv)")
    o.append(t)
    for i, line in enumerate(["The exact direction to the Kaaba, and prayer", "times for your exact spot. No internet needed."]):
        t, _ = text(line, "body", 31, x0, 346 + i * 42, TEXT)
        o.append(t)
    o.append(f'<line x1="{x0}" y1="424" x2="{x0 + 520}" y2="424" stroke="{GOLD}" stroke-opacity=".45"/>')
    facts = ["Karney geodesics on the WGS-84 Earth", "World Magnetic Model 2025", "Prayer times from the sun's position"]
    for i, f in enumerate(facts):
        y = 462 + i * 34
        o.append(f'<path transform="translate({x0 + 6},{y - 7}) rotate(45)" d="M-4,-4 H4 V4 H-4 Z" fill="{GOLD}"/>')
        t, _ = text(f, "medium", 22, x0 + 24, y, TEXT2)
        o.append(t)
    t, _ = text("DEVELOPED BY MUHAMMAD ZAID SUHAIL", "medium", 15, x0, 592, GOLD_DEEP, spacing=2.6)
    o.append(t)
    o.append("</g>")
    o.append(f'<rect x=".75" y=".75" width="{W - 1.5}" height="{H - 1.5}" rx="18" fill="none" stroke="{GOLD}" stroke-opacity=".5" stroke-width="1.5"/>')
    o.append("</svg>")
    return finish("".join(o))


def cartouche(cx, cy, w, h, uid, cls):
    """The elongated hexagon under the compass: "Turn right" while turning, "Facing the Qibla" once lined up."""
    c = 16 * h / 46
    x1, x2, y1, y2 = cx - w / 2, cx + w / 2, cy - h / 2, cy + h / 2

    def hexa(i):
        return (f"M{num(x1 + c + i)},{num(y1 + i)} H{num(x2 - c - i)} L{num(x2 - i)},{num(cy)} L{num(x2 - c - i)},{num(y2 - i)} "
                f"H{num(x1 + c + i)} L{num(x1 + i)},{num(cy)} Z")
    o = [f'<path d="{hexa(0)}" fill="url(#{uid}gh)"/>', f'<path d="{hexa(1.6)}" fill="#111C42"/>']
    t1, w1 = text("Turn right", "display", 24, cx - 8, cy + 8, TEXT, anchor="middle")
    chev = (f'<path d="M{num(cx + w1 / 2 + 2)},{num(cy - 7)} l7,7 l-7,7" fill="none" stroke="{GOLD}" stroke-width="2.4" '
            f'stroke-linecap="round" stroke-linejoin="round"/>')
    o.append(f'<g class="{cls}-off">{t1}{chev}</g>')
    t2, w2 = text("Facing the Qibla", "display", 24, cx + 8, cy + 8, TEXT, anchor="middle")
    o.append(f'<g class="{cls}-on"><circle cx="{num(cx + 8 - w2 / 2 - 14)}" cy="{num(cy)}" r="5.5" fill="{GREEN}"/>{t2}</g>')
    return "".join(o)


# --- the button under the banner ---

def download_button():
    W, H = 420, 76
    uid = "d"
    label = "Download the Android test app"
    c = 16 * H / 46 * 0.62
    o = [svg_open(W, H, label), f"<defs>{gold_defs(uid)}</defs>"]
    hexa = f"M{num(c)},1 H{num(W - c)} L{W - 1},{H / 2} L{num(W - c)},{H - 1} H{num(c)} L1,{H / 2} Z"
    o.append(f'<path d="{hexa}" fill="url(#{uid}gh)"/>')
    inner = f"M{num(c + 2)},3.5 H{num(W - c - 2)} L{W - 4},{H / 2} L{num(W - c - 2)},{H - 3.5} H{num(c + 2)} L4,{H / 2} Z"
    o.append(f'<path d="{inner}" fill="#111C42"/>')
    # A phone with the Kaaba on its screen, then the words.
    o.append(f'<rect x="50" y="17" width="25" height="42" rx="5" fill="none" stroke="{GOLD}" stroke-width="2"/>'
             f'<rect x="58" y="21" width="9" height="1.8" rx=".9" fill="{GOLD}"/>{kaaba(62.5, 39.5, 15)}')
    t, _ = text("Download for Android", "title", 27, 92, 40, f"url(#{uid}gv)")
    o.append(t)
    t, _ = text("TEST APP · WORKS OFFLINE", "medium", 11.5, 93, 59, TEXT3, spacing=1.6)
    o.append(t)
    o.append("</svg>")
    return finish("".join(o).replace("<defs>", "<style></style><defs>", 1))


# --- the card for the profile page ---

PRAYERS = [("Fajr", "الفجر", "06:24"), ("Sunrise", "الشروق", "08:05"), ("Dhuhr", "الظهر", "12:02"),
           ("Asr", "العصر", "13:39"), ("Maghrib", "المغرب", "15:55"), ("Isha", "العشاء", "17:34")]


def card():
    W, H = 880, 560
    uid = "s"
    label = ("Samt Qibla. An Android Qibla compass with exact prayer times that works offline. It finds the shortest "
             "path to the Kaaba over the real shape of the Earth.")
    cx, cy, R = 402, 168, 136
    css = [turn_css("sturn", 0, 0, 9)]
    # The highlight moves down the prayer list, one row at a time.
    n = len(PRAYERS)
    steps = []
    for i in range(n):
        a = i / n * 100
        b = (i + 1) / n * 100 - 0.01
        steps.append(f"{num(a)}%,{num(b)}%{{transform:translateY({i * 38}px)}}")
    css.append(f".srow{{animation:srow 9s steps(1,end) infinite}}@keyframes srow{{{''.join(steps)}100%{{transform:translateY(0)}}}}")
    css.append(REDUCED)
    o = [svg_open(W, H, label), f"<style>{''.join(css)}</style><defs>{dial_defs(uid)}{lattice(uid, 44, .07)}"
         f'<radialGradient id="{uid}bg" cx="380" cy="150" r="700" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#1D2E60"/>'
         f'<stop offset=".55" stop-color="#121E45"/><stop offset="1" stop-color="#0B1433"/></radialGradient>'
         f'<clipPath id="{uid}frame"><rect width="{W}" height="{H}" rx="12"/></clipPath>'
         f'<clipPath id="{uid}top"><rect width="{W}" height="330"/></clipPath></defs>'
         f'<g clip-path="url(#{uid}frame)"><rect width="{W}" height="{H}" fill="#0A1230"/>'
         f'<g clip-path="url(#{uid}top)"><rect width="{W}" height="330" fill="url(#{uid}bg)"/><rect width="{W}" height="330" fill="url(#{uid}lat)"/>']
    # The app icon and two labels.
    o.append(icon(42, 46, 112))
    t, _ = text("Samt Qibla", "title", 22, 98, 190, TEXT, anchor="middle")
    o.append(t)
    o.append(pill(98, 220, "ANDROID APP", True, uid))
    o.append(pill(98, 262, "WORKS OFFLINE", False, uid))
    # The compass turning to the Qibla.
    o.append(f'<g transform="translate({cx},{cy})">{dial(uid, R, cls="sturn")}</g>')
    # Today's times in Slough.
    px, py, pw = 588, 38, 258
    o.append(f'<rect x="{px}" y="{py}" width="{pw}" height="262" fill="#0A1230" fill-opacity=".72" stroke="{GOLD}" stroke-opacity=".55"/>')
    o.append(f'<rect x="{px - 4}" y="{py - 4}" width="{pw + 8}" height="270" fill="none" stroke="{GOLD}" stroke-opacity=".2"/>')
    t, _ = text("SLOUGH · 20 DEC 2026", "medium", 11.5, px + 14, py + 26, TEXT3, spacing=2)
    o.append(t)
    o.append(f'<g class="srow"><rect x="{px + 6}" y="{py + 38}" width="{pw - 12}" height="36" fill="{GOLD}" fill-opacity=".14"/>'
             f'<rect x="{px + 6}" y="{py + 38}" width="3" height="36" fill="{GOLD}"/></g>')
    for i, (name, ar, tm) in enumerate(PRAYERS):
        y = py + 62 + i * 38
        t, w = text(name, "display", 19, px + 18, y, TEXT)
        o.append(t)
        t, _ = text(ar, "naskh", 15, px + 26 + w, y, GOLD)
        o.append(t)
        t, _ = text(tm, "display", 20, px + pw - 14, y, GOLD_PALE, anchor="end")
        o.append(t)
        if i < n - 1:
            o.append(f'<line x1="{px + 14}" y1="{y + 14}" x2="{px + pw - 14}" y2="{y + 14}" stroke="{GOLD}" stroke-opacity=".14"/>')
    o.append("</g>")
    # Text block, laid out like the other cards on the profile.
    o.append(f'<line x1="0" y1="330" x2="{W}" y2="330" stroke="{GOLD}" stroke-opacity=".4" stroke-width="1.5"/>')
    t, _ = text("ANDROID APP  /  QIBLA AND PRAYER TIMES", "medium", 16, 44, 380, GOLD_DEEP, spacing=2)
    o.append(t)
    t, tw = text("Samt Qibla", "title", 50, 44, 434, f"url(#{uid}gv)")
    o.append(t)
    mark, _ = art_at(NAMED["logo"], 44 + tw + 18, 432, 32, f"url(#{uid}gv)")
    o.append(mark)
    for i, line in enumerate(["An offline Qibla compass with exact prayer times. It finds the",
                              "shortest path to the Kaaba over the real shape of the Earth."]):
        t, _ = text(line, "body", 24, 44, 478 + i * 34, TEXT2)
        o.append(t)
    o.append("</g>")
    o.append(f'<rect x=".75" y=".75" width="{W - 1.5}" height="{H - 1.5}" rx="12" fill="none" stroke="#2A3B6E" stroke-width="1.5"/>')
    o.append("</svg>")
    return finish("".join(o))


def pill(cx, cy, label, filled, uid):
    t, w = text(label, "medium", 11.5, 0, 0, "#1A1206" if filled else GOLD, spacing=1.6)
    pw, ph = w + 28, 28
    x, y = cx - pw / 2, cy - ph / 2
    if filled:
        box = f'<rect x="{num(x)}" y="{num(y)}" width="{num(pw)}" height="{ph}" rx="14" fill="url(#{uid}gh)"/>'
    else:
        box = f'<rect x="{num(x + .5)}" y="{num(y + .5)}" width="{num(pw - 1)}" height="{ph - 1}" rx="13.5" fill="none" stroke="{GOLD}" stroke-opacity=".7"/>'
    t, _ = text(label, "medium", 11.5, cx, cy + 4, "#1A1206" if filled else GOLD, anchor="middle", spacing=1.6)
    return box + t


# --- the screens picture for the README ---

SCREENS = [("1-qibla", "Qibla"), ("1b-facing", "Facing the Qibla"), ("7-earth", "Earth"), ("8c-prayer", "Prayer times"),
           ("8d-prayer-alerts", "Alerts"), ("9-mosques", "Mosques"), ("4-sun", "Sun"), ("6-room", "Room")]


def screens(src_dir, out):
    from PIL import Image, ImageDraw, ImageFont
    tw, th = 330, 715
    cols, gap, pad, cap = 4, 26, 40, 46
    rows = math.ceil(len(SCREENS) / cols)
    W = pad * 2 + cols * tw + (cols - 1) * gap
    H = pad * 2 + rows * (th + cap) + (rows - 1) * gap
    bg = Image.new("RGB", (W, H), (10, 18, 48))
    d = ImageDraw.Draw(bg)
    f = ImageFont.truetype(os.path.join(FONT_DIR, "cormorant_bold.ttf"), 30)
    for i, (name, title) in enumerate(SCREENS):
        im = Image.open(os.path.join(src_dir, name + ".png")).convert("RGB").resize((tw, th), Image.LANCZOS)
        x = pad + (i % cols) * (tw + gap)
        y = pad + (i // cols) * (th + cap + gap)
        mask = Image.new("L", (tw, th), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, tw - 1, th - 1], 26, fill=255)
        d.rounded_rectangle([x - 3, y - 3, x + tw + 2, y + th + 2], 29, outline=(201, 160, 78), width=2)
        bg.paste(im, (x, y), mask)
        d.text((x + tw / 2, y + th + 28), title, font=f, fill=(217, 180, 95), anchor="mm")
    bg.save(out, quality=86, optimize=True, progressive=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--card")
    ap.add_argument("--screens")
    a = ap.parse_args()
    os.makedirs(DOCS, exist_ok=True)
    if a.card:
        with open(a.card, "w", encoding="utf-8") as fh:
            fh.write(card())
        print("card", os.path.getsize(a.card))
        return
    if a.screens:
        out = os.path.join(DOCS, "screens.jpg")
        screens(a.screens, out)
        print("screens", os.path.getsize(out))
        return
    for name, fn in (("banner.svg", banner), ("download.svg", download_button)):
        path = os.path.join(DOCS, name)
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(fn())
        print(name, os.path.getsize(path))


if __name__ == "__main__":
    main()
