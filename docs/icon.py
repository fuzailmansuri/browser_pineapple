"""Turns the rendered fruit into the app icon and logo.

python3 -m venv v && v/bin/pip install bpy pillow
v/bin/python docs/icon_scene.py bold /tmp/fruit.png 1024 64     # also: clay, glass
v/bin/python docs/icon.py /tmp/fruit.png
"""
import pathlib, sys
from PIL import Image, ImageDraw
root = pathlib.Path(__file__).resolve().parent.parent
TOP, BOTTOM = '#12806A', '#053B36'
fruit = Image.open(sys.argv[1]).convert('RGBA')
# Launchers show the middle 72 of 108 units; the render fills exactly that.
front = Image.new('RGBA', (648, 648)); front.alpha_composite(fruit.resize((432, 432), Image.LANCZOS), (108, 108))
res = root / 'app/src/main/res'; (res / 'drawable-nodpi').mkdir(exist_ok=True)
front.save(res / 'drawable-nodpi/ic_fruit.webp', quality=92, method=6)
(res / 'drawable/ic_back.xml').write_text(f'<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">\n    <gradient android:angle="270" android:startColor="{TOP}" android:endColor="{BOTTOM}" />\n</shape>\n')
rgb = lambda h: tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))
logo = Image.new('RGBA', (512, 512)); draw = ImageDraw.Draw(logo)
for y in range(512): draw.line((0, y, 512, y), tuple(int(a + (b - a) * y / 512) for a, b in zip(rgb(TOP), rgb(BOTTOM))) + (255,))
logo.alpha_composite(fruit.resize((512, 512), Image.LANCZOS))
mask = Image.new('L', (2048, 2048)); ImageDraw.Draw(mask).rounded_rectangle((0, 0, 2047, 2047), 480, fill=255)
logo.putalpha(mask.resize((512, 512), Image.LANCZOS)); logo.save(root / 'docs/logo.png', optimize=True)
