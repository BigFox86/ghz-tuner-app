"""Makes the Android launcher icons (III, VC, SA menu themes) + splash from the app's own logos (same look as the installed web app).
Usage: python3 scripts/icons.py   (run from android-app/; needs Pillow)"""
import os
from PIL import Image
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
res = os.path.join(root, 'android', 'app', 'src', 'main', 'res')
def fit(n, k, bg, logo):
    im = Image.new('RGBA', (n, n), bg); w = int(n * k)
    l = logo.resize((w, int(w * logo.height / logo.width)), Image.LANCZOS)
    im.alpha_composite(l, ((n - l.width) // 2, (n - l.height) // 2)); return im
# v596 (Mike): one icon per menu theme; the app switches between them (activity aliases, see IconSwitch.java)
for theme, sfx in (('iii', ''), ('vc', '_vc'), ('sa', '_sa')):
    logo = Image.open(os.path.join(root, '..', 'splash', 'logo', theme + '.webp')).convert('RGBA')
    for d, n in (('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)):
        o = os.path.join(res, 'mipmap-' + d)
        fit(n, .86, (0, 0, 0, 255), logo).convert('RGB').save(os.path.join(o, 'ic_launcher' + sfx + '.png'))
        fit(n, .86, (0, 0, 0, 255), logo).convert('RGB').save(os.path.join(o, 'ic_launcher' + sfx + '_round.png'))
        fit(n * 9 // 4, .58, (0, 0, 0, 0), logo).save(os.path.join(o, 'ic_launcher' + sfx + '_foreground.png'))  # adaptive: 108dp, logo in the safe zone
    if sfx:
        for r in ('', '_round'):
            open(os.path.join(res, 'mipmap-anydpi-v26', 'ic_launcher' + sfx + r + '.xml'), 'w').write(
                '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@color/ic_launcher_background"/>\n'
                '    <foreground android:drawable="@mipmap/ic_launcher' + sfx + '_foreground"/>\n</adaptive-icon>\n')
for d in os.listdir(res):
    p = os.path.join(res, d, 'splash.png')
    if os.path.exists(p):
        w, h = Image.open(p).size
        Image.new('RGB', (w, h), (0, 0, 0)).save(p)  # plain black behind the app's own startup sequence
print('icons done')
