"""Makes the Windows app icons (one per menu theme: iii = Liberty, vc = Prosperity, sa = Family) from the app's own
logos, the same look as the Android launcher icons. Usage: python3 scripts/icons.py  (run from windows-app/; needs Pillow)"""
import os
from PIL import Image
here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
out = os.path.join(here, 'icons')
os.makedirs(out, exist_ok=True)
def fit(n, k, logo):
    im = Image.new('RGBA', (n, n), (0, 0, 0, 255)); w = int(n * k)
    l = logo.resize((w, int(w * logo.height / logo.width)), Image.LANCZOS)
    im.alpha_composite(l, ((n - l.width) // 2, (n - l.height) // 2)); return im
for theme in ('iii', 'vc', 'sa'):
    logo = Image.open(os.path.join(here, '..', 'splash', 'logo', theme + '.webp')).convert('RGBA')
    big = fit(256, .88, logo)
    big.save(os.path.join(out, theme + '.ico'), sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
    big.save(os.path.join(out, theme + '.png'))
print('icons done')
