# -*- coding: utf-8 -*-
"""生成 FAF 模组图标：天空底色 + 居中 FAF 字母。

输出：
  src/main/resources/assets/fdevo_aux/icon.png   128x128（模组实际使用）
  tools/icon-256.png                            256 预览
  tools/icon-preview.png                        128/64/32 三档并排预览（看小尺寸可读性）
"""
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import math
import random
import os

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT_ICON = os.path.join(ROOT, "src", "main", "resources", "assets", "fdevo_aux", "icon.png")
MASTER = 512
random.seed(11)

TOP = (32, 92, 182)      # 高空蓝
MID = (104, 174, 232)    # 中层天蓝
LOW = (190, 224, 247)    # 近地平线
WHITE = (255, 255, 255)
OUTLINE = (9, 34, 70)

# ---------- 天空 ----------
img = Image.new("RGB", (MASTER, MASTER), MID)
d = ImageDraw.Draw(img)
for y in range(MASTER):
    t = y / (MASTER - 1)
    if t < 0.60:
        k = t / 0.60
        c = tuple(int(TOP[i] + (MID[i] - TOP[i]) * k) for i in range(3))
    else:
        k = (t - 0.60) / 0.40
        c = tuple(int(MID[i] + (LOW[i] - MID[i]) * k) for i in range(3))
    d.line([(0, y), (MASTER, y)], fill=c)

# ---------- 左上角日光 ----------
glow = Image.new("L", (MASTER, MASTER), 0)
gd = ImageDraw.Draw(glow)
sx, sy = int(MASTER * 0.18), int(MASTER * 0.12)
R = int(MASTER * 0.60)
for r in range(R, 0, -8):
    gd.ellipse([sx - r, sy - r, sx + r, sy + r], fill=int(85 * (1 - r / R) ** 2))
glow = glow.filter(ImageFilter.GaussianBlur(26))
img = Image.composite(Image.new("RGB", (MASTER, MASTER), (255, 251, 238)), img,
                      glow.point(lambda v: int(v * 0.8)))


# ---------- 积云：平底、中间隆起 ----------
def cumulus(cx, cy, w, h, alpha, n=7, blur=3):
    layer = Image.new("RGBA", (MASTER, MASTER), (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    for i in range(n):
        t = i / (n - 1)
        bx = cx - w * 0.5 + w * t
        hump = math.sin(math.pi * t) ** 0.65
        r = h * (0.30 + 0.70 * hump) * random.uniform(0.88, 1.06)
        by = cy - h * 0.22 * hump
        ld.ellipse([bx - r, by - r * 0.88, bx + r, by + r * 0.88], fill=(255, 255, 255, alpha))
    # 压平底部
    mask = Image.new("L", (MASTER, MASTER), 0)
    ImageDraw.Draw(mask).rectangle([0, 0, MASTER, int(cy + h * 0.18)], fill=255)
    layer.putalpha(Image.composite(layer.split()[3], Image.new("L", (MASTER, MASTER), 0), mask))
    return layer.filter(ImageFilter.GaussianBlur(blur))


shapes = [
    (MASTER * 0.80, MASTER * 0.175, 175, 46, 210, 6, 3),
    (MASTER * 0.20, MASTER * 0.255, 130, 34, 190, 5, 3),
    (MASTER * 0.30, MASTER * 0.86, 330, 84, 235, 8, 3),
    (MASTER * 0.92, MASTER * 0.945, 300, 74, 225, 7, 3),
]
for (cx, cy, w, h, a, n, bl) in shapes:
    drop = cumulus(cx, cy + h * 0.16, w, h, 90, n, bl + 5)
    drop = Image.composite(drop, Image.new("RGBA", (MASTER, MASTER), (0, 0, 0, 0)),
                           drop.split()[3].point(lambda v: min(255, int(v * 0.55))))
    tint = Image.new("RGBA", (MASTER, MASTER), (86, 128, 176, 0))
    tint.putalpha(drop.split()[3])
    img = Image.alpha_composite(img.convert("RGBA"), tint)
    img = Image.alpha_composite(img.convert("RGBA"), cumulus(cx, cy, w, h, a, n, bl))
img = img.convert("RGB")

# ---------- 居中的 FAF ----------
TEXT = "FAF"
FONT_PATH = r"C:\Windows\Fonts\ariblk.ttf"
size = int(MASTER * 0.35)
font = ImageFont.truetype(FONT_PATH, size)
tracking = int(size * 0.06)
widths = [d.textlength(ch, font=font) for ch in TEXT]
total_w = sum(widths) + tracking * (len(TEXT) - 1)
top = MASTER / 2 - size * 0.57


def draw_text(target, offset=(0, 0), fill=WHITE, stroke_w=0, stroke=OUTLINE, alpha=255):
    td = ImageDraw.Draw(target)
    x = (MASTER - total_w) / 2 + offset[0]
    y = top + offset[1]
    for ch, w in zip(TEXT, widths):
        td.text((x, y), ch, font=font, fill=fill + (alpha,),
                stroke_width=stroke_w,
                stroke_fill=((stroke + (alpha,)) if stroke_w else None))
        x += w + tracking


shadow = Image.new("RGBA", (MASTER, MASTER), (0, 0, 0, 0))
draw_text(shadow, offset=(0, int(size * 0.10)), fill=(8, 28, 58), alpha=140)
shadow = shadow.filter(ImageFilter.GaussianBlur(int(size * 0.05)))
img = Image.alpha_composite(img.convert("RGBA"), shadow).convert("RGB")

outline = Image.new("RGBA", (MASTER, MASTER), (0, 0, 0, 0))
draw_text(outline, fill=OUTLINE, stroke_w=max(6, int(size * 0.070)))
img = Image.alpha_composite(img.convert("RGBA"), outline).convert("RGB")

letters = Image.new("RGBA", (MASTER, MASTER), (0, 0, 0, 0))
draw_text(letters, fill=WHITE)
img = Image.alpha_composite(img.convert("RGBA"), letters).convert("RGB")

# ---------- 输出 ----------
icon256 = img.resize((256, 256), Image.LANCZOS)
icon128 = img.resize((128, 128), Image.LANCZOS)
icon256.save(os.path.join(HERE, "icon-256.png"))
icon128.save(OUT_ICON)
print("wrote", OUT_ICON, icon128.size)

strip = Image.new("RGB", (128 * 3 + 40, 148), (24, 24, 28))
x = 10
for s in (128, 64, 32):
    im = icon128 if s == 128 else icon128.resize((s, s), Image.LANCZOS).resize((128, 128), Image.NEAREST)
    strip.paste(im, (x, 10))
    x += 128 + 10
strip.save(os.path.join(HERE, "icon-preview.png"))
print("wrote tools/icon-preview.png")
