"""Makes the picture that chat apps show beside a link (1200 x 630) from a picture of the film.

usage: python tools/site/card.py picture.png site/assets/card.jpg

The picture is the arrival in the film of the page, taken without the words: WORLD.once(y, 31500) in the browser's console, then save the canvas.
"""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H, Z = 1200, 630, 2
im = Image.open(sys.argv[1]).convert("RGB")
w = im.width
h = round(w * H / W)
im = im.crop((0, (im.height - h) // 3, w, (im.height - h) // 3 + h)).resize((W * Z, H * Z), Image.LANCZOS)
shade = Image.new("L", im.size, 0)
ImageDraw.Draw(shade).rectangle((0, 0, 560 * Z, H * Z), fill=238)
im.paste(Image.new("RGB", im.size, "#0F0D2B"), mask=shade.filter(ImageFilter.GaussianBlur(120 * Z)))
d = ImageDraw.Draw(im)


def font(size, weight):
    f = ImageFont.truetype("look/src/main/res/font/anek_tamil.ttf", size * Z)
    f.set_variation_by_axes([{"Weight": weight, "Width": 100}.get(x["name"].decode() if isinstance(x["name"], bytes) else x["name"], x["default"]) for x in f.get_variation_axes()])
    return f


d.text((64 * Z, 140 * Z), "Nearly There", font=font(92, 800), fill="#FFC93C")
d.multiline_text((64 * Z, 278 * Z), "Pick a fair place.\nSee each other arrive.", font=font(46, 700), fill="#fff", spacing=10 * Z)
d.text((64 * Z, 448 * Z), "Free Android app for two, in Tamil Nadu", font=font(26, 500), fill="#DAD8F2")
im.resize((W, H), Image.LANCZOS).save(sys.argv[2], quality=86, optimize=True, progressive=True)
