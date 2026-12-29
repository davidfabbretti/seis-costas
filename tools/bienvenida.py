#!/usr/bin/env python3
"""Dibuja los keyframes de la pantalla de bienvenida (docs/diseno/bienvenida/*.svg y *.png).
Los tres comparten cámara y composición, así un generador de video puede ir de uno al siguiente y volver al primero.
Uso: python3 tools/bienvenida.py   (usa Chrome para pasar a PNG; CHROME=<ruta> si está en otro lado)"""
import math, os, pathlib, random, subprocess, tempfile

OUT = pathlib.Path(__file__).resolve().parent.parent / 'docs/diseno/bienvenida'
W, H, HOR = 1920, 1080, 500
INK, DARK, BEAM = '#12303D', '#0A1E28', '#FFF1A8'
FAM = ['#FFB62E', '#F0419B', '#35D6E6', '#FFF6E0']
RES = {'REED': ('#7FA650', '#5B7F36'), 'CORAL': ('#E0705A', '#B34E3D'), 'SALT': ('#E9E4D4', '#B9B29B'),
       'KELP': ('#2FA38A', '#1D7565'), 'SLATE': ('#8C94B8', '#626A90')}
# id, x, y, radio horizontal, vertical, recurso, semilla
ISLES = [('E', 1190, 590, 150, 34, 'SLATE', 5), ('D', 690, 600, 165, 38, 'SALT', 4),
         ('B', 330, 735, 270, 68, 'CORAL', 2), ('C', 1570, 745, 280, 70, 'KELP', 3), ('A', 950, 865, 350, 92, 'REED', 1)]
# isla, dx, dy, escala, familia
LIGHTS = [('D', -40, -8, .62, 3), ('B', -60, -14, 1.0, 1), ('C', 70, -16, 1.02, 2), ('A', 40, -26, 1.4, 0)]
DOMES = [('E', 30, 0, .62, 2), ('D', 70, 6, .62, 3), ('B', 90, 12, 1.0, 1), ('C', -95, 14, 1.0, 2), ('A', -150, 14, 1.35, 0), ('A', 215, 6, 1.2, 0)]

def el(tag, body=None, **a):
    at = ''.join(f' {k.replace("_", "-")}="{v}"' for k, v in a.items())
    return f'<{tag}{at}/>' if body is None else f'<{tag}{at}>{body}</{tag}>'
def path(d, **a): return el('path', d=d, **a)
def blob(x, y, rx, ry, ph, k=1.0, n=28):
    p = []
    for i in range(n):
        t = 2 * math.pi * i / n; w = k * (1 + .06 * math.sin(3 * t + ph) + .045 * math.sin(5 * t + 2 * ph))
        p.append((x + rx * w * math.cos(t), y + ry * w * math.sin(t)))
    m = lambda i: ((p[i % n][0] + p[(i + 1) % n][0]) / 2, (p[i % n][1] + p[(i + 1) % n][1]) / 2)
    f = lambda q: f'{q[0]:.1f},{q[1]:.1f}'
    return f'M{f(m(0))}' + ''.join(f'Q{f(p[(i + 1) % n])} {f(m(i + 1))}' for i in range(n)) + 'Z'

def sky(level):
    r = random.Random(7)
    bands = ['#071A25', '#092230', '#0B2A38', '#0F3445', '#144152']
    out = ''.join(el('rect', x=0, y=i * 100, width=W, height=101, fill=c) for i, c in enumerate(bands))
    out += ''.join(el('circle', cx=r.randint(20, W - 20), cy=r.randint(15, 400), r=r.choice([1.5, 2, 3]), fill='#FFF6E0', opacity=r.choice([.35, .55, .8])) for _ in range(70))
    out += el('circle', cx=1415, cy=165, r=112, fill='#F3D9A0', opacity=.08) + el('circle', cx=1415, cy=165, r=84, fill='#F3D9A0', opacity=.12)
    out += el('circle', cx=1415, cy=165, r=56, fill='#FFF1C9') + el('circle', cx=1397, cy=150, r=11, fill='#EBD59B') + el('circle', cx=1433, cy=184, r=8, fill='#EBD59B')
    return out
def sea():
    out = el('rect', x=0, y=HOR, width=W, height=H - HOR, fill='#113747')
    for i, (y, c) in enumerate([(545, '#103444'), (640, '#0E2F3F'), (770, '#0C2937'), (930, '#0A2330')]):
        d = f'M0,{y}' + ''.join(f'Q{x + 120},{y + (14 + 5 * i) * (1 if (x // 240 + i) % 2 else -1)} {x + 240},{y}' for x in range(0, W, 240))
        out += path(d + f'V{H}H0Z', fill=c)
    for x, y, rx, ry, *_ , seed in [(i[1], i[2], i[3], i[4], i[6]) for i in ISLES]:   # curvas de nivel, como en una carta
        for k in (1.22, 1.42, 1.66): out += path(blob(x, y + 14, rx, ry, seed, k), fill='none', stroke='#3C7285', stroke_width=2.5, stroke_dasharray='4 9', opacity=round(1.05 - k * .5, 2))
    for i in range(9): out += el('rect', x=1425 - (70 - i * 5) / 2 - (i % 3) * 7, y=512 + i * 15, width=70 - i * 5 + (i % 2) * 16, height=4, rx=2, fill='#FFF1C9', opacity=round(.55 - i * .05, 2))
    return out

def reed(x, y, k):
    return ''.join(path(f'M{x + dx * k},{y}q{b * k},{-34 * k} {b * 1.6 * k},{-h * k}', fill='none', stroke='#48692A', stroke_width=round(5 * k, 1), stroke_linecap='round') +
                   el('rect', x=x + (dx + b * 1.6) * k - 5.5 * k, y=y - (h + 22) * k, width=11 * k, height=28 * k, rx=5.5 * k, fill='#D9A05B', stroke='#48692A', stroke_width=round(2.5 * k, 1)) for dx, b, h in [(-16, -7, 62), (0, 1, 84), (16, 8, 56)])
def coral(x, y, k):
    return path(f'M{x},{y}v{-46 * k}M{x},{y - 18 * k}l{-26 * k},{-22 * k}v{-24 * k}M{x},{y - 34 * k}l{24 * k},{-18 * k}v{-26 * k}M{x - 26 * k},{y - 40 * k}l{-13 * k},{-10 * k}M{x},{y - 44 * k}v{-34 * k}', fill='none', stroke='#8E3526', stroke_width=round(10 * k, 1), stroke_linecap='round', stroke_linejoin='round')
def salt(x, y, k):
    return ''.join(path(f'M{x + a * k},{y}l{w * .5 * k},{-h * k}l{w * .5 * k},{h * k}z', fill='#FFFDF4', stroke='#9F987F', stroke_width=round(4 * k, 1), stroke_linejoin='round') + path(f'M{x + (a + w * .5) * k},{y - h * k}l{w * .5 * k},{h * k}h{-w * .38 * k}z', fill='#CFC8B1') for a, w, h in [(-40, 38, 48), (4, 44, 38), (-18, 46, 76)])
def kelp(x, y, k):
    return ''.join(path(f'M{x + a * k},{y}q{-18 * k},{-18 * k} 0,{-36 * k}t0,{-36 * k}' + (f't0,{-26 * k}' if i == 1 else ''), fill='none', stroke='#0F5145', stroke_width=round(9 * k, 1), stroke_linecap='round') for i, a in enumerate((-22, 2, 26)))
def slate(x, y, k):
    return ''.join(path(f'M{x + (a - w / 2) * k},{y - b * k}l{16 * k},{-15 * k}h{w * k}l{-16 * k},{15 * k}z', fill=c, stroke='#474E72', stroke_width=round(4 * k, 1), stroke_linejoin='round') for a, b, w, c in [(0, 0, 78, '#7A82A8'), (5, 19, 60, '#A3AACB'), (-1, 38, 44, '#7A82A8')])
PLANT = {'REED': reed, 'CORAL': coral, 'SALT': salt, 'KELP': kelp, 'SLATE': slate}
SPOTS = {'A': [(-265, 2, .95), (-60, -48, .85), (150, -44, .8), (285, 14, .9), (-215, 46, .8), (90, 58, .85)], 'B': [(-185, 2, .8), (20, -30, .6), (190, -6, .75), (-110, 34, .7)],
         'C': [(-205, -4, .8), (-15, -32, .65), (195, 0, .85), (10, 40, .75)], 'D': [(-115, 6, .5), (20, -14, .45), (120, 2, .42)], 'E': [(-85, 6, .55), (90, 6, .5), (-20, -10, .42)]}

def emblem(p, x, y, k):
    return path(['M0,-6L6,5H-6Z', 'M-5,-5H5V5H-5Z', 'M0,-7L6,0L0,7L-6,0Z', 'M-6,0H6M0,-6V6'][p], transform=f'translate({x},{y}) scale({k})', fill=INK, stroke=INK, stroke_width=2.5)
def beams(x, y, k, tilt):
    """Dos haces que se desvanecen. Van detrás de las islas para no ensuciarlas."""
    far, w = 760 * k, 88 * k; out = ''
    for d in (-1, 1):
        g, ex, ey = f'h{x:.0f}{d + 1}', x + d * far, y - 70 * k - d * tilt * 60 * k
        out += f'<linearGradient id="{g}" gradientUnits="userSpaceOnUse" x1="{x}" y1="{y}" x2="{ex:.0f}" y2="{ey:.0f}"><stop offset="0" stop-color="{BEAM}" stop-opacity=".75"/><stop offset=".45" stop-color="{BEAM}" stop-opacity=".28"/><stop offset="1" stop-color="{BEAM}" stop-opacity="0"/></linearGradient>'
        out += path(f'M{x},{y - 6 * k:.0f}L{ex:.0f},{ey - w:.0f}V{ey + w:.0f}L{x},{y + 6 * k:.0f}Z', fill=f'url(#{g})')
    return out
def lighthouse(x, y, k, p, lit):
    t = y - 150 * k; c = FAM[p]
    g = path(f'M{x - 34 * k},{y}L{x - 19 * k},{t}H{x + 19 * k}L{x + 34 * k},{y}Z', fill=c) + path(f'M{x + 6 * k},{t}H{x + 19 * k}L{x + 34 * k},{y}H{x + 12 * k}Z', fill=DARK, opacity=.16)
    g += path(f'M{x - 34 * k},{y}L{x - 19 * k},{t}H{x + 19 * k}L{x + 34 * k},{y}Z', fill='none', stroke=DARK, stroke_width=6 * k, stroke_linejoin='round')
    g += el('rect', x=x - 27 * k, y=t - 8 * k, width=54 * k, height=11 * k, rx=4 * k, fill=DARK)
    if lit: g += el('circle', cx=x, cy=t - 25 * k, r=46 * k, fill=BEAM, opacity=.28)
    g += el('rect', x=x - 17 * k, y=t - 42 * k, width=34 * k, height=34 * k, rx=7 * k, fill=BEAM if lit else '#36586A', stroke=DARK, stroke_width=6 * k)
    g += path(f'M{x - 25 * k},{t - 42 * k}Q{x},{t - 74 * k} {x + 25 * k},{t - 42 * k}Z', fill=c, stroke=DARK, stroke_width=6 * k, stroke_linejoin='round')
    return g + emblem(p, x, y - 78 * k, 2.1 * k) + path(f'M{x - 9 * k},{y}v{-20 * k}a{9 * k},{9 * k} 0 0 1 {18 * k},0v{20 * k}Z', fill=BEAM if lit else DARK)
def dome(x, y, k, p):
    return path(f'M{x - 44 * k},{y}v{-10 * k}a{44 * k},{42 * k} 0 0 1 {88 * k},0v{10 * k}Z', fill=FAM[p], stroke=DARK, stroke_width=6 * k, stroke_linejoin='round') + emblem(p, x, y - 34 * k, 1.5 * k) + ''.join(el('rect', x=x + a * k - 6 * k, y=y - 18 * k, width=12 * k, height=12 * k, rx=3 * k, fill=BEAM) for a in (-24, 0, 24))
def bridge(a, b, p, k, sag):
    (x1, y1), (x2, y2) = a, b; n = max(8, int(math.hypot(x2 - x1, y2 - y1) / (26 * k)))
    q = lambda t: (x1 + (x2 - x1) * t, y1 + (y2 - y1) * t + sag * 4 * t * (1 - t))
    pts = [q(i / n) for i in range(n + 1)]; d = 'M' + 'L'.join(f'{x:.1f},{y:.1f}' for x, y in pts)
    out = path(d, fill='none', stroke=DARK, stroke_width=26 * k) + path(d, fill='none', stroke=FAM[p], stroke_width=17 * k, stroke_dasharray=f'{14 * k} {5 * k}')
    for i in [0, *range(3, n - 1, 3), n]:
        x, y = pts[i]; out = path(f'M{x:.1f},{y:.1f}v{34 * k}', stroke=DARK, stroke_width=7 * k, stroke_linecap='round') + out
    return out
def spiral(x, y, k, o):
    d = ''.join(f'{"M" if not i else "L"}{x + (7 + i * 1.75) * k * math.cos(i * .28):.1f},{y + (7 + i * 1.75) * k * .55 * math.sin(i * .28):.1f}' for i in range(58))
    return path(d, fill='none', stroke='#F7FBFF', stroke_width=11 * k, stroke_linecap='round', stroke_linejoin='round', opacity=o)
def bank(x, y, w, h, o, c='#DCE8F2'):
    """Banco de bruma: lomos redondos superpuestos sobre una base plana, de un solo tono."""
    r = random.Random(int(x + y * 3)); n = max(4, int(w / (h * .62))); body = el('rect', x=round(x - w / 2), y=round(y - h * .34), width=round(w), height=round(h * .68), rx=round(h * .34))
    for i in range(1, n):
        t = i / n; q = h * (.3 + .38 * math.sin(math.pi * t)) * r.uniform(.8, 1.12)
        body += el('circle', cx=round(x - w / 2 + w * t), cy=round(y - h * .12 - q * .35), r=round(q))
    return el('g', body, fill=c, opacity=o)

def frame(name):
    lit, inhabited, fog = name == '3-luces', name == '3-luces', {'1-bruma': 2, '2-despeja': 1, '3-luces': 0}[name]
    pos = {i[0]: i for i in ISLES}; at = lambda i, dx, dy: (pos[i][1] + dx, pos[i][2] + dy)
    out = sky(0) + sea()
    if lit:
        for (j, dx, dy, k, p), tilt in zip(LIGHTS, (1, -1, 1, -1)):
            x, y = at(j, dx, dy); out += beams(x, y - 175 * k, k, tilt)
    if inhabited:
        for a, b, p, k, sag in [(at('D', 150, 6), at('E', -140, 6), 3, .5, 14), (at('B', 205, -34), at('D', -120, 22), 1, .75, 22), (at('E', 130, 14), at('C', -190, -42), 2, .75, 22)]: out += bridge(a, b, p, k, sag)
    for i, x, y, rx, ry, res, seed in ISLES:
        if i == 'A' and inhabited: out += bridge(at('B', 235, 26), at('A', -300, -28), 0, 1.05, 30) + bridge(at('A', 300, -30), at('C', -235, 30), 0, 1.05, 30)
        c, d = RES[res]; deep = ry * .5
        out += path(blob(x, y + deep + 10, rx, ry, seed, 1.05), fill='#071A25', opacity=.45) + path(blob(x, y + deep, rx, ry, seed), fill=d) + path(blob(x, y + deep * .45, rx, ry, seed), fill=d)
        out += path(blob(x, y, rx, ry, seed), fill=c) + path(blob(x, y, rx, ry, seed + .4, .78), fill='none', stroke=d, stroke_width=3, opacity=.6) + path(blob(x, y, rx, ry, seed + .8, .5), fill='none', stroke=d, stroke_width=3, opacity=.45)
        items = [(y + dy, PLANT[res](x + dx, y + dy, k)) for dx, dy, k in SPOTS[i]]
        items += [(y + dy, lighthouse(x + dx, y + dy, k, p, lit)) for j, dx, dy, k, p in LIGHTS if j == i]
        if inhabited: items += [(y + dy, dome(x + dx, y + dy, k, p)) for j, dx, dy, k, p in DOMES if j == i]
        out += ''.join(s for _, s in sorted(items, key=lambda q: q[0]))
        if fog == 2:
            out += bank(x, y + ry * .1, rx * 2.7, ry * 1.5, .93, '#A9BFCC') + bank(x - rx * .25, y + ry * .75, rx * 2.9, ry * 1.35, .95, '#C3D4DF') + bank(x + rx * .2, y + ry * 1.35, rx * 3, ry * 1.2, .96)
            out += spiral(x - rx * .35, y + ry * .55, rx / 260, .95)
        if fog == 1: out += bank(x + rx * .75, y + ry * 1.2, rx * .9, ry * .5, .55)
    if fog == 2: out += bank(200, 1060, 1100, 130, .97) + bank(1720, 1070, 1100, 140, .97) + spiral(1690, 1020, 1.2, .95) + spiral(240, 1025, 1.0, .95)
    if fog == 1: out += bank(60, 640, 520, 80, .7) + spiral(110, 615, .7, .8) + bank(1880, 640, 520, 86, .7) + spiral(1815, 612, .7, .8) + bank(120, 1070, 640, 100, .75) + bank(1840, 1072, 620, 104, .75) + spiral(1790, 1035, .95, .85)
    if fog == 0: out += bank(40, 650, 300, 46, .4) + bank(1890, 650, 300, 46, .4) + bank(1860, 1074, 380, 54, .45)
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}">{out}</svg>'

def mist(chrome):
    """Textura de bruma que empalma consigo misma a lo ancho (web-client/bruma.png). Necesita ffmpeg."""
    w, h = 1600, 640
    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" style="display:block"><defs>
<filter id="f" filterUnits="userSpaceOnUse" x="0" y="0" width="{w}" height="{h}" color-interpolation-filters="sRGB"><feTurbulence type="fractalNoise" baseFrequency=".0025 .0075" numOctaves="5" seed="11" stitchTiles="stitch"/><feColorMatrix values="0 0 0 0 .86  0 0 0 0 .91  0 0 0 0 .95  3.4 0 0 0 -1.35"/></filter>
<linearGradient id="g" x2="0" y2="1"><stop offset="0" stop-color="#000"/><stop offset=".45" stop-color="#fff"/><stop offset=".6" stop-color="#fff"/><stop offset="1" stop-color="#000"/></linearGradient><mask id="m"><rect width="{w}" height="{h}" fill="url(#g)"/></mask></defs>
<g mask="url(#m)"><rect width="{w}" height="{h}" filter="url(#f)"/></g></svg>'''
    with tempfile.TemporaryDirectory() as t:
        page = pathlib.Path(t) / 'p.html'; page.write_text(f'<body style="margin:0;overflow:hidden;background:transparent">{svg}')
        subprocess.run([chrome, '--headless=new', f'--user-data-dir={t}/c', '--no-first-run', '--hide-scrollbars', '--default-background-color=00000000', f'--window-size={w},{h}', f'--screenshot={t}/b.png', page.as_uri()], check=True, capture_output=True, timeout=60)
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', f'{t}/b.png', '-vf', 'scale=800:-1', OUT.parents[2] / 'web-client/bruma.png'], check=True)

def main():
    OUT.mkdir(parents=True, exist_ok=True)
    chrome = os.environ.get('CHROME', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome')
    def shot(n):
        svg = OUT / f'{n}.svg'; svg.write_text(frame(n))
        with tempfile.TemporaryDirectory() as t:
            page = pathlib.Path(t) / 'p.html'; page.write_text(f'<body style="margin:0;overflow:hidden">{svg.read_text()}')
            subprocess.run([chrome, '--headless=new', f'--user-data-dir={t}/c', '--no-first-run', '--hide-scrollbars', f'--window-size={W},{H}', f'--screenshot={OUT / (n + ".png")}', page.as_uri()], check=True, capture_output=True, timeout=60)
    for n in ('1-bruma', '2-despeja', '3-luces'): shot(n)
    mist(chrome)
if __name__ == '__main__': main()
