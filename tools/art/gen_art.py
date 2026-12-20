#!/usr/bin/env python3
"""
Makes the app's font files and the calligraphy outlines in ArtData.kt.

The Arabic words and numerals are shaped with HarfBuzz and stored as vector outlines, so they look the same
on every phone. Fonts come from the @fontsource npm packages (SIL Open Font License):

  mkdir -p /tmp/fonts && cd /tmp/fonts
  for p in reem-kufi amiri cormorant-garamond eb-garamond; do npm pack @fontsource/$p@5.3.1; done
  for f in *.tgz; do d=${f#fontsource-}; d=${d%-5.3.1.tgz}; mkdir -p $d && tar xzf $f -C $d; done
  pip install uharfbuzz fonttools brotli
  python3 tools/art/gen_art.py --fonts /tmp/fonts
"""
import argparse
import io
import os
import sys

import uharfbuzz as hb
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

FONTS = {}
_cache = {}


def load(key):
    if key in _cache:
        return _cache[key]
    tt = TTFont(FONTS[key])
    tt.flavor = None
    buf = io.BytesIO()
    tt.save(buf)
    data = buf.getvalue()
    tt = TTFont(io.BytesIO(data))
    face = hb.Face(data)
    font = hb.Font(face)
    _cache[key] = (tt, font, tt['head'].unitsPerEm)
    return _cache[key]


def shape(text, key, size, direction=None):
    tt, font, upem = load(key)
    buf = hb.Buffer()
    buf.add_str(text)
    buf.guess_segment_properties()
    if direction:
        buf.direction = direction
    hb.shape(font, buf, {'kern': True, 'liga': True})
    gs = tt.getGlyphSet()
    order = tt.getGlyphOrder()
    k = size / upem
    pen = SVGPathPen(gs, ntos=lambda v: ('%.2f' % v).rstrip('0').rstrip('.'))
    x = 0
    for info, pos in zip(buf.glyph_infos, buf.glyph_positions):
        name = order[info.codepoint]
        tp = TransformPen(pen, (k, 0, 0, -k, (x + pos.x_offset) * k, -pos.y_offset * k))
        gs[name].draw(tp)
        x += pos.x_advance
    # bounds
    bp = BoundsPen(gs)
    x = 0
    for info, pos in zip(buf.glyph_infos, buf.glyph_positions):
        name = order[info.codepoint]
        gs[name].draw(TransformPen(bp, (k, 0, 0, -k, (x + pos.x_offset) * k, -pos.y_offset * k)))
        x += pos.x_advance
    xmin, ymin, xmax, ymax = bp.bounds
    return {'d': pen.getCommands(), 'adv': x * k, 'bbox': [round(xmin, 2), round(ymin, 2), round(xmax, 2), round(ymax, 2)]}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--fonts", required=True, help="folder with the extracted @fontsource packages")
    args = parser.parse_args()
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    app = os.path.join(root, "app", "src", "main")
    f = os.path.abspath(args.fonts)

    def pkg(name, file):
        return os.path.join(f, name, "package", "files", file)

    FONTS.update({
        "kufi700": pkg("reem-kufi", "reem-kufi-arabic-700-normal.woff2"),
        "kufi600": pkg("reem-kufi", "reem-kufi-arabic-600-normal.woff2"),
        "naskh700": pkg("amiri", "amiri-arabic-700-normal.woff2"),
        "corm700": pkg("cormorant-garamond", "cormorant-garamond-latin-700-normal.woff2"),
        "eb500": pkg("eb-garamond", "eb-garamond-latin-500-normal.woff2"),
    })
    os.makedirs(os.path.join(app, "res", "font"), exist_ok=True)
    os.makedirs(os.path.join(app, "assets", "licenses"), exist_ok=True)
    conv = {
        "cormorant_semibold.ttf": pkg("cormorant-garamond", "cormorant-garamond-latin-600-normal.woff2"),
        "cormorant_bold.ttf": pkg("cormorant-garamond", "cormorant-garamond-latin-700-normal.woff2"),
        "ebgaramond_regular.ttf": pkg("eb-garamond", "eb-garamond-latin-400-normal.woff2"),
        "ebgaramond_medium.ttf": pkg("eb-garamond", "eb-garamond-latin-500-normal.woff2"),
        "amiri_regular.ttf": pkg("amiri", "amiri-arabic-400-normal.woff2"),
    }
    for name, src in conv.items():
        t = TTFont(src)
        t.flavor = None
        t.save(os.path.join(app, "res", "font", name))
    for fam, d in (("ReemKufi", "reem-kufi"), ("Amiri", "amiri"), ("CormorantGaramond", "cormorant-garamond"), ("EBGaramond", "eb-garamond")):
        with open(os.path.join(f, d, "package", "LICENSE")) as src, open(os.path.join(app, "assets", "licenses", f"OFL-{fam}.txt"), "w") as out:
            out.write(src.read())

    def g(text, font, size, direction=None):
        r = shape(text, font, size, direction)
        x0, y0, x1, y1 = r['bbox']
        return f'Art("{r["d"]}", {r["adv"]:.2f}f, {x0:.2f}f, {y0:.2f}f, {x1:.2f}f, {y1:.2f}f)'
    AR_DIGITS = '٠١٢٣٤٥٦٧٨٩'
    def arabic_indic(n): return ''.join(AR_DIGITS[int(c)] for c in str(n))
    lines = []
    lines.append('    /** Arabic-Indic degree numerals for the rim, every 10 degrees (Amiri Bold, 10 units). */')
    lines.append('    val rimNumerals: Map<Int, Art> = mapOf(\n' + ',\n'.join(f'        {d} to {g(arabic_indic(d), "naskh700", 10.5, "ltr")}' for d in range(10, 360, 10)) + '\n    )')
    lines.append('    /** Cardinal words in Kufic (Reem Kufi Bold): north, east, south, west. */')
    lines.append('    val cardinalArabic: Map<Int, Art> = mapOf(\n' + ',\n'.join(f'        {d} to {g(w, "kufi700", 14)}' for d, w in ((0, 'شمال'), (90, 'شرق'), (180, 'جنوب'), (270, 'غرب'))) + '\n    )')
    lines.append('    val cardinalLatin: Map<Int, Art> = mapOf(\n' + ',\n'.join(f'        {d} to {g(w, "corm700", 12.5)}' for d, w in ((0, 'N'), (90, 'E'), (180, 'S'), (270, 'W'))) + '\n    )')
    lines.append('    val degreeNumbers: Map<Int, Art> = mapOf(\n' + ',\n'.join(f'        {d} to {g(str(d), "eb500", 10)}' for d in (30, 60, 120, 150, 210, 240, 300, 330)) + '\n    )')
    titles = [('titleQibla', 'سمت القبلة', 'kufi600'), ('titleSun', 'الشمس', 'kufi600'), ('titleRoom', 'الغرفة', 'kufi600'),
              ('titleAtlas', 'الأطلس', 'kufi600'), ('titleAccuracy', 'الدقة', 'kufi600'), ('titleCalibrate', 'المعايرة', 'kufi600'),
              ('titleSky', 'الشمس والقمر', 'kufi600'), ('titleEarth', 'الأرض', 'kufi600'),
              ('titlePrayer', 'مواقيت الصلاة', 'kufi600'), ('titleMosques', 'المساجد', 'kufi600'), ('logo', 'سمت', 'kufi700')]
    lines.append('    // Titles, drawn at 26 units (logo at 26 too; scale as needed).')
    for key, text, font in titles:
        lines.append(f'    /** {text} */\n    val {key} = {g(text, font, 26)}')
    header = [
        "package com.zaidsuhail.samt.ui.art",
        "",
        "// Generated by tools/art/gen_art.py: outlines shaped with HarfBuzz from Reem Kufi, Amiri,",
        "// Cormorant Garamond and EB Garamond (SIL Open Font License). Do not edit by hand.",
        "// Every Arabic string here is a plain dictionary word or a standard numeral.",
        "",
        "/** SVG path data with its advance width and bounding box, in drawing units (baseline at y = 0). */",
        "class Art(val d: String, val advance: Float, val x0: Float, val y0: Float, val x1: Float, val y1: Float) {",
        "    val width: Float get() = x1 - x0",
        "    val height: Float get() = y1 - y0",
        "}",
        "",
        "object ArtData {",
    ]
    src = "\n".join(header) + "\n" + "\n".join(lines) + "\n}\n"
    out = os.path.join(app, 'java', 'com', 'zaidsuhail', 'samt', 'ui', 'art', 'ArtData.kt')
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, 'w') as fh:
        fh.write(src)
    print('ArtData.kt', len(src), 'chars')


if __name__ == "__main__":
    main()
