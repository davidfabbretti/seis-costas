#!/usr/bin/env python3
"""Dibuja los keyframes de las animaciones de la TV (docs/diseno/animaciones/guias/<evento>-<jugador>-<inicio|fin>.png).
Son guías de composición para pasar a foto realista; los prompts están en docs/diseno/animaciones/prompts.md.
Uso: python3 tools/animaciones.py [evento ...]   (usa Chrome; CHROME=<ruta> si está en otro lado)"""
import os, pathlib, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor
from bienvenida import (W, H, DARK, BEAM, FAM, HOR, blob, path, el, sky, beams, lighthouse, dome, bridge, spiral, bank,
                        emblem, reed, salt, kelp, coral, slate)

OUT = pathlib.Path(__file__).resolve().parent.parent / 'docs/diseno/animaciones/guias'
WHO = ['ambar', 'magenta', 'turquesa', 'hueso']
ROCK = ('#7C8A6A', '#4E5A48')

def sea():
    out = el('rect', x=0, y=HOR, width=W, height=H - HOR, fill='#113747')
    return out + ''.join(el('rect', x=0, y=y, width=W, height=H - y, fill=c) for y, c in [(620, '#0E2F3F'), (780, '#0C2937'), (940, '#0A2330')])
def isle(x, y, rx, ry, seed, c=ROCK):
    d = ry * .55
    return path(blob(x, y + d, rx, ry, seed), fill=c[1]) + path(blob(x, y + d * .5, rx, ry, seed), fill=c[1]) + path(blob(x, y, rx, ry, seed), fill=c[0]) + path(blob(x, y, rx, ry, seed + .4, .75), fill='none', stroke=c[1], stroke_width=4, opacity=.6)
def post(x, y, k, p, lit):
    """Puesto de Vigía: plataforma alta de madera con techo y farol."""
    g = ''.join(path(f'M{x + a * k},{y}L{x + a * .7 * k},{y - 120 * k}', stroke=DARK, stroke_width=9 * k) for a in (-34, 34)) + path(f'M{x - 32 * k},{y - 20 * k}L{x + 26 * k},{y - 100 * k}M{x + 32 * k},{y - 20 * k}L{x - 26 * k},{y - 100 * k}', stroke=DARK, stroke_width=5 * k)
    if lit: g += el('circle', cx=x, cy=y - 162 * k, r=52 * k, fill=BEAM, opacity=.3)
    g += el('rect', x=x - 14 * k, y=y - 182 * k, width=28 * k, height=36 * k, rx=6 * k, fill=BEAM if lit else '#36586A', stroke=DARK, stroke_width=5 * k)
    g += el('rect', x=x - 40 * k, y=y - 146 * k, width=80 * k, height=36 * k, fill=FAM[p], stroke=DARK, stroke_width=6 * k) + emblem(p, x, y - 128 * k, 1.7 * k)
    return g + path(f'M{x - 44 * k},{y - 182 * k}L{x},{y - 222 * k}L{x + 44 * k},{y - 182 * k}Z', fill=FAM[p], stroke=DARK, stroke_width=6 * k, stroke_linejoin='round')
def crate(x, y, k, p):
    return el('rect', x=x - 40 * k, y=y - 60 * k, width=80 * k, height=60 * k, rx=5 * k, fill='#9A6B3C', stroke=DARK, stroke_width=6 * k) + el('rect', x=x - 40 * k, y=y - 44 * k, width=80 * k, height=28 * k, fill=FAM[p], stroke=DARK, stroke_width=4 * k) + emblem(p, x, y - 30 * k, 1.4 * k)
def raft(x, y, k, load):
    return el('rect', x=x - 90 * k, y=y - 12 * k, width=180 * k, height=24 * k, rx=10 * k, fill='#8A6238', stroke=DARK, stroke_width=6 * k) + load(x, y - 12 * k, k)

def walkway(p, e):
    a = isle(250, 800, 430, 120, 1) + isle(1670, 800, 430, 120, 3)
    return a + (bridge((610, 790), (1310, 790), p, 2.6, 34) if e else '') + reed(180, 780, 1.6) + reed(1740, 780, 1.6)
def shelter(p, e): return isle(960, 820, 640, 150, 2) + reed(480, 830, 1.5) + reed(1430, 830, 1.5) + (dome(960, 860, 4.2, p) if e else '')
def light(p, e):
    b = beams(960, 860 - 175 * 3.1, 2.2, .6) if e else ''
    return b + isle(960, 830, 640, 150, 2) + reed(480, 840, 1.5) + reed(1430, 840, 1.5) + (lighthouse(960, 870, 3.1, p, True) if e else dome(960, 870, 3.2, p))
def crossing(p, e):
    pts = [(260, 930, 230, 60), (700, 800, 190, 48), (1180, 850, 190, 48), (1610, 740, 170, 42), (1190, 640, 130, 30), (760, 610, 110, 24)]
    out = ''
    for i in range(5, 0, -1):
        (x, y, r, _), (u, v, q, _) = pts[i - 1], pts[i]; s = 1 if u > x else -1; k = [1.7, 1.5, 1.3, 1, .7][i - 1]
        a, b = (x + s * r * .75, y), (u - s * q * .75, v)
        out += bridge(a, b, p, k, 22 * k)
        if e: out += ''.join(el('circle', cx=a[0] + (b[0] - a[0]) * t, cy=a[1] + (b[1] - a[1]) * t - 14 * k, r=r2 * k, fill=BEAM, opacity=o) for t in (0, .33, .66, 1) for r2, o in ((30, .25), (10, 1)))
    return out + ''.join(isle(x, y, rx, ry, i + 1) for i, (x, y, rx, ry) in reversed(list(enumerate(pts))))
def guard(p, e):
    P = [(520, 800, 1.7), (960, 860, 2.4), (1400, 800, 1.7)]
    return (''.join(beams(x, y - 162 * k, k * .8, .5) for x, y, k in P) if e else '') + isle(960, 830, 740, 160, 2) + ''.join(post(x, y, k, p, e) for x, y, k in (P[0], P[2], P[1]))
def win(p, e):
    out = ''
    if e:
        for x, y, r in [(420, 230, 150), (960, 130, 110), (1560, 250, 160)]:
            out += ''.join(path(f'M{x},{y}m0,{-r * .3}v{-r * .7}', stroke=FAM[p], stroke_width=9, stroke_linecap='round', transform=f'rotate({a} {x} {y})') for a in range(0, 360, 30))
        out += beams(960, 800 - 175 * 2.3, 2.2, .6)
    out += isle(230, 770, 270, 70, 1) + isle(1690, 770, 270, 70, 3) + bridge((440, 780), (600, 800), p, 1.6, 20) + bridge((1320, 800), (1480, 780), p, 1.6, 20)
    return out + isle(960, 820, 470, 130, 2) + dome(230, 780, 1.9, p) + dome(1690, 780, 1.9, p) + lighthouse(960, 840, 2.3, p, e) + dome(690, 870, 1.7, p) + dome(1230, 870, 1.7, p)
def lookout(p, e):
    out = (beams(960, 860 - 162 * 2.7, 2.2, .3) if e else '') + isle(960, 830, 640, 150, 2) + post(960, 870, 2.7, p, e)
    if e: return out + bank(60, 760, 520, 130, .8) + bank(1870, 760, 520, 130, .8)
    return out + bank(960, 830, 1900, 260, .9, '#A9BFCC') + bank(960, 990, 2100, 230, .95) + spiral(520, 880, 1.6, .9) + spiral(1430, 900, 1.6, .9)
def lowtide(p, e):
    out = path('M0,1080V850Q500,720 960,760T1920,840V1080Z', fill='#A08F6B') + path('M300,1080Q700,900 1000,960T1700,1080Z', fill='#0E2F3F') if e else ''
    out += isle(200, 760, 340, 90, 1) + isle(960, 700, 220, 56, 2) + isle(1720, 760, 340, 90, 3)
    return out + (bridge((470, 750), (770, 705), p, 1.8, 18) + bridge((1150, 705), (1450, 750), p, 1.8, 18) + coral(620, 900, .9) + kelp(1300, 920, 1) if e else '')
def salvage(p, e):
    out = path('M0,1080V900Q700,760 1920,860V1080Z', fill='#A08F6B')
    if not e: return out + crate(620, 640, .8, p) + crate(1290, 620, .7, p)
    return out + crate(720, 950, 2.3, p) + crate(1200, 930, 2.3, p) + reed(720, 815, 1.2) + salt(1200, 795, 1.3)
def toll(p, e):
    P = [(500, 900, 1.5), (960, 960, 1.7), (1420, 900, 1.5)] if e else [(180, 640, .6), (960, 590, .5), (1740, 640, .6)]
    pier = el('rect', x=0, y=1000, width=W, height=80, fill=FAM[p], stroke=DARK, stroke_width=8) + ''.join(path(f'M{x},1000v80', stroke=DARK, stroke_width=5) for x in range(60, W, 90)) + ''.join(el('rect', x=x, y=900, width=36, height=180, rx=8, fill=FAM[p], stroke=DARK, stroke_width=6) + emblem(p, x + 18, 945, 1.8) for x in (40, 1844))
    return ''.join(raft(x, y, k, l) for (x, y, k), l in zip(P, (kelp, salt, slate))) + pier
def mist(p, e):
    out = isle(960, 820, 640, 150, 2) + reed(560, 820, 1.9) + reed(960, 770, 1.6) + reed(1360, 820, 1.9) + reed(800, 900, 2) + reed(1180, 900, 2)
    if e: return out + bank(960, 780, 1700, 330, .93, '#A9BFCC') + bank(960, 960, 2100, 270, .95) + spiral(960, 800, 3.2, .95)
    return out + bank(1900, 640, 620, 110, .8) + spiral(1800, 620, .8, .8)

SCENES = {'pasarela': walkway, 'refugio': shelter, 'faro': light, 'travesia': crossing, 'guardia': guard, 'victoria': win, 'vigia': lookout, 'marea': lowtide, 'naufragio': salvage, 'tributo': toll}
def frames(only):
    for n, f in SCENES.items():
        if only and n not in only: continue
        for p, who in enumerate(WHO):
            for e in (0, 1): yield f'{n}-{who}-{("inicio", "fin")[e]}', f(p, bool(e))
    if not only or 'bruma' in only:
        for e in (0, 1): yield f'bruma-{("inicio", "fin")[e]}', mist(0, bool(e))
def shot(job):
    name, body = job; chrome = os.environ.get('CHROME', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome')
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}">{sky(0)}{sea()}{body}</svg>'
    with tempfile.TemporaryDirectory() as t:
        page = pathlib.Path(t) / 'p.html'; page.write_text(f'<body style="margin:0;overflow:hidden">{svg}')
        subprocess.run([chrome, '--headless=new', f'--user-data-dir={t}/c', '--no-first-run', '--hide-scrollbars', f'--window-size={W},{H}', f'--screenshot={OUT / (name + ".png")}', page.as_uri()], check=True, capture_output=True, timeout=90)
if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(4) as ex: list(ex.map(shot, frames(set(sys.argv[1:]))))
