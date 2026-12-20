import numpy as np, colour, json, sys
from PIL import Image, ImageDraw, ImageFont
data = np.loadtxt('sky.txt')
lam = np.arange(360, 831, 10)
cmfs = colour.MSDS_CMFS['CIE 1931 2 Degree Standard Observer']
xb = np.array([cmfs[l][0] for l in lam]); yb = np.array([cmfs[l][1] for l in lam]); zb = np.array([cmfs[l][2] for l in lam])
M = np.array([[3.2406, -1.5372, -0.4986], [-0.9689, 1.8758, 0.0415], [0.0557, -0.2040, 1.0570]])  # XYZ (D65) to linear sRGB

# The natural night sky (airglow and starlight), about 21.8 magnitudes per square arcsecond: 2e-4 cd/m2.
NIGHT_Y = 2.0e-4
NIGHT_XY = (0.215, 0.195)
LOG_MIN, LOG_MAX = np.log10(1.5e-4), np.log10(2.5e4)

def xyz_of(L):
    return 6830 * np.array([L @ xb, L @ yb, L @ zb])

def display(XYZ):
    X, Y, Z = XYZ
    # add the night sky floor
    nx, ny = NIGHT_XY
    X += NIGHT_Y * nx / ny; Z += NIGHT_Y * (1 - nx - ny) / ny; Y += NIGHT_Y
    s = X + Y + Z
    x, y = X / s, Y / s
    # brightness the eye judges: a log scale from the night sky to the bright day horizon
    v = (np.log10(Y) - LOG_MIN) / (LOG_MAX - LOG_MIN)
    v = min(max(v, 0.0), 1.0)
    yd = 0.0045 + 0.56 * v ** 2.3
    # colour fades as rods take over in the dark (mesopic vision), down to a third of it at night
    sat = 1.35 * (0.62 + 0.38 * min(max((np.log10(Y) + 3.5) / 2.5, 0), 1))
    wx, wy = 0.3127, 0.3290
    x = wx + (x - wx) * sat; y = wy + (y - wy) * sat
    XYZd = np.array([x / y * yd, yd, (1 - x - y) / y * yd])
    rgb = M @ XYZd
    # keep the hue if a channel falls out of range: mix toward the grey of the same luminance
    if rgb.min() < 0:
        g = yd
        t = g / (g - rgb.min())
        rgb = g + (rgb - g) * t
    rgb = np.clip(rgb, 0, None)
    if rgb.max() > 1: rgb = rgb / rgb.max()
    enc = np.where(rgb <= 0.0031308, 12.92 * rgb, 1.055 * np.power(rgb, 1 / 2.4) - 0.055)
    return tuple(int(round(c * 255)) for c in np.clip(enc, 0, 1)), Y

rows = {}
for row in data:
    sa, vi = round(row[0], 2), int(row[1])
    rows.setdefault(sa, [None] * 4)[vi] = display(xyz_of(row[2:]))

alts = sorted(rows)
out = {'alts': alts, 'zenith': [rows[a][0][0] for a in alts], 'mid': [rows[a][1][0] for a in alts],
       'horizon': [rows[a][2][0] for a in alts], 'away': [rows[a][3][0] for a in alts],
       'lum': [[rows[a][k][1] for k in range(4)] for a in alts]}
json.dump(out, open('sky.json', 'w'))

# preview: phone-shaped gradients for some sun altitudes
show = [-24, -18, -16, -14, -12, -10, -8, -6, -4, -2, 0, 2, 5, 10, 20, 40, 60]
W, H = 96, 200
img = Image.new('RGB', (len(show) * (W + 8) + 8, H + 40), (20, 20, 20))
d = ImageDraw.Draw(img)
for k, a in enumerate(show):
    z, m, h = rows[float(a)][0][0], rows[float(a)][1][0], rows[float(a)][2][0]
    for yy in range(H):
        t = yy / (H - 1)
        if t < 0.55:
            u = t / 0.55; c = tuple(int(z[i] + (m[i] - z[i]) * u) for i in range(3))
        else:
            u = (t - 0.55) / 0.45; c = tuple(int(m[i] + (h[i] - m[i]) * u) for i in range(3))
        d.line([(8 + k * (W + 8), yy + 8), (8 + k * (W + 8) + W - 1, yy + 8)], fill=c)
    d.text((8 + k * (W + 8) + 30, H + 14), f"{a}°", fill=(230, 220, 200))
img.save('preview.png')
for a in show:
    print(a, rows[float(a)][0][0], rows[float(a)][1][0], rows[float(a)][2][0])

# Kotlin table for the app
def hexs(cols):
    return ', '.join('0x%02X%02X%02X' % c for c in cols)
def wrap(s, n=8):
    parts = s.split(', ')
    return ',\n        '.join(', '.join(parts[i:i + n]) for i in range(0, len(parts), n))
kt = f'''package com.zaidsuhail.samt.core

/**
 * The colour of the clear sky for the sun at any altitude from {alts[0]:.0f}° to {alts[-1]:.0f}°, every {alts[1]-alts[0]:.1f}°.
 * Made by tools/sky (sky.c and tone.py): spectral sunlight from 360 to 830 nm through a spherical atmosphere
 * 120 km deep, with Rayleigh scattering by air, Mie scattering by haze (optical depth 0.1), ozone absorption,
 * the Earth's shadow and multiple scattering, then turned into screen colours on a log scale of brightness
 * from the night sky (2e-4 cd/m²) to the bright day horizon. Colours are 0xRRGGBB.
 */
object SkyColours {{
    const val FIRST = {alts[0]:.1f}
    const val STEP = {alts[1]-alts[0]:.1f}

    /** Straight up. */
    private val ZENITH = intArrayOf(
        {wrap(hexs(out['zenith']))},
    )

    /** 25° up, 60° round from the sun. */
    private val MID = intArrayOf(
        {wrap(hexs(out['mid']))},
    )

    /** 3° up, 35° round from the sun: where the glow of dawn and dusk (the shafaq) shows. */
    private val HORIZON = intArrayOf(
        {wrap(hexs(out['horizon']))},
    )

    /** Zenith, middle and horizon colours for the sun at [altitude] degrees, blended between rows. */
    fun at(altitude: Double): IntArray {{
        val x = ((altitude - FIRST) / STEP).coerceIn(0.0, (ZENITH.size - 1).toDouble())
        val i = x.toInt().coerceAtMost(ZENITH.size - 2)
        val f = x - i
        return intArrayOf(mix(ZENITH[i], ZENITH[i + 1], f), mix(MID[i], MID[i + 1], f), mix(HORIZON[i], HORIZON[i + 1], f))
    }}

    private fun mix(a: Int, b: Int, f: Double): Int {{
        fun ch(c: Int, s: Int) = (c shr s) and 0xFF
        fun m(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * f).toInt().coerceIn(0, 255)
        return (m(16) shl 16) or (m(8) shl 8) or m(0)
    }}
}}
'''
open('SkyColours.kt', 'w').write(kt)
print(len(out['zenith']), 'rows')
