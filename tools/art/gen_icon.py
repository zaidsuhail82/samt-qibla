#!/usr/bin/env python3
"""
Writes the launcher icon layers as Android vector drawables, and an SVG preview of the same shapes:
a gold compass (bezel with ticks and a compass rose) with the Kaaba in the middle.
Run from the repository root:

  python3 tools/art/gen_icon.py [--preview out.svg]
"""
import argparse
import math
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DRAWABLE = os.path.join(ROOT, "app", "src", "main", "res", "drawable")

C = 54.0                # centre of the 108 unit icon
BEZEL_R = 31.5          # outer edge of the gold bezel, inside the 66 unit safe zone
FACE_R = 24.0           # inner edge of the bezel: the dial face
KAABA_SCALE = 1.48      # the Kaaba is drawn in a 24 unit box
KAABA_CY = 54.6

# Real gold: bright highlights, warm mid tones and deep brown shadows
GOLD_SWEEP = [
    (0.00, "#FF7A5413"), (0.07, "#FFD9AE45"), (0.13, "#FFFFF4C9"), (0.20, "#FFE2B850"), (0.29, "#FF8F6519"),
    (0.38, "#FFC9982F"), (0.45, "#FFFFF0B8"), (0.52, "#FFD4A93C"), (0.61, "#FF7E5714"), (0.70, "#FFC39231"),
    (0.78, "#FFFCE7A6"), (0.87, "#FFB8862B"), (1.00, "#FF7A5413"),
]
GOLD_LIGHT = [(0.0, "#FFFFF6D5"), (0.45, "#FFF3D27A"), (1.0, "#FFD9AE45")]
GOLD_DARK = [(0.0, "#FFC99A2E"), (0.55, "#FF9C7020"), (1.0, "#FF6E4A10")]
FACE = [(0.0, "#FF2B3F80"), (0.6, "#FF162452"), (1.0, "#FF0A1230")]

# Kaaba faces in its 24 unit box: (fill, alpha in the monochrome layer, points)
KAABA = [
    ("#FF3A3A44", 0.55, [(12, 2), (22, 7), (12, 12), (2, 7)]),             # roof
    ("#FF0B0B0F", 0.30, [(2, 7), (12, 12), (12, 23), (2, 18)]),             # left wall
    ("#FF1B1B22", 0.42, [(12, 12), (22, 7), (22, 18), (12, 23)]),           # right wall
    ("#FFF6D77F", 1.00, [(2, 9.8), (12, 14.8), (12, 16.9), (2, 11.9)]),     # gold band (hizam), left
    ("#FFD2A23E", 1.00, [(12, 14.8), (22, 9.8), (22, 11.9), (12, 16.9)]),   # gold band, right
    ("#FFE9C46A", 1.00, [(5.4, 14.6), (8.6, 16.2), (8.6, 20.2), (5.4, 18.6)]),  # door
]
KAABA_OUTLINE = [(2, 7), (12, 2), (22, 7), (22, 18), (12, 23), (2, 18)]


def kaaba_xy(x, y):
    return C + (x - 12) * KAABA_SCALE, KAABA_CY + (y - 12.5) * KAABA_SCALE


def polar(r, deg):
    a = math.radians(deg)
    return C + r * math.sin(a), C - r * math.cos(a)


def path_poly(pts):
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in pts) + " Z"


def path_circle(r, cx=C, cy=C):
    return f"M{cx:.2f},{cy - r:.2f} a{r:.2f},{r:.2f} 0 1,1 -0.01,0 Z"


# Shapes, drawn in order. fill/stroke is a colour "#AARRGGBB" or a gradient dict.
def shapes():
    s = []
    s.append(dict(d=path_circle(BEZEL_R + 1.4, C, C + 1.3), fill="#45000000"))                      # shadow
    s.append(dict(d=path_circle(BEZEL_R), fill=dict(type="sweep", cx=C, cy=C, stops=GOLD_SWEEP, rot=-28)))
    s.append(dict(d=path_circle(BEZEL_R - 0.45), stroke="#FF5A3E10", width=0.9))                      # outer edge
    s.append(dict(d=path_circle(BEZEL_R - 1.35), stroke="#B3FFF6D5", width=0.5))                      # bevel light
    # ticks every 10 degrees, longer at the four cardinal points
    for k in range(36):
        deg = k * 10
        major = k % 9 == 0
        p1 = polar(FACE_R + 0.8, deg)
        p2 = polar(FACE_R + (4.6 if major else 2.6), deg)
        s.append(dict(d=f"M{p1[0]:.2f},{p1[1]:.2f} L{p2[0]:.2f},{p2[1]:.2f}", stroke="#FF4A3410",
                      width=1.05 if major else 0.6, cap="round"))
    s.append(dict(d=path_circle(FACE_R + 0.35), fill="#FF4A3410"))                                     # inner bevel
    s.append(dict(d=path_circle(FACE_R), fill=dict(type="radial", cx=C - 6, cy=C - 8, r=FACE_R * 1.45, stops=FACE)))
    s.append(dict(d=path_circle(FACE_R - 2.2), stroke="#40D9AE45", width=0.5))                        # engraved ring
    # compass rose: short diagonal points first, then the four long cardinal points, each in two gold halves
    for deg, length, half in [(45, 15.0, 3.0), (135, 15.0, 3.0), (225, 15.0, 3.0), (315, 15.0, 3.0),
                              (0, 22.4, 4.4), (90, 22.4, 4.4), (180, 22.4, 4.4), (270, 22.4, 4.4)]:
        tip = polar(length, deg)
        left = polar(half, deg - 90)
        right = polar(half, deg + 90)
        s.append(dict(d=path_poly([(C, C), left, tip]),
                      fill=dict(type="linear", x1=left[0], y1=left[1], x2=tip[0], y2=tip[1], stops=GOLD_LIGHT)))
        s.append(dict(d=path_poly([(C, C), tip, right]),
                      fill=dict(type="linear", x1=right[0], y1=right[1], x2=tip[0], y2=tip[1], stops=GOLD_DARK)))
    # the Kaaba, with a gold rim so it stands out from the rose
    s.append(dict(d=path_poly([kaaba_xy(x, y) for x, y in KAABA_OUTLINE]), stroke="#FFF3D27A", width=2.2, join="round"))
    for fill, _a, pts in KAABA:
        s.append(dict(d=path_poly([kaaba_xy(x, y) for x, y in pts]), fill=fill))
    s.append(dict(d=path_poly([kaaba_xy(x, y) for x, y in KAABA_OUTLINE]), stroke="#FF1A1206", width=0.7, join="round"))
    return s


def xml_gradient(g, attr):
    stops = "".join(f'<item android:offset="{o}" android:color="{c}" />' for o, c in g["stops"])
    if g["type"] == "linear":
        head = (f'<gradient android:type="linear" android:startX="{g["x1"]:.2f}" android:startY="{g["y1"]:.2f}" '
                f'android:endX="{g["x2"]:.2f}" android:endY="{g["y2"]:.2f}">')
    elif g["type"] == "radial":
        head = (f'<gradient android:type="radial" android:centerX="{g["cx"]:.2f}" android:centerY="{g["cy"]:.2f}" '
                f'android:gradientRadius="{g["r"]:.2f}">')
    else:
        head = f'<gradient android:type="sweep" android:centerX="{g["cx"]:.2f}" android:centerY="{g["cy"]:.2f}">'
    return f'<aapt:attr name="android:{attr}">{head}{stops}</gradient></aapt:attr>'


def foreground_xml():
    out = [
        '<?xml version="1.0" encoding="utf-8"?>',
        '<!-- Generated by tools/art/gen_icon.py -->',
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"',
        '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">',
    ]
    for sh in shapes():
        attrs = [f'android:pathData="{sh["d"]}"']
        inner = ""
        fill = sh.get("fill")
        if isinstance(fill, str):
            attrs.append(f'android:fillColor="{fill}"')
        elif isinstance(fill, dict):
            if fill["type"] == "sweep" and fill.get("rot"):
                # a sweep gradient cannot be turned, so draw it in a rotated group
                inner = xml_gradient(fill, "fillColor")
                out.append(f'    <group android:rotation="{fill["rot"]}" android:pivotX="{C}" android:pivotY="{C}">')
                out.append(f'        <path {" ".join(attrs)}>{inner}</path>')
                out.append('    </group>')
                continue
            inner = xml_gradient(fill, "fillColor")
        if "stroke" in sh:
            attrs.append(f'android:strokeColor="{sh["stroke"]}" android:strokeWidth="{sh["width"]}"')
            if sh.get("cap"):
                attrs.append('android:strokeLineCap="round"')
            if sh.get("join"):
                attrs.append('android:strokeLineJoin="round"')
        out.append(f'    <path {" ".join(attrs)}>{inner}</path>' if inner else f'    <path {" ".join(attrs)} />')
    out.append('</vector>')
    return "\n".join(out) + "\n"


def monochrome_xml():
    out = [
        '<?xml version="1.0" encoding="utf-8"?>',
        '<!-- Generated by tools/art/gen_icon.py -->',
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">',
        f'    <path android:strokeColor="#FFFFFFFF" android:strokeWidth="4.5" android:pathData="{path_circle((BEZEL_R + FACE_R) / 2 + 0.6)}" />',
    ]
    # the cardinal points of the rose, only the part outside the Kaaba
    for deg in (0, 90, 180, 270):
        tip = polar(22.4, deg)
        base = polar(16.8, deg)
        a = math.radians(deg)
        dx, dy = 1.5 * math.cos(a), 1.5 * math.sin(a)
        pts = [(base[0] - dx, base[1] - dy), tip, (base[0] + dx, base[1] + dy)]
        out.append(f'    <path android:fillColor="#FFFFFFFF" android:fillAlpha="0.8" android:pathData="{path_poly(pts)}" />')
    for _f, a, pts in KAABA:
        out.append(f'    <path android:fillColor="#FFFFFFFF" android:fillAlpha="{a}" android:pathData="{path_poly([kaaba_xy(x, y) for x, y in pts])}" />')
    out.append('</vector>')
    return "\n".join(out) + "\n"


def svg_color(c):
    return "#" + c[3:], int(c[1:3], 16) / 255


def lerp_stops(stops, t):
    for (o1, c1), (o2, c2) in zip(stops, stops[1:]):
        if o1 <= t <= o2:
            f = 0 if o2 == o1 else (t - o1) / (o2 - o1)
            a = [int(c1[i:i + 2], 16) for i in (3, 5, 7)]
            b = [int(c2[i:i + 2], 16) for i in (3, 5, 7)]
            return "#%02X%02X%02X" % tuple(round(x + (y - x) * f) for x, y in zip(a, b))
    return "#" + stops[-1][1][3:]


def preview_svg(size=432):
    defs, body = [], []
    gid = 0
    for sh in shapes():
        fill = sh.get("fill")
        if isinstance(fill, dict) and fill["type"] == "sweep":
            # SVG has no sweep gradient: draw thin wedges instead, clipped to the shape
            gid += 1
            defs.append(f'<clipPath id="c{gid}"><path d="{sh["d"]}"/></clipPath>')
            wedges = []
            n = 240
            for i in range(n):
                t = (i + 0.5) / n
                a1 = (i / n) * 360 + fill.get("rot", 0)
                a2 = ((i + 1.05) / n) * 360 + fill.get("rot", 0)
                p1 = (C + 60 * math.cos(math.radians(a1)), C + 60 * math.sin(math.radians(a1)))
                p2 = (C + 60 * math.cos(math.radians(a2)), C + 60 * math.sin(math.radians(a2)))
                wedges.append(f'<path d="M{C},{C} L{p1[0]:.2f},{p1[1]:.2f} L{p2[0]:.2f},{p2[1]:.2f} Z" fill="{lerp_stops(fill["stops"], t)}"/>')
            body.append(f'<g clip-path="url(#c{gid})">{"".join(wedges)}</g>')
            continue
        attrs = [f'd="{sh["d"]}"']
        if isinstance(fill, str):
            c, a = svg_color(fill)
            attrs.append(f'fill="{c}" fill-opacity="{a:.3f}"')
        elif isinstance(fill, dict):
            gid += 1
            stops = "".join(f'<stop offset="{o}" stop-color="{svg_color(c)[0]}"/>' for o, c in fill["stops"])
            if fill["type"] == "linear":
                defs.append(f'<linearGradient id="g{gid}" gradientUnits="userSpaceOnUse" x1="{fill["x1"]:.2f}" y1="{fill["y1"]:.2f}" '
                            f'x2="{fill["x2"]:.2f}" y2="{fill["y2"]:.2f}">{stops}</linearGradient>')
            else:
                defs.append(f'<radialGradient id="g{gid}" gradientUnits="userSpaceOnUse" cx="{fill["cx"]:.2f}" cy="{fill["cy"]:.2f}" '
                            f'r="{fill["r"]:.2f}">{stops}</radialGradient>')
            attrs.append(f'fill="url(#g{gid})"')
        else:
            attrs.append('fill="none"')
        if "stroke" in sh:
            c, a = svg_color(sh["stroke"])
            attrs.append(f'stroke="{c}" stroke-opacity="{a:.3f}" stroke-width="{sh["width"]}"')
            if sh.get("cap"):
                attrs.append('stroke-linecap="round"')
            if sh.get("join"):
                attrs.append('stroke-linejoin="round"')
        body.append(f'<path {" ".join(attrs)}/>')
    bg = ('<radialGradient id="bg" cx="54" cy="50" r="76" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#24366E"/>'
          '<stop offset="0.6" stop-color="#111C42"/><stop offset="1" stop-color="#080F28"/></radialGradient>'
          '<clipPath id="mask"><circle cx="54" cy="54" r="36"/></clipPath>')
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 108 108"><defs>{bg}{"".join(defs)}</defs>'
            f'<g clip-path="url(#mask)"><rect width="108" height="108" fill="url(#bg)"/>{"".join(body)}</g></svg>')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview")
    a = ap.parse_args()
    with open(os.path.join(DRAWABLE, "ic_launcher_foreground.xml"), "w") as f:
        f.write(foreground_xml())
    with open(os.path.join(DRAWABLE, "ic_launcher_monochrome.xml"), "w") as f:
        f.write(monochrome_xml())
    if a.preview:
        with open(a.preview, "w") as f:
            f.write(preview_svg())


if __name__ == "__main__":
    main()
