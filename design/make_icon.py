#!/usr/bin/env python3
"""VoiceMate 应用图标生成器（PC .ico + 预览 PNG）。

设计：靛蓝→紫罗兰 135° 渐变圆角底 + 白色麦克风 + 右下角鼠标箭头
（呼应 App 主题色 0xFF4F46E5 与「语音控鼠标」的产品定位）。
几何以 24×24 网格定义，与 design/app-icon.svg、安卓 adaptive icon 矢量保持一致。

用法：python make_icon.py
输出：design/app-icon.png（512 预览）+ pc-client/VoiceMate.Pc/app.ico（多尺寸）
"""
from pathlib import Path
import struct

from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
DESIGN = ROOT / "design"
ICO_PATH = ROOT / "pc-client" / "VoiceMate.Pc" / "app.ico"
PNG_PATH = DESIGN / "app-icon.png"

# 渐变色标（135°：左上亮靛蓝 → 中间品牌靛蓝 → 右下紫罗兰）
STOPS = [(0.0, (124, 108, 248)), (0.5, (79, 70, 229)), (1.0, (124, 58, 237))]

S = 4096          # 超采样画布（512 的 8 倍，下采样抗锯齿）
K = S / 24.0      # 24 网格 → 画布缩放

# ---------- 渐变底 ----------
small = Image.new("L", (256, 256))
px = small.load()
for y in range(256):
    for x in range(256):
        px[x, y] = int((x + y) * 255 / 510)  # 对角线 t=(x+y)/510
grad = small.resize((S, S), Image.BICUBIC)

def lut(channel):
    out = []
    for i in range(256):
        t = i / 255.0
        for (t0, c0), (t1, c1) in zip(STOPS, STOPS[1:]):
            if t <= t1:
                f = 0 if t <= t0 else (t - t0) / (t1 - t0)
                out.append(int(c0[channel] + (c1[channel] - c0[channel]) * f))
                break
        else:
            out.append(STOPS[-1][1][channel])
    return out

base = Image.merge("RGB", (grad.point(lut(0)), grad.point(lut(1)), grad.point(lut(2))))

# ---------- 圆角方底（Windows 图标带透明圆角） ----------
squircle = Image.new("L", (S, S), 0)
ImageDraw.Draw(squircle).rounded_rectangle((0, 0, S - 1, S - 1), radius=int(S * 120 / 512), fill=255)

# ---------- 白色字形（24 网格几何，字形 bbox x 4.5..23.6 y 2.8..23.9） ----------
# 与 app-icon.svg 完全同构：网格坐标 ×(19/24) 后平移 (-10.76, 2.35)×(512→S)，
# 即字形占画布约 71% 并居中（四边留 ~55px@512，避免撞圆角）。
K2 = S * 19.0 / 576.0          # 网格 → 画布 缩放（= SVG 的 scale(19)）
OX, OY = -11.52 * S / 512.0, 2.35 * S / 512.0  # = SVG 的 translate（字形中心 14.08/13.35 居中）

def G(a, b):  # 网格坐标 → 画布坐标
    return (a * K2 + OX, b * K2 + OY)

glyph = Image.new("L", (S, S), 0)
g = ImageDraw.Draw(glyph)
# 麦克风胶囊 x 7.9..13.1, y 2.8..13.2（修长比例）
g.rounded_rectangle(G(7.9, 2.8) + G(13.1, 13.2), radius=2.6 * K2, fill=255)
# 麦克风托架（下半椭圆带，厚 2.4，跨度 12）
g.pieslice(G(4.5, 10) + G(16.5, 18.5), 0, 180, fill=255)
g.pieslice(G(6.9, 10) + G(14.1, 16.1), 0, 180, fill=0)
# 支柱 + 底座
g.rectangle(G(9.4, 18.5) + G(11.6, 21.2), fill=255)
g.rounded_rectangle(G(7.2, 21.9) + G(13.8, 23.9), radius=1.0 * K2, fill=255)
# 右下角鼠标箭头（经典光标轮廓 ×0.36，与托架留间隙；圆角用形态学开运算磨出）
cursor = [(17.9, 13.6), (17.9, 22.96), (20.06, 20.8), (21.5, 23.68),
          (22.58, 22.6), (21.14, 19.72), (23.66, 19.72)]
cur = Image.new("L", (S, S), 0)
ImageDraw.Draw(cur).polygon([G(x, y) for x, y in cursor], fill=255)
cx0 = int(17.4 * K2 + OX); cy0 = int(13.0 * K2 + OY)
cx1 = int(24.3 * K2 + OX); cy1 = int(24.2 * K2 + OY)
crop = cur.crop((cx0, cy0, cx1, cy1))
for _ in range(4):  # 开运算：腐蚀+膨胀等量，凸角变圆角、尺寸不变
    crop = crop.filter(ImageFilter.MinFilter(9))
for _ in range(4):
    crop = crop.filter(ImageFilter.MaxFilter(9))
glyph.paste(crop, (cx0, cy0))

# ---------- 合成 ----------
img = base.convert("RGBA")
# 顶部微高光（~6% 白，35% 高度内淡出）：增加一点立体感
hl_lut = [max(0, int(255 * 0.06 * (1 - (i / 255) / 0.35))) for i in range(256)]
vert = Image.linear_gradient("L").resize((S, S), Image.BICUBIC).point(hl_lut)
hl = Image.new("RGBA", (S, S), (255, 255, 255, 255))
hl.putalpha(vert)
img = Image.alpha_composite(img, hl)
img.putalpha(squircle)
white = Image.new("RGBA", (S, S), (255, 255, 255, 255))
img = Image.composite(white, img, glyph)

DESIGN.mkdir(exist_ok=True)
img.resize((512, 512), Image.LANCZOS).save(PNG_PATH)
print(f"preview -> {PNG_PATH}")

# ---------- 打包 .ico（全 BMP 帧，兼容 WinForms Icon 类） ----------
SIZES = [16, 24, 32, 48, 64, 128, 256]

def bmp_entry(im: Image.Image) -> bytes:
    n = im.width
    rgba = im.convert("RGBA").tobytes("raw", "BGRA")  # 自顶向下
    row = n * 4
    xor = b"".join(rgba[i * row:(i + 1) * row] for i in range(n - 1, -1, -1))  # 翻转为自底向上
    stride = ((n + 31) // 32) * 4
    and_mask = b"\x00" * (stride * n)
    hdr = struct.pack("<IiiHHIIiiII", 40, n, n * 2, 1, 32, 0,
                      len(xor) + len(and_mask), 0, 0, 0, 0)
    return hdr + xor + and_mask

frames = []
for n in SIZES:
    frames.append(bmp_entry(img.resize((n, n), Image.LANCZOS)))

count = len(frames)
offset = 6 + 16 * count
dir_data = b""
for n, blob in zip(SIZES, frames):
    dir_data += struct.pack("<BBBBHHII", 0 if n == 256 else n, 0 if n == 256 else n,
                            0, 0, 1, 32, len(blob), offset)
    offset += len(blob)
ICO_PATH.parent.mkdir(parents=True, exist_ok=True)
ICO_PATH.write_bytes(struct.pack("<HHH", 0, 1, count) + dir_data + b"".join(frames))
print(f"ico -> {ICO_PATH} ({ICO_PATH.stat().st_size // 1024} KB, {count} frames)")
