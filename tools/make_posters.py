#!/usr/bin/env python3
"""Builds print-ready A3 shared-frame posters + app assets from feature-rich photos.

Usage: python3 tools/make_posters.py <photo_a> <photo_b> <font_dir>
Photos are used under the Unsplash License (free to use, no attribution required).
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFont, ImageOps, ImageEnhance

W, H = 3508, 4961  # A3 @ 300 DPI (297 x 420 mm)
ASPECT = W / H


def crop_to_aspect(im: Image.Image) -> Image.Image:
    w, h = im.size
    if w / h > ASPECT:
        nw = int(h * ASPECT)
        x = (w - nw) // 2
        im = im.crop((x, 0, x + nw, h))
    else:
        nh = int(w / ASPECT)
        y = (h - nh) // 2
        im = im.crop((0, y, w, y + nh))
    return im.resize((W, H), Image.LANCZOS)


def make_poster(photo_path: str, font_dir: str, letter: str, name: str, accent, out_prefix: str, app_width=1240):
    photo = Image.open(photo_path).convert("RGB")
    base = crop_to_aspect(photo)
    # A slightly punchier image helps ARCore feature tracking.
    base = ImageEnhance.Contrast(base).enhance(1.06)
    overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(overlay)
    # Top band
    d.rectangle((0, 0, W, 560), fill=(8, 12, 20, 215))
    d.rectangle((0, 0, W, 18), fill=accent + (255,))
    # Bottom band
    d.rectangle((0, H - 330, W, H), fill=(8, 12, 20, 225))
    d.rectangle((0, H - 18, W, H), fill=accent + (255,))
    # Corner brackets (keep photo area mostly pure)
    m, bl, bw = 70, 150, 26
    for (x, y, dx, dy) in [(m, 600, 1, 1), (W - m, 600, -1, 1), (m, H - 380, 1, -1), (W - m, H - 380, -1, -1)]:
        d.line((x, y, x + dx * bl, y), fill=accent + (255,), width=bw)
        d.line((x, y, x, y + dy * bl), fill=accent + (255,), width=bw)

    f_big = ImageFont.truetype(os.path.join(font_dir, "ChakraPetch-Bold.ttf"), 250)
    f_title = ImageFont.truetype(os.path.join(font_dir, "ChakraPetch-Bold.ttf"), 170)
    f_sub = ImageFont.truetype(os.path.join(font_dir, "ChakraPetch-SemiBold.ttf"), 62)
    f_mono = ImageFont.truetype(os.path.join(font_dir, "JetBrainsMono-Medium.ttf"), 46)
    f_letter = ImageFont.truetype(os.path.join(font_dir, "ChakraPetch-Bold.ttf"), 470)

    d.text((90, 60), "REAL WAR", font=f_title, fill=(245, 247, 250, 255))
    d.text((96, 268), "SHARED FRAME ANCHOR  //  A3 297 x 420 mm", font=f_sub, fill=accent + (255,))
    d.text((96, 360), "FEATURE-RICH POSTER  •  DO NOT REPLACE WITH A QR CODE", font=f_mono, fill=(185, 196, 214, 255))
    # Anchor letter/side on the right of the top band
    d.text((W - 420, 40), letter, font=f_letter, fill=accent + (255,))
    d.text((W - 760, 395), name, font=f_sub, fill=(235, 240, 248, 255))

    d.text((90, H - 255), "MOUNT FLAT AT EYE LEVEL  •  KEEP FULL POSTER VISIBLE  •  AVOID GLARE", font=f_mono, fill=(220, 228, 240, 255))
    d.text((90, H - 180), f"ARENA {name}  •  RESCAN IN APP TO RE-SYNC DRIFT", font=f_sub, fill=accent + (255,))

    out = Image.alpha_composite(base.convert("RGBA"), overlay).convert("RGB")

    os.makedirs("print", exist_ok=True)
    os.makedirs("app/src/main/assets/posters", exist_ok=True)
    print_jpg = f"print/{out_prefix}_A3_300dpi.jpg"
    out.save(print_jpg, quality=92, dpi=(300, 300), optimize=True)
    out.save(f"print/{out_prefix}_A3.pdf", "PDF", resolution=300.0, quality=92)
    app_h = round(app_width / ASPECT)
    small = out.resize((app_width, app_h), Image.LANCZOS)
    small.save(f"app/src/main/assets/posters/{out_prefix}.jpg", quality=86, optimize=True)
    print(f"wrote {print_jpg}, print/{out_prefix}_A3.pdf, app asset {out_prefix}.jpg ({app_width}x{app_h})")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        print(__doc__)
        sys.exit(2)
    photo_a, photo_b, font_dir = sys.argv[1:]
    make_poster(photo_a, font_dir, "A", "ALPHA", (38, 224, 255), "poster_main")
    make_poster(photo_b, font_dir, "B", "BRAVO", (255, 107, 44), "poster_far")
