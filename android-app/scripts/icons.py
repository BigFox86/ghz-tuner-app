"""Makes the Android launcher icons + splash from the app's own III logo (same look as the installed web app).
Usage: python3 scripts/icons.py   (run from android-app/; needs Pillow)"""
import os
from PIL import Image
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
logo = Image.open(os.path.join(root, '..', 'splash', 'logo', 'iii.webp')).convert('RGBA')
res = os.path.join(root, 'android', 'app', 'src', 'main', 'res')
def fit(n, k, bg):
    im = Image.new('RGBA', (n, n), bg); w = int(n * k)
    l = logo.resize((w, int(w * logo.height / logo.width)), Image.LANCZOS)
    im.alpha_composite(l, ((n - l.width) // 2, (n - l.height) // 2)); return im
for d, n in (('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)):
    o = os.path.join(res, 'mipmap-' + d)
    fit(n, .86, (0, 0, 0, 255)).convert('RGB').save(os.path.join(o, 'ic_launcher.png'))
    fit(n, .86, (0, 0, 0, 255)).convert('RGB').save(os.path.join(o, 'ic_launcher_round.png'))
    fit(n * 9 // 4, .58, (0, 0, 0, 0)).save(os.path.join(o, 'ic_launcher_foreground.png'))  # adaptive: 108dp, logo in the safe zone
for d in os.listdir(res):
    p = os.path.join(res, d, 'splash.png')
    if os.path.exists(p):
        w, h = Image.open(p).size
        Image.new('RGB', (w, h), (0, 0, 0)).save(p)  # plain black behind the app's own startup sequence
print('icons done')
