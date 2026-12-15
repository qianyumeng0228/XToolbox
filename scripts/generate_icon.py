# -*- coding: utf-8 -*-
"""
X工具箱 正式图标生成脚本（方案B 矢量化）
============================================
设计语言：蓝紫渐变圆角底 + 白色中心齿轮 + 四支呈 X 交叉的工具臂 + 六角螺母
产出：
  1. app/src/main/res/drawable/ic_launcher_foreground.xml  (VectorDrawable，自适应图标前景)
  2. app/src/main/res/mipmap-*/ic_launcher.png 与 ic_launcher_round.png (各密度)
  3. 交付目录下的 1024 预览图
运行：python scripts/generate_icon.py
依赖：Pillow（pip install Pillow）
"""
import math
import os

# ---------- 几何常量（108dp 视口） ----------
CX = CY = 54.0
GEAR_RO = 15.0          # 齿轮外半径
GEAR_RI = 12.6          # 齿轮内半径（齿根）
GEAR_TEETH = 12
ARM_W = 8.0             # 工具臂宽
ARM_INNER = 18.0        # 臂内端距圆心
ARM_OUTER = 29.0        # 臂外端距圆心
ARM_CAP = 4.0           # 圆角半径
NUT_R = 33.5            # 螺母中心距圆心
NUT_CR = 3.8            # 螺母外接圆半径
NUT_ROT = 15.0          # 螺母旋转角（度）
ARM_ANGLES = [45, 135, 225, 315]

FILL = "#FFFFFF"

# ---------- 几何函数 ----------
def gear_polygon(cx, cy, r_outer, r_inner, teeth, rot=0.0):
    pts = []
    step = 360.0 / (teeth * 2)
    for i in range(teeth * 2):
        ang = math.radians(i * step + rot)
        r = r_outer if i % 2 == 0 else r_inner
        pts.append((cx + r * math.cos(ang), cy + r * math.sin(ang)))
    return pts

def hexagon(cx, cy, cr, rot_deg=0.0):
    return [
        (cx + cr * math.cos(math.radians(60 * i + rot_deg)),
         cy + cr * math.sin(math.radians(60 * i + rot_deg)))
        for i in range(6)
    ]

def fmt_pts(pts):
    return "M" + " L".join("%.2f,%.2f" % (x, y) for x, y in pts) + " Z"

def arm_path(cx, cy):
    """垂直方向（向上伸出）的圆角工具臂，随后由 group rotation 定位到 X 斜向。"""
    half = ARM_W / 2.0
    x0, x1 = cx - half, cx + half
    y_in, y_out = cy - ARM_INNER, cy - ARM_OUTER
    cap = ARM_CAP
    return (
        "M%.2f,%.2f " % (x0, y_in) +
        "L%.2f,%.2f " % (x0, y_in - cap) +
        "Q%.2f,%.2f %.2f,%.2f " % (x0, y_out, cx, y_out) +
        "Q%.2f,%.2f %.2f,%.2f " % (x1, y_out, x1, y_in - cap) +
        "L%.2f,%.2f " % (x1, y_in) +
        "Q%.2f,%.2f %.2f,%.2f " % (x1, y_in + cap, cx, y_in + cap) +
        "Q%.2f,%.2f %.2f,%.2f " % (x0, y_in + cap, x0, y_in) +
        "Z"
    )

# ---------- 1. VectorDrawable 前景 ----------
def build_vector_foreground():
    parts = []
    parts.append('<?xml version="1.0" encoding="utf-8"?>')
    parts.append('<!-- 自动生成：scripts/generate_icon.py。方案B：齿轮 + X 交叉工具臂 + 螺母 -->')
    parts.append('<vector xmlns:android="http://schemas.android.com/apk/res/android"')
    parts.append('    android:width="108dp"')
    parts.append('    android:height="108dp"')
    parts.append('    android:viewportWidth="108"')
    parts.append('    android:viewportHeight="108">')
    for ang in ARM_ANGLES:
        parts.append('    <group')
        parts.append('        android:rotation="%d"' % ang)
        parts.append('        android:pivotX="%.1f"' % CX)
        parts.append('        android:pivotY="%.1f">' % CY)
        parts.append('        <path')
        parts.append('            android:fillColor="%s"' % FILL)
        parts.append('            android:pathData="%s" />' % arm_path(CX, CY))
        nut = hexagon(CX, CY - NUT_R, NUT_CR, NUT_ROT)
        parts.append('        <path')
        parts.append('            android:fillColor="%s"' % FILL)
        parts.append('            android:pathData="%s" />' % fmt_pts(nut))
        parts.append('    </group>')
    gear = gear_polygon(CX, CY, GEAR_RO, GEAR_RI, GEAR_TEETH)
    parts.append('    <path')
    parts.append('        android:fillColor="%s"' % FILL)
    parts.append('        android:pathData="%s" />' % fmt_pts(gear))
    parts.append('</vector>')
    return "\n".join(parts)

# ---------- 2. PIL 光栅化 ----------
from PIL import Image, ImageDraw, ImageFilter

def lerp_color(c1, c2, t):
    return tuple(int(a + (b - a) * t) for a, b in zip(c1, c2))

BLUE = (79, 140, 255)
VIOLET = (139, 92, 246)

def make_gradient(size):
    """对角渐变（左上蓝 → 右下紫）"""
    img = Image.new("RGB", (size, size))
    px = img.load()
    for y in range(size):
        for x in range(size):
            t = (x + y) / (2.0 * (size - 1))
            px[x, y] = lerp_color(BLUE, VIOLET, t)
    return img

def draw_art(size):
    """在 size×size 透明图层上绘制白色几何图形"""
    s = size / 108.0
    cx = cy = size / 2.0
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    white = (255, 255, 255, 255)

    # 齿轮
    gear = gear_polygon(cx, cy, GEAR_RO * s, GEAR_RI * s, GEAR_TEETH)
    d.polygon([(x, y) for x, y in gear], fill=white)

    # 四臂：先画 0° 方向（向上），再旋转
    arm_layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    da = ImageDraw.Draw(arm_layer)
    half = ARM_W * s / 2.0
    y_in = cy - ARM_INNER * s
    y_out = cy - ARM_OUTER * s
    cap = ARM_CAP * s
    r = int(cap)
    da.rounded_rectangle(
        [cx - half, y_out, cx + half, y_in],
        radius=r, fill=white,
    )
    nut = hexagon(cx, cy - NUT_R * s, NUT_CR * s, NUT_ROT)
    da.polygon([(x, y) for x, y in nut], fill=white)

    for ang in ARM_ANGLES:
        rotated = arm_layer.rotate(ang, center=(cx, cy), resample=Image.BICUBIC)
        layer.alpha_composite(rotated)
    return layer

def rounded_tile(gradient, radius_ratio=0.22):
    size = gradient.size[0]
    radius = int(size * radius_ratio)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    rgba = gradient.convert("RGBA")
    rgba.putalpha(mask)
    return rgba

def circle_tile(gradient):
    size = gradient.size[0]
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, size - 1, size - 1], fill=255)
    rgba = gradient.convert("RGBA")
    rgba.putalpha(mask)
    return rgba

# ---------- 3. 主流程 ----------
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))  # XToolbox/
APP_RES = os.path.join(ROOT, "app", "src", "main", "res")
DELIVERY = os.path.join(os.path.dirname(os.path.dirname(ROOT)), "X工具箱_交付")

def main():
    # 3.1 前景矢量
    xml = build_vector_foreground()
    fg_path = os.path.join(APP_RES, "drawable", "ic_launcher_foreground.xml")
    with open(fg_path, "w", encoding="utf-8") as f:
        f.write(xml)
    print("written:", fg_path)

    # 3.2 光栅：主图 + 密度图
    MASTER = 1024
    gradient = make_gradient(MASTER)
    art = draw_art(MASTER)

    master_rounded = rounded_tile(gradient)
    master_rounded.alpha_composite(art)

    master_circle = circle_tile(gradient)
    master_circle.alpha_composite(art)

    # 预览图（交付目录）
    os.makedirs(DELIVERY, exist_ok=True)
    preview = os.path.join(DELIVERY, "图标_正式版_自适应预览.png")
    master_rounded.save(preview)
    print("written:", preview)

    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }
    for folder, px in densities.items():
        d = os.path.join(APP_RES, folder)
        os.makedirs(d, exist_ok=True)
        master_rounded.resize((px, px), Image.LANCZOS).save(
            os.path.join(d, "ic_launcher.png"))
        master_circle.resize((px, px), Image.LANCZOS).save(
            os.path.join(d, "ic_launcher_round.png"))
    print("legacy mipmaps: done")

if __name__ == "__main__":
    main()
