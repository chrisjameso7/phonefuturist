"""Draws the app icons from the same paths as the Android icon (ic_launcher_foreground.xml).

Needs cairosvg and Pillow. Run from anywhere; only needed when the logo changes.
"""
import io, re
from pathlib import Path
import cairosvg
from PIL import Image

root = Path(__file__).resolve().parents[2]
assets = root / 'windows/App/Assets'
xml = (root / 'android/app/src/main/res/drawable/ic_launcher_foreground.xml').read_text()
paths = [(d, '#' + c[-6:], w) for d, c, w in re.findall(r'pathData="([^"]+)"\s*android:strokeColor="#(\w+)" android:strokeWidth="(\d+)"', xml)]
assert len(paths) == 4
# The mark spans x 4.5 to 155.5 and y 3.5 to 64.5, strokes included.
mark = ''.join(f'<path d="{d}" fill="none" stroke="{c}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round"/>' for d, c, w in paths)


def draw(w, h, tile, share):
    """A w x h picture with the mark `share` of the tile wide. tile=None leaves the background clear."""
    side = min(w, h)
    x, y = (w - side) / 2, (h - side) / 2
    scale = side * share / 151
    back = f'<rect x="{x}" y="{y}" width="{side}" height="{side}" rx="{side * tile}" fill="#0A0A0B"/>' if tile is not None else ''
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}">{back}<g transform="translate({w / 2 - 80 * scale} {h / 2 - 34 * scale}) scale({scale})">{mark}</g></svg>'
    return Image.open(io.BytesIO(cairosvg.svg2png(svg.encode()))).convert('RGBA')


def save(image, name):
    image.save(assets / name)


assets.mkdir(parents=True, exist_ok=True)
for scale in (100, 200):
    s = scale / 100
    save(draw(int(50 * s), int(50 * s), .22, .74), f'StoreLogo.scale-{scale}.png')
    save(draw(int(150 * s), int(150 * s), .22, .7), f'Square150x150Logo.scale-{scale}.png')
    save(draw(int(44 * s), int(44 * s), .22, .76), f'Square44x44Logo.scale-{scale}.png')
    save(draw(int(310 * s), int(150 * s), .22, .7), f'Wide310x150Logo.scale-{scale}.png')
    save(draw(int(620 * s), int(300 * s), None, .55), f'SplashScreen.scale-{scale}.png')
sizes = (16, 20, 24, 32, 48, 64, 256)
for px in sizes:
    # Small sizes give the mark more of the tile, or it turns to mush.
    icon = draw(px, px, .22, .84 if px <= 24 else .76)
    save(icon, f'Square44x44Logo.targetsize-{px}.png')
    save(icon, f'Square44x44Logo.targetsize-{px}_altform-unplated.png')
    save(icon, f'Square44x44Logo.targetsize-{px}_altform-lightunplated.png')
frames = [draw(px, px, .22, .84 if px <= 24 else .76) for px in sizes]
frames[-1].save(assets / 'AppIcon.ico', sizes=[(px, px) for px in sizes], append_images=frames[:-1])
save(draw(256, 256, .22, .76), 'AppIcon.png')
