"""v608 (Mike): seasonal launcher icons - the three theme logos (III / VC / SA) with holiday accents, for 15 holidays.
Each icon is an adaptive icon: a holiday background (shared by the three logos) + the logo with its accents in front.
Usage: python3 scripts/holiday_icons.py [preview.png]   (run from android-app/; needs Pillow)
Writes res/mipmap-xxxhdpi/ic_hol_<holiday>_bg.png, ic_hol_<theme>_<holiday>_fg.png, res/mipmap-anydpi-v26/ic_hol_<theme>_<holiday>.xml
and the activity-aliases in AndroidManifest.xml between the HOLIDAY-ICONS markers. Holiday ids must match IconSwitch.HOLIDAYS."""
import math, os, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
res = os.path.join(root, 'android', 'app', 'src', 'main', 'res')
S = 1728            # drawing size (4x the 432 px xxxhdpi adaptive layer)
OUT = 432
THEMES = ('iii', 'vc', 'sa')
HOLIDAYS = ('newyear', 'valentine', 'stpatrick', 'easter', 'cinco', 'starwars', 'mother', 'memorial', 'flag', 'father',
            'july4', 'halloween', 'veterans', 'thanksgiving', 'christmas')
LOGO_W, LOGO_CY = .45, .575   # logo width (share of the layer) and centre height; leaves room above for hats

def P(v): return int(round(v * S))
def layer(): return Image.new('RGBA', (S, S), (0, 0, 0, 0))

def item(dst, w, h, draw, cx, cy, ang=0):
    """Draws into a w x h (layer units) box with draw(d, im, W, H), rotates it by ang degrees and centres it at cx, cy."""
    W, H = P(w), P(h)
    im = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    draw(ImageDraw.Draw(im), im, W, H)
    if ang: im = im.rotate(ang, resample=Image.BICUBIC, expand=True)
    dst.alpha_composite(im, (P(cx) - im.width // 2, P(cy) - im.height // 2))

def masked(im, mask_fn, paint_fn):
    """Paints paint_fn only inside the shape drawn by mask_fn (both get d, W, H)."""
    W, H = im.size
    m = Image.new('L', (W, H), 0); mask_fn(ImageDraw.Draw(m), W, H)
    p = Image.new('RGBA', (W, H), (0, 0, 0, 0)); paint_fn(ImageDraw.Draw(p), W, H)
    a = ImageChops.multiply(p.getchannel('A'), m); p.putalpha(a); im.alpha_composite(p)

def outline(lay, px):
    """Dark edge round everything on the layer, so the accents read on top of the white letters."""
    a = lay.getchannel('A').resize((S // 4, S // 4), Image.BILINEAR).filter(ImageFilter.MaxFilter(2 * max(1, px // 4) + 1))
    a = a.resize((S, S), Image.BILINEAR).point(lambda v: 255 if v > 60 else v * 4)
    o = Image.new('RGBA', (S, S), (8, 6, 10, 255)); o.putalpha(a)
    o.alpha_composite(lay); return o

def heart_pts(cx, cy, s, rot=0):
    pts = []
    for i in range(72):
        t = i / 72 * 2 * math.pi
        x = 16 * math.sin(t) ** 3; y = -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))
        x, y = x / 32 * s, y / 32 * s
        c, sn = math.cos(rot), math.sin(rot)
        pts.append((cx + x * c - y * sn, cy + x * sn + y * c))
    return pts

def star_pts(cx, cy, R, r, n=5, rot=-math.pi / 2):
    return [(cx + (R if i % 2 == 0 else r) * math.cos(rot + i * math.pi / n), cy + (R if i % 2 == 0 else r) * math.sin(rot + i * math.pi / n)) for i in range(2 * n)]

def blur(lay, rad):
    s = lay.resize((S // 4, S // 4), Image.BILINEAR).filter(ImageFilter.GaussianBlur(rad / 4))
    return s.resize((S, S), Image.BILINEAR)

# ---------------------------------------------------------------- backgrounds
def bg_base(c1, c2):
    """Radial gradient, lighter in the middle (drawn small, scaled up)."""
    n = 216; im = Image.new('RGB', (n, n))
    px = im.load()
    for y in range(n):
        for x in range(n):
            t = min(1, math.hypot(x - n / 2, y - n / 2) / (n * .62))
            px[x, y] = tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3))
    return im.resize((S, S), Image.BICUBIC).convert('RGBA')

def scatter(seed, n, fn, keep_mid=False):
    rnd = random.Random(seed); lay = layer(); d = ImageDraw.Draw(lay)
    for _ in range(n):
        x, y = rnd.random(), rnd.random()
        if keep_mid and abs(x - .5) < .2 and abs(y - .5) < .2: continue
        fn(d, x, y, rnd)
    return lay

def firework(d, cx, cy, R, col, rays=14, dots=True):
    for i in range(rays):
        a = i / rays * 2 * math.pi
        for k in range(4):
            t = .35 + k * .2
            x, y = cx + math.cos(a) * R * t, cy + math.sin(a) * R * t
            r = R * (.035 + .015 * k)
            d.ellipse((P(x - r), P(y - r), P(x + r), P(y + r)), fill=col)
    if dots: d.ellipse((P(cx - R * .06), P(cy - R * .06), P(cx + R * .06), P(cy + R * .06)), fill=(255, 250, 230, 255))

def snowflake(d, cx, cy, R, col):
    w = max(2, P(R * .12))
    for i in range(6):
        a = i * math.pi / 3
        x, y = cx + math.cos(a) * R, cy + math.sin(a) * R
        d.line((P(cx), P(cy), P(x), P(y)), fill=col, width=w)
        for f in (.55,):
            bx, by = cx + math.cos(a) * R * f, cy + math.sin(a) * R * f
            for s in (-1, 1):
                d.line((P(bx), P(by), P(bx + math.cos(a + s * .8) * R * .35), P(by + math.sin(a + s * .8) * R * .35)), fill=col, width=w)

MAPLE = [(0, -1), (.12, -.62), (.3, -.72), (.24, -.3), (.62, -.6), (.56, -.42), (.92, -.38), (.72, -.14), (.86, -.02), (.4, .12),
         (.5, .34), (.06, .3), (.04, .7), (-.04, .7), (-.06, .3), (-.5, .34), (-.4, .12), (-.86, -.02), (-.72, -.14), (-.92, -.38),
         (-.56, -.42), (-.62, -.6), (-.24, -.3), (-.3, -.72), (-.12, -.62)]
def maple_pts(cx, cy, R, rot):
    c, s = math.cos(rot), math.sin(rot)
    return [(cx + (x * c - y * s) * R, cy + (x * s + y * c) * R) for x, y in MAPLE]

def leaf(d, cx, cy, R, col, rot):
    d.polygon([(P(x), P(y)) for x, y in maple_pts(cx, cy, R, rot)], fill=col)
    d.line((P(cx), P(cy), P(cx + math.cos(rot + math.pi) * R * 1.1), P(cy + math.sin(rot + math.pi) * R * 1.1)), fill=col, width=max(2, P(R * .12)))

def shamrock(d, cx, cy, s, col, rot=0, stem=True):
    for k in range(3):
        a = rot + k * 2 * math.pi / 3 - math.pi / 2
        hx, hy = cx + math.cos(a) * s * .3, cy + math.sin(a) * s * .3
        d.polygon([(P(x), P(y)) for x, y in heart_pts(hx, hy, s * .62, a - math.pi / 2 + math.pi)], fill=col)
    if stem:
        d.line((P(cx), P(cy), P(cx + s * .12), P(cy + s * .7)), fill=col, width=max(3, P(s * .09)))

def bat(d, cx, cy, s, col):
    pts = [(-1, 0), (-.7, -.25), (-.45, -.1), (-.2, -.3), (-.08, -.15), (-.06, -.32), (0, -.2), (.06, -.32), (.08, -.15), (.2, -.3),
           (.45, -.1), (.7, -.25), (1, 0), (.75, .05), (.6, .22), (.45, .1), (.3, .28), (.15, .12), (0, .3), (-.15, .12),
           (-.3, .28), (-.45, .1), (-.6, .22), (-.75, .05)]
    d.polygon([(P(cx + x * s), P(cy + y * s)) for x, y in pts], fill=col)

def bg_for(h):
    if h == 'newyear':
        b = bg_base((40, 30, 80), (6, 4, 20))
        cols = [(255, 210, 80, 255), (230, 230, 240, 255), (255, 120, 200, 255), (110, 200, 255, 255)]
        def conf(d, x, y, r):
            c = r.choice(cols); w, l, a = .008, .022, r.random() * math.pi
            pts = [(x + math.cos(a) * l - math.sin(a) * w, y + math.sin(a) * l + math.cos(a) * w), (x - math.cos(a) * l - math.sin(a) * w, y - math.sin(a) * l + math.cos(a) * w),
                   (x - math.cos(a) * l + math.sin(a) * w, y - math.sin(a) * l - math.cos(a) * w), (x + math.cos(a) * l + math.sin(a) * w, y + math.sin(a) * l - math.cos(a) * w)]
            d.polygon([(P(u), P(v)) for u, v in pts], fill=c)
        b.alpha_composite(scatter(1, 90, conf))
        d = ImageDraw.Draw(b); firework(d, .2, .22, .14, (255, 215, 90, 255)); firework(d, .82, .78, .13, (120, 210, 255, 255))
        return b
    if h == 'valentine':
        b = bg_base((150, 20, 60), (40, 0, 18))
        b.alpha_composite(scatter(2, 40, lambda d, x, y, r: d.polygon([(P(u), P(v)) for u, v in heart_pts(x, y, .05 + r.random() * .05, (r.random() - .5) * .8)],
                                                                    fill=(255, 110, 160, 70 + r.randrange(60)))))
        return b
    if h == 'stpatrick':
        b = bg_base((20, 120, 50), (2, 35, 12))
        b.alpha_composite(scatter(3, 30, lambda d, x, y, r: shamrock(d, x, y, .07 + r.random() * .04, (90, 220, 120, 70 + r.randrange(50)), r.random() * 6, False)))
        return b
    if h == 'easter':
        b = bg_base((120, 80, 170), (40, 20, 70))
        def dot(d, x, y, r):
            c = r.choice([(255, 200, 230), (200, 240, 200), (255, 240, 170), (190, 220, 255)]); s = .012 + r.random() * .015
            d.ellipse((P(x - s), P(y - s * 1.25), P(x + s), P(y + s * 1.25)), fill=c + (110,))
        b.alpha_composite(scatter(4, 70, dot))
        return b
    if h == 'cinco':
        b = bg_base((30, 110, 100), (6, 30, 30))
        d = ImageDraw.Draw(b); cols = [(240, 60, 90), (255, 190, 40), (60, 200, 120), (60, 150, 240), (230, 90, 220), (255, 120, 40)]
        for row, (y0, sag, off) in enumerate(((.15, .04, 0), (.73, -.03, 3))):
            n = 7
            for i in range(n):
                x0 = .02 + i * .96 / n; x1 = x0 + .96 / n * .9; t = (i + .5) / n
                yy = y0 + sag * (1 - (2 * t - 1) ** 2)
                c = cols[(i + off) % len(cols)]
                hgt = .1
                pts = [(x0, yy), (x1, yy), (x1, yy + hgt)]
                for k in range(6, -1, -1): pts.append((x0 + (x1 - x0) * k / 6, yy + hgt + (.012 if k % 2 else 0)))
                d.polygon([(P(u), P(v)) for u, v in pts], fill=c + (255,))
                for k in range(3):
                    cx = x0 + (x1 - x0) * (k + .5) / 3; cy = yy + hgt * .5
                    d.polygon([(P(u), P(v)) for u, v in star_pts(cx, cy, .014, .006, 4)], fill=(6, 30, 30, 255))
            d.line([(P(.0), P(y0)), (P(1), P(y0))], fill=(240, 240, 240, 200), width=P(.004))
        return b
    if h == 'starwars':
        b = bg_base((20, 25, 55), (0, 0, 6))
        b.alpha_composite(scatter(5, 160, lambda d, x, y, r: d.ellipse((P(x - .002), P(y - .002), P(x + .002 + r.random() * .003), P(y + .002 + r.random() * .003)),
                                                                     fill=(255, 255, 255, 120 + r.randrange(135)))))
        return b
    if h in ('flag', 'july4', 'memorial', 'veterans'):
        b = bg_base((30, 40, 100) if h != 'memorial' else (40, 40, 70), (4, 6, 24))
        d = ImageDraw.Draw(b)
        if h == 'july4':
            for cx, cy, R, c in ((.2, .2, .15, (240, 60, 60, 255)), (.82, .25, .13, (240, 240, 255, 255)), (.18, .82, .12, (90, 150, 255, 255)), (.84, .84, .14, (240, 60, 60, 255))):
                firework(d, cx, cy, R, c)
        else:
            b.alpha_composite(scatter(6 if h == 'flag' else 7, 34, lambda d, x, y, r: d.polygon([(P(u), P(v)) for u, v in star_pts(x, y, .025, .011)],
                                                                                            fill=(255, 255, 255, 50 + r.randrange(60))), True))
        return b
    if h == 'mother':
        b = bg_base((170, 70, 120), (50, 10, 40))
        def petal(d, x, y, r):
            c = r.choice([(255, 190, 220), (255, 240, 250), (250, 150, 190)]); s = .018 + r.random() * .012
            for k in range(5):
                a = k * 2 * math.pi / 5; px, py = x + math.cos(a) * s, y + math.sin(a) * s
                d.ellipse((P(px - s * .7), P(py - s * .7), P(px + s * .7), P(py + s * .7)), fill=c + (90,))
        b.alpha_composite(scatter(8, 30, petal))
        return b
    if h == 'father':
        b = bg_base((40, 80, 130), (6, 16, 34))
        st = layer(); d = ImageDraw.Draw(st)
        for i in range(-6, 14):   # tie-style diagonal stripes
            x = i * .1
            d.polygon([(P(x), 0), (P(x + .025), 0), (P(x + .025 - .6), S), (P(x - .6), S)], fill=(120, 170, 230, 34))
        b.alpha_composite(st)
        return b
    if h == 'halloween':
        b = bg_base((90, 40, 110), (12, 4, 20))
        d = ImageDraw.Draw(b)
        d.ellipse((P(.66), P(.06), P(.92), P(.32)), fill=(255, 230, 160, 255))
        for cx, cy, s in ((.18, .2, .09), (.3, .1, .06), (.12, .86, .07), (.86, .62, .06)):
            bat(d, cx, cy, s, (10, 4, 14, 255))
        return b
    if h == 'thanksgiving':
        b = bg_base((130, 70, 30), (34, 14, 4))
        b.alpha_composite(scatter(9, 30, lambda d, x, y, r: leaf(d, x, y, .035 + r.random() * .03, r.choice([(230, 120, 30), (200, 60, 20), (240, 180, 50), (160, 80, 30)]) + (120,),
                                                                r.random() * 6), True))
        return b
    if h == 'christmas':
        b = bg_base((160, 25, 35), (40, 4, 8))
        b.alpha_composite(scatter(10, 34, lambda d, x, y, r: snowflake(d, x, y, .02 + r.random() * .025, (255, 255, 255, 90 + r.randrange(90)))))
        return b
    raise KeyError(h)

# ---------------------------------------------------------------- accents (back = behind the logo, front = over it)
def santa_hat(d, im, W, H):
    # body: from the band (left .1 - right .9 at y .74) up to a tip that flops down to the right
    body = [(W * .1, H * .76)]
    for k in range(13):   # left edge curving up and over
        t = k / 12; body.append((W * (.1 + .45 * t + .22 * t * t), H * (.76 - .7 * math.sin(t * math.pi * .62))))
    tipx, tipy = W * .86, H * .36
    body.append((tipx, tipy))
    for k in range(13):   # right edge back down to the band
        t = k / 12; body.append((tipx + (W * .9 - tipx) * t - W * .1 * math.sin(t * math.pi), tipy - H * .14 * math.sin(t * math.pi) * (1 - t) + (H * .76 - tipy) * t * t))
    d.polygon(body, fill=(210, 25, 35))
    d.polygon([(W * .5, H * .76), (W * .66, H * .2), (tipx, tipy), (W * .9, H * .76)], fill=(175, 12, 25))
    d.rounded_rectangle((0, H * .66, W, H * .94), radius=H * .13, fill=(250, 250, 250))
    r = W * .1; d.ellipse((tipx - r, tipy - r * .4, tipx + r * 1.0, tipy + r * 1.6), fill=(250, 250, 250))

def holly(d, im, W, H):
    def hleaf(cx, cy, L, a):
        pts = []
        for i in range(9):
            t = i / 8; x = (t - .5) * L; bump = (.2 if i % 2 else .32) * L * math.sin(math.pi * t) + .02 * L
            pts.append((x, -bump))
        for i in range(8, -1, -1):
            t = i / 8; x = (t - .5) * L; bump = (.2 if i % 2 else .32) * L * math.sin(math.pi * t) + .02 * L
            pts.append((x, bump))
        c, s = math.cos(a), math.sin(a)
        d.polygon([(cx + x * c - y * s, cy + x * s + y * c) for x, y in pts], fill=(30, 140, 50))
        d.line((cx - L * .45 * c, cy - L * .45 * s, cx + L * .45 * c, cy + L * .45 * s), fill=(20, 90, 35), width=max(2, int(W * .02)))
    hleaf(W * .3, H * .55, W * .55, math.radians(200)); hleaf(W * .7, H * .55, W * .55, math.radians(-20))
    for x, y in ((.44, .44), (.56, .44), (.5, .56)):
        r = W * .1; d.ellipse((W * x - r, H * y - r, W * x + r, H * y + r), fill=(220, 20, 30))
        d.ellipse((W * x - r * .45, H * y - r * .6, W * x - r * .05, H * y - r * .2), fill=(255, 140, 140))

def party_hat(d, im, W, H):
    tri = lambda dd, w, h: dd.polygon([(w * .5, h * .14), (w * .9, h * .95), (w * .1, h * .95)], fill=255)
    def stripes(dd, w, h):
        dd.rectangle((0, 0, w, h), fill=(250, 200, 40, 255))
        for k in range(-4, 8): dd.polygon([(w * k * .22, h), (w * (k * .22 + .1), h), (w * (k * .22 + .6), 0), (w * (k * .22 + .5), 0)], fill=(60, 120, 240, 255))
    masked(im, tri, stripes)
    d.rounded_rectangle((W * .08, H * .88, W * .92, H * 1), radius=H * .04, fill=(250, 250, 250))
    r = W * .1; d.ellipse((W * .5 - r, H * .14 - r * 1.1, W * .5 + r, H * .14 + r * .9), fill=(255, 80, 160))

def top_hat(col, band, buckle=False, stars=False):
    def f(d, im, W, H):
        d.rectangle((W * .22, H * .1, W * .78, H * .82), fill=col)
        if stars:   # Uncle-Sam style: red and white stripes, blue band with stars
            for k in range(6): d.rectangle((W * (.22 + k * .56 / 6), H * .1, W * (.22 + (k + .5) * .56 / 6), H * .62), fill=(250, 250, 250))
        d.ellipse((W * .22, H * .03, W * .78, H * .17), fill=col if not stars else (230, 40, 50))
        d.rectangle((W * .22, H * .6, W * .78, H * .8), fill=band)
        if stars:
            for k in range(3): d.polygon(star_pts(W * (.32 + k * .18), H * .7, W * .06, W * .025), fill=(255, 255, 255))
        if buckle:
            d.rectangle((W * .42, H * .58, W * .58, H * .82), fill=(240, 200, 60)); d.rectangle((W * .46, H * .63, W * .54, H * .77), fill=band)
        d.ellipse((0, H * .76, W, H * .98), fill=col if not stars else (40, 60, 160))
    return f

def witch_hat(d, im, W, H):
    d.ellipse((0, H * .72, W, H * .98), fill=(40, 20, 60))
    d.polygon([(W * .2, H * .85), (W * .8, H * .85), (W * .62, H * .35), (W * .9, H * .05), (W * .48, H * .3)], fill=(55, 30, 80))
    d.polygon([(W * .2, H * .78), (W * .8, H * .78), (W * .77, H * .66), (W * .24, H * .66)], fill=(255, 140, 30))

def pilgrim_hat(d, im, W, H):
    d.polygon([(W * .25, H * .82), (W * .75, H * .82), (W * .68, H * .1), (W * .32, H * .1)], fill=(35, 30, 30))
    d.ellipse((W * .32, H * .04, W * .68, H * .16), fill=(50, 44, 44))
    d.polygon([(W * .26, H * .76), (W * .74, H * .76), (W * .72, H * .58), (W * .28, H * .58)], fill=(120, 80, 40))
    d.rectangle((W * .41, H * .55, W * .59, H * .79), fill=(240, 200, 70)); d.rectangle((W * .45, H * .6, W * .55, H * .74), fill=(120, 80, 40))
    d.ellipse((0, H * .76, W, H * .98), fill=(35, 30, 30))

def bunny_ears(d, im, W, H):
    for cx, a in ((.34, -12), (.66, 12)):
        e = Image.new('RGBA', (int(W * .3), int(H)), (0, 0, 0, 0)); ed = ImageDraw.Draw(e)
        ed.ellipse((0, 0, e.width, e.height), fill=(250, 250, 250))
        ed.ellipse((e.width * .28, e.height * .12, e.width * .72, e.height * .85), fill=(255, 170, 200))
        e = e.rotate(-a, resample=Image.BICUBIC, expand=True)
        im.alpha_composite(e, (int(W * cx - e.width / 2), int(H * .5 - e.height / 2)))

def eggs(d, im, W, H):
    def egg(x0, y0, x1, y1, base, stripe, pat):
        def m(dd, w, h):
            pts = [(x0 + (x1 - x0) * (.5 + .5 * math.sin(t)), y0 + (y1 - y0) * (.5 - .5 * math.cos(t)) + (y1 - y0) * .06 * math.sin(t) ** 2 * (1 if math.cos(t) < 0 else -1))
                   for t in [i / 60 * 2 * math.pi for i in range(60)]]
            dd.polygon(pts, fill=255)
        def p(dd, w, h):
            dd.rectangle((x0, y0, x1, y1), fill=base + (255,))
            yy = y0 + (y1 - y0) * .32; n = 8
            if pat == 'zig':
                pts = [(x0 + (x1 - x0) * k / n, yy + (.05 if k % 2 else -.05) * (y1 - y0)) for k in range(n + 1)]
                dd.line(pts, fill=stripe + (255,), width=int((y1 - y0) * .07))
                dd.line([(x, y + (y1 - y0) * .34) for x, y in pts], fill=stripe + (255,), width=int((y1 - y0) * .07))
            else:
                for k in range(3):
                    for j in range(4):
                        cx = x0 + (x1 - x0) * (j + .5 + (k % 2) * .5) / 4; cy = y0 + (y1 - y0) * (.3 + k * .2); r = (x1 - x0) * .06
                        dd.ellipse((cx - r, cy - r, cx + r, cy + r), fill=stripe + (255,))
                dd.rectangle((x0, y0 + (y1 - y0) * .76, x1, y0 + (y1 - y0) * .82), fill=stripe + (255,))
        masked(im, m, p)
    egg(W * .02, H * .2, W * .5, H * .98, (120, 200, 255), (255, 240, 120), 'zig')
    egg(W * .46, H * .02, W * .98, H * .86, (255, 160, 200), (130, 90, 220), 'dot')

def big_heart(d, im, W, H):
    d.polygon(heart_pts(W * .5, H * .52, W * .95), fill=(230, 30, 70))
    d.polygon(heart_pts(W * .38, H * .36, W * .22), fill=(255, 120, 150))
def small_hearts(d, im, W, H):
    d.polygon(heart_pts(W * .3, H * .35, W * .5, -.3), fill=(255, 90, 140))
    d.polygon(heart_pts(W * .72, H * .7, W * .38, .3), fill=(255, 170, 200))

def shamrock_big(d, im, W, H):
    for k in range(3):
        a = k * 2 * math.pi / 3 - math.pi / 2
        hx, hy = W * .5 + math.cos(a) * W * .17, H * .42 + math.sin(a) * W * .17
        d.polygon(heart_pts(hx, hy, W * .42, a + math.pi / 2), fill=(40, 180, 70))
    d.line((W * .5, H * .45, W * .62, H * .98), fill=(30, 140, 55), width=int(W * .07))

def coins(d, im, W, H):
    for x, y in ((.3, .62), (.58, .7), (.44, .42), (.72, .44)):
        r = W * .17; d.ellipse((W * x - r, H * y - r * .8, W * x + r, H * y + r * .8), fill=(250, 200, 40))
        d.ellipse((W * x - r * .7, H * y - r * .55, W * x + r * .7, H * y + r * .55), outline=(200, 140, 20), width=int(W * .025))

def maracas(d, im, W, H):
    for cx, a, c1, c2 in ((.38, 20, (240, 60, 90), (255, 200, 40)), (.62, -20, (60, 180, 120), (60, 150, 240))):
        m = Image.new('RGBA', (int(W * .4), int(H)), (0, 0, 0, 0)); md = ImageDraw.Draw(m); w, h = m.size
        md.rounded_rectangle((w * .42, h * .45, w * .58, h * .98), radius=w * .08, fill=(190, 130, 60))
        md.ellipse((w * .02, h * .02, w * .98, h * .58), fill=c1)
        for k in range(3): md.arc((w * .02, h * (.08 + k * .12), w * .98, h * (.4 + k * .12)), 20, 160, fill=c2, width=int(w * .07))
        m = m.rotate(a, resample=Image.BICUBIC, expand=True)
        im.alpha_composite(m, (int(W * cx - m.width / 2), int(H * .5 - m.height / 2)))

def laser_swords(lay):
    """Two glowing laser swords crossed behind the logo (drawn straight onto the back layer, glow blurred)."""
    for (x0, y0, x1, y1), col in (((.2, .86, .78, .1), (70, 150, 255)), ((.8, .86, .22, .1), (255, 50, 50))):
        g = layer(); gd = ImageDraw.Draw(g)
        gd.line((P(x0 + (x1 - x0) * .16), P(y0 + (y1 - y0) * .16), P(x1), P(y1)), fill=col + (255,), width=P(.05))
        lay.alpha_composite(blur(g, P(.03))); lay.alpha_composite(blur(g, P(.012)))
        c = layer(); cd = ImageDraw.Draw(c)
        cd.line((P(x0 + (x1 - x0) * .16), P(y0 + (y1 - y0) * .16), P(x1), P(y1)), fill=(255, 255, 255, 255), width=P(.016))
        cd.line((P(x0), P(y0), P(x0 + (x1 - x0) * .16), P(y0 + (y1 - y0) * .16)), fill=(170, 170, 180, 255), width=P(.034))
        cd.line((P(x0 + (x1 - x0) * .14), P(y0 + (y1 - y0) * .14), P(x0 + (x1 - x0) * .165), P(y0 + (y1 - y0) * .165)), fill=(60, 60, 70, 255), width=P(.05))
        lay.alpha_composite(c)

def us_flag(d, im, W, H):
    fw, fh = int(W * .82), int(H * .55)
    f = Image.new('RGBA', (fw, fh), (0, 0, 0, 0)); fd = ImageDraw.Draw(f)
    for k in range(13): fd.rectangle((0, fh * k / 13, fw, fh * (k + 1) / 13), fill=(200, 30, 45) if k % 2 == 0 else (250, 250, 250))
    fd.rectangle((0, 0, fw * .42, fh * 7 / 13), fill=(40, 55, 130))
    for r in range(4):
        for c in range(5):
            fd.polygon(star_pts(fw * .42 * (c + .5 + (r % 2) * .0) / 5, fh * 7 / 13 * (r + .5) / 4, fw * .028, fw * .012), fill=(255, 255, 255))
    wv = Image.new('RGBA', (fw, int(fh * 1.2)), (0, 0, 0, 0))
    for x in range(fw):   # wave: shift each column
        dy = int(fh * .08 * math.sin(x / fw * 2 * math.pi * 1.1) + fh * .1)
        wv.paste(f.crop((x, 0, x + 1, fh)), (x, dy))
    shade = Image.new('RGBA', wv.size, (0, 0, 0, 0)); sd = ImageDraw.Draw(shade)
    for x in range(fw):
        k = math.cos(x / fw * 2 * math.pi * 1.1); sd.line((x, 0, x, wv.height), fill=(0, 0, 0, int(max(0, k) * 60)))
    shade.putalpha(ImageChops.multiply(shade.getchannel('A'), wv.getchannel('A'))); wv.alpha_composite(shade)
    d.rounded_rectangle((W * .04, H * .02, W * .1, H * .98), radius=W * .02, fill=(200, 170, 90))
    d.ellipse((W * .02, 0, W * .12, H * .08), fill=(240, 210, 90))
    im.alpha_composite(wv, (int(W * .1), int(H * .05)))

def tulips(d, im, W, H):
    for (x, y, a, c) in ((.3, .3, -15, (240, 80, 140)), (.55, .2, 5, (255, 180, 210)), (.75, .38, 20, (230, 40, 90))):
        d.line((W * x, H * y + W * .1, W * .52, H * .95), fill=(40, 150, 60), width=int(W * .045))
    d.polygon([(W * .38, H * .95), (W * .5, H * .55), (W * .3, H * .62)], fill=(60, 180, 80))
    d.polygon([(W * .62, H * .95), (W * .56, H * .55), (W * .78, H * .65)], fill=(60, 180, 80))
    for (x, y, a, c) in ((.3, .3, -15, (240, 80, 140)), (.55, .2, 5, (255, 180, 210)), (.75, .38, 20, (230, 40, 90))):
        f = Image.new('RGBA', (int(W * .3), int(H * .3)), (0, 0, 0, 0)); fd = ImageDraw.Draw(f); w, h = f.size
        fd.ellipse((w * .1, h * .25, w * .9, h * .95), fill=c)
        fd.polygon([(w * .1, h * .6), (w * .18, 0), (w * .38, h * .4), (w * .5, h * .02), (w * .62, h * .4), (w * .82, 0), (w * .9, h * .6)], fill=c)
        fd.ellipse((w * .3, h * .4, w * .5, h * .8), fill=tuple(min(255, v + 40) for v in c))
        f = f.rotate(-a, resample=Image.BICUBIC, expand=True)
        im.alpha_composite(f, (int(W * x - f.width / 2), int(H * y - f.height / 2)))
    d.polygon([(W * .36, H * .78), (W * .68, H * .78), (W * .6, H * .88), (W * .44, H * .88)], fill=(250, 220, 240))

def necktie(d, im, W, H):
    shape = lambda dd, w, h: (dd.polygon([(w * .3, 0), (w * .7, 0), (w * .62, h * .16), (w * .38, h * .16)], fill=255),
                              dd.polygon([(w * .4, h * .17), (w * .6, h * .17), (w * .82, h * .82), (w * .5, h), (w * .18, h * .82)], fill=255))
    def paint(dd, w, h):
        dd.rectangle((0, 0, w, h), fill=(40, 90, 200, 255))
        for k in range(-6, 10): dd.polygon([(0, h * k * .12), (w, h * (k * .12 - .25)), (w, h * (k * .12 - .2)), (0, h * (k * .12 + .05))], fill=(240, 200, 60, 255))
    masked(im, shape, paint)

def stache(d, im, W, H):
    pts = []
    for i in range(41):
        t = i / 40; x = W * t; y = H * (.35 + .25 * math.sin(math.pi * t) ** .6 * 0 + .1 * math.cos(2 * math.pi * t))
        pts.append((x, y - H * .25 * math.sin(math.pi * t)))
    for i in range(40, -1, -1):
        t = i / 40; x = W * t; y = H * (.55 + .35 * math.sin(math.pi * t)) - H * .4 * abs(math.sin(2 * math.pi * t)) * .0
        pts.append((x, y - H * (.3 if abs(t - .5) < .04 else 0)))
    d.polygon(pts, fill=(70, 45, 25))

def medal(d, im, W, H):
    d.polygon([(W * .2, 0), (W * .8, 0), (W * .66, H * .5), (W * .34, H * .5)], fill=(250, 250, 250))
    d.polygon([(W * .2, 0), (W * .36, 0), (W * .44, H * .5), (W * .34, H * .5)], fill=(200, 30, 45))
    d.polygon([(W * .64, 0), (W * .8, 0), (W * .66, H * .5), (W * .56, H * .5)], fill=(200, 30, 45))
    d.polygon([(W * .44, 0), (W * .56, 0), (W * .53, H * .5), (W * .47, H * .5)], fill=(40, 55, 130))
    r = W * .34; d.ellipse((W * .5 - r, H * .64 - r, W * .5 + r, H * .64 + r), fill=(230, 180, 50))
    d.polygon(star_pts(W * .5, H * .65, r * .8, r * .34), fill=(255, 225, 110))

def poppies(d, im, W, H):
    d.line((W * .3, H * .5, W * .45, H * .98), fill=(40, 130, 50), width=int(W * .045))
    d.line((W * .7, H * .4, W * .55, H * .98), fill=(40, 130, 50), width=int(W * .045))
    for cx, cy, R in ((.3, .42, .26), (.7, .32, .28)):
        for k in range(4):
            a = k * math.pi / 2 + .4; px, py = W * cx + math.cos(a) * W * R * .45, H * cy + math.sin(a) * W * R * .45
            d.ellipse((px - W * R * .62, py - W * R * .62, px + W * R * .62, py + W * R * .62), fill=(215, 25, 30) if k % 2 else (190, 15, 25))
        r = W * R * .26; d.ellipse((W * cx - r, H * cy - r, W * cx + r, H * cy + r), fill=(20, 15, 15))

def mini_flag(d, im, W, H): us_flag(d, im, W, H)

def pumpkin(d, im, W, H):
    d.rounded_rectangle((W * .45, 0, W * .58, H * .25), radius=W * .03, fill=(70, 110, 40))
    for x0, x1, c in ((.02, .6, (220, 110, 20)), (.4, .98, (220, 110, 20)), (.2, .8, (245, 135, 30))):
        d.ellipse((W * x0, H * .14, W * x1, H * .98), fill=c)
    gl = (255, 230, 90)
    d.polygon([(W * .28, H * .44), (W * .42, H * .44), (W * .35, H * .3)], fill=gl)
    d.polygon([(W * .58, H * .44), (W * .72, H * .44), (W * .65, H * .3)], fill=gl)
    d.polygon([(W * .44, H * .56), (W * .56, H * .56), (W * .5, H * .48)], fill=gl)
    mouth = [(W * .24, H * .62)] + [(W * (.24 + .52 * k / 8), H * (.68 if k % 2 else .64)) for k in range(9)] + [(W * .76, H * .62), (W * .66, H * .84), (W * .34, H * .84)]
    d.polygon(mouth, fill=gl)

def autumn_leaves(d, im, W, H):
    for (x, y, R, c, a) in ((.32, .4, .26, (220, 90, 25), .4), (.66, .5, .28, (240, 170, 40), -.5), (.45, .7, .22, (190, 40, 25), 1.2)):
        d.polygon(maple_pts(W * x, H * y, W * R * 1.15, a), fill=c)
        dk = tuple(max(0, v - 60) for v in c)
        for vx, vy in ((0, -.85), (.75, -.3), (-.75, -.3), (.04, .7)):
            ca, sa = math.cos(a), math.sin(a)
            d.line((W * x, H * y, W * x + (vx * ca - vy * sa) * W * R, H * y + (vx * sa + vy * ca) * W * R), fill=dk, width=int(W * .02))

# Where things go, in layer units (0-1). The logo is LOGO_W wide, centred at .5, LOGO_CY. Hats sit on the G (top left).
HAT = (.405, .262)     # hat centre over the G
BR = (.695, .71)      # bottom-right spot beside the bottom of the logo
def accents(h):
    back, front = layer(), layer()
    if h == 'newyear':
        item(front, .13, .16, party_hat, HAT[0], HAT[1] - .01, 14)
    elif h == 'valentine':
        item(front, .2, .2, big_heart, BR[0], BR[1], -12); item(front, .12, .12, small_hearts, .69, .26, 10)
    elif h == 'stpatrick':
        item(front, .16, .16, top_hat((25, 120, 50), (15, 60, 25), buckle=True), HAT[0], HAT[1], 12)
        item(front, .2, .22, shamrock_big, BR[0], BR[1], -15)
    elif h == 'easter':
        item(back, .22, .2, bunny_ears, .5, .2, 0)
        item(front, .22, .2, eggs, BR[0], BR[1] + .01, -8)
    elif h == 'cinco':
        item(front, .22, .24, maracas, BR[0], BR[1], -10)
    elif h == 'starwars':
        laser_swords(back)
    elif h == 'flag':
        item(front, .26, .26, us_flag, BR[0] + .01, BR[1] - .02, 0)
    elif h == 'july4':
        item(front, .16, .17, top_hat((230, 40, 50), (40, 60, 160), stars=True), HAT[0], HAT[1] - .005, 12)
        item(front, .2, .2, us_flag, BR[0] + .01, BR[1], 0)
    elif h == 'memorial':
        item(front, .22, .24, poppies, BR[0], BR[1], -8)
    elif h == 'veterans':
        item(front, .17, .25, medal, BR[0], BR[1], -10)
    elif h == 'mother':
        item(front, .24, .26, tulips, BR[0], BR[1] - .01, -8)
    elif h == 'father':
        item(front, .12, .26, necktie, BR[0], BR[1], -12)
    elif h == 'halloween':
        item(front, .18, .18, witch_hat, HAT[0], HAT[1], 12)
        item(front, .2, .2, pumpkin, BR[0], BR[1], -6)
    elif h == 'thanksgiving':
        item(front, .16, .16, pilgrim_hat, HAT[0], HAT[1], 12)
        item(front, .22, .22, autumn_leaves, BR[0], BR[1], 0)
    elif h == 'christmas':
        item(front, .18, .16, santa_hat, HAT[0], HAT[1], 12)
        item(front, .18, .14, holly, BR[0], BR[1], -10)
    if front.getbbox(): front = outline(front, P(.012))
    if back.getbbox() and h != 'starwars': back = outline(back, P(.012))
    return back, front

def logo_layer(theme):
    logo = Image.open(os.path.join(root, '..', 'splash', 'logo', theme + '.webp')).convert('RGBA')
    w = P(LOGO_W); l = logo.resize((w, int(w * logo.height / logo.width)), Image.LANCZOS)
    lay = layer(); lay.alpha_composite(l, ((S - l.width) // 2, P(LOGO_CY) - l.height // 2)); return lay

def main():
    mip, anyd = os.path.join(res, 'mipmap-xxxhdpi'), os.path.join(res, 'mipmap-anydpi-v26')
    logos = {t: logo_layer(t) for t in THEMES}
    thumbs = os.path.join(root, '..', 'icons', 'holiday')
    sheet = Image.new('RGB', (40 + 3 * 260, 40 + len(HOLIDAYS) * 260), (60, 60, 64)) if len(sys.argv) > 1 else None
    for row, h in enumerate(HOLIDAYS):
        bg = bg_for(h).convert('RGB'); bg_small = bg.resize((OUT, OUT), Image.LANCZOS)
        bg_small.save(os.path.join(mip, 'ic_hol_' + h + '_bg.png'))
        back, front = accents(h)
        for col, t in enumerate(THEMES):
            fg = layer(); fg.alpha_composite(back); fg.alpha_composite(logos[t]); fg.alpha_composite(front)
            fg = fg.resize((OUT, OUT), Image.LANCZOS)
            name = 'ic_hol_' + t + '_' + h
            fg.save(os.path.join(mip, name + '_fg.png'))   # own name: the adaptive xml is ic_hol_*, so a same-named png would make it point at itself
            open(os.path.join(anyd, name + '.xml'), 'w').write(
                '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@mipmap/ic_hol_' + h + '_bg"/>\n'
                '    <foreground android:drawable="@mipmap/' + name + '_fg"/>\n</adaptive-icon>\n')
            # v624: small picture of the icon for the Holiday days list (repo root icons/holiday/, copied into the app)
            full = bg_small.convert('RGBA'); full.alpha_composite(fg)
            th = full.crop((OUT // 6, OUT // 6, OUT * 5 // 6, OUT * 5 // 6)).resize((96, 96), Image.LANCZOS)
            mk = Image.new('L', (384, 384), 0); ImageDraw.Draw(mk).rounded_rectangle((0, 0, 383, 383), radius=110, fill=255)
            th.putalpha(mk.resize((96, 96), Image.LANCZOS))
            os.makedirs(thumbs, exist_ok=True); th.save(os.path.join(thumbs, t + '_' + h + '.webp'), quality=88)
            if sheet:   # preview as a launcher shows it: the middle 72 of 108 dp, in a rounded square
                full = bg_small.convert('RGBA'); full.alpha_composite(fg)
                c = full.crop((OUT // 6, OUT // 6, OUT * 5 // 6, OUT * 5 // 6)).resize((240, 240), Image.LANCZOS)
                m = Image.new('L', (960, 960), 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, 959, 959), radius=300, fill=255)
                sheet.paste(c, (30 + col * 260, 30 + row * 260), m.resize((240, 240), Image.LANCZOS))
    # activity-aliases (all off; IconSwitch turns one on)
    man = os.path.join(root, 'android', 'app', 'src', 'main', 'AndroidManifest.xml'); txt = open(man).read()
    a, b = '<!-- HOLIDAY-ICONS start (made by scripts/holiday_icons.py) -->', '<!-- HOLIDAY-ICONS end -->'
    rows = []
    for t in THEMES:
        for h in HOLIDAYS:
            rows.append('        <activity-alias android:name=".Icon_' + t + '_' + h + '" android:targetActivity=".MainActivity" android:exported="true" android:enabled="false"\n'
                        '            android:icon="@mipmap/ic_hol_' + t + '_' + h + '" android:roundIcon="@mipmap/ic_hol_' + t + '_' + h + '" android:label="@string/title_activity_main">\n'
                        '            <intent-filter><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent-filter>\n'
                        '        </activity-alias>')
    block = a + '\n' + '\n'.join(rows) + '\n        ' + b
    if a in txt: txt = txt[:txt.index(a)] + block + txt[txt.index(b) + len(b):]
    else: txt = txt.replace('        <!-- Keeps the radio playing', '        ' + block + '\n\n        <!-- Keeps the radio playing', 1)
    open(man, 'w').write(txt)
    if sheet: sheet.save(sys.argv[1])
    print('holiday icons done')

if __name__ == '__main__':
    main()
