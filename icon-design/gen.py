from PIL import Image, ImageDraw, ImageFilter, ImageFont
import math, os

S = 1024           # 最终尺寸
K = 3              # 超采样倍数
W = S * K

LIME   = (200, 246, 81, 255)
LIME2  = (150, 214, 40, 255)
DARK   = (13, 17, 23, 255)
BG1    = (18, 23, 31, 255)
BG2    = (10, 13, 18, 255)
CYAN   = (34, 211, 238, 255)
WHITE  = (255, 255, 255, 255)

def canvas(bg_top=BG1, bg_bottom=BG2, radius=0.235):
    img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    grad = Image.new("RGBA", (1, W))
    for y in range(W):
        t = y / (W - 1)
        grad.putpixel((0, y), tuple(int(bg_top[i] + (bg_bottom[i] - bg_top[i]) * t) for i in range(3)) + (255,))
    grad = grad.resize((W, W))
    mask = Image.new("L", (W, W), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, W - 1, W - 1], radius=int(W * radius), fill=255)
    img.paste(grad, (0, 0), mask)
    return img

def glow(img, color, center, radius, alpha=90):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.ellipse([center[0]-radius, center[1]-radius, center[0]+radius, center[1]+radius],
              fill=color[:3] + (alpha,))
    layer = layer.filter(ImageFilter.GaussianBlur(radius * 0.42))
    out = img.copy()
    out.alpha_composite(layer)
    return out

def clip_round(img, radius=0.235):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, W - 1, W - 1], radius=int(W * radius), fill=255)
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out

def save(img, name):
    out = clip_round(img).resize((S, S), Image.LANCZOS)
    path = os.path.join("/root/workspace/octojet-kmp/icon-design", name + ".png")
    out.save(path)
    return path

# ---------------- A: 章鱼 + 下载箭头 ----------------
def icon_a():
    img = canvas()
    img = glow(img, LIME, (W*0.30, W*0.24), W*0.52, 80)
    d = ImageDraw.Draw(img)
    cx, cy = W*0.5, W*0.455
    r = W*0.245
    # 触手
    for i, ang in enumerate([-1, -0.34, 0.34, 1]):
        x = cx + ang * r * 0.78
        d.rounded_rectangle(
            [x - W*0.042, cy + r*0.52, x + W*0.042, cy + r*1.42],
            radius=int(W*0.042), fill=LIME[:3] + (255,))
        d.ellipse([x - W*0.042, cy + r*1.24, x + W*0.042, cy + r*1.60], fill=LIME[:3] + (255,))
    # 头
    d.ellipse([cx-r, cy-r, cx+r, cy+r*1.02], fill=LIME[:3] + (255,))
    # 眼睛
    for ex in (-0.36, 0.36):
        d.ellipse([cx + ex*r - W*0.026, cy - W*0.055, cx + ex*r + W*0.026, cy + W*0.026], fill=DARK)
    # 下拉箭头（深色）
    ax, ay = cx, cy + r*0.52
    d.rounded_rectangle([ax - W*0.026, ay - W*0.115, ax + W*0.026, ay + W*0.028], radius=int(W*0.012), fill=DARK)
    d.polygon([(ax - W*0.072, ay + W*0.016), (ax + W*0.072, ay + W*0.016), (ax, ay + W*0.105)], fill=DARK)
    return save(img, "icon_a_octo")

# ---------------- B: 环形 + 速度线 ----------------
def icon_b():
    img = canvas()
    img = glow(img, LIME, (W*0.5, W*0.5), W*0.5, 55)
    d = ImageDraw.Draw(img)
    cx = cy = W*0.5
    r = W*0.245
    w = W*0.105
    d.ellipse([cx-r, cy-r, cx+r, cy+r], outline=LIME[:3] + (255,), width=int(w))
    d.ellipse([cx-r*0.34, cy-r*0.34, cx+r*0.34, cy+r*0.34], fill=LIME[:3] + (255,))
    # 速度线
    for i, off in enumerate([-0.30, 0.0, 0.30]):
        y = cy + off * r
        length = W*0.20 - abs(off) * W*0.10
        x0 = cx + r*0.62
        d.rounded_rectangle([x0, y - W*0.021, x0 + length, y + W*0.021],
                            radius=int(W*0.021), fill=LIME[:3] + (200,))
    return save(img, "icon_b_orbit")

# ---------------- C: 环形箭头（下载） ----------------
def icon_c():
    img = canvas()
    img = glow(img, CYAN, (W*0.62, W*0.3), W*0.45, 55)
    d = ImageDraw.Draw(img)
    cx, cy = W*0.5, W*0.5
    r = W*0.235
    w = W*0.095
    # 3/4 弧
    d.arc([cx-r, cy-r, cx+r, cy+r], start=-40, end=225, fill=LIME[:3] + (255,), width=int(w))
    # 箭头
    ang = math.radians(-40)
    ax, ay = cx + r*math.cos(ang), cy + r*math.sin(ang)
    s = W*0.115
    d.polygon([(ax + s*0.95, ay - s*0.1), (ax - s*0.55, ay - s*0.85), (ax - s*0.45, ay + s*0.72)], fill=LIME[:3] + (255,))
    # 中心方块（octo 抽象）
    d.rounded_rectangle([cx - W*0.075, cy - W*0.075, cx + W*0.075, cy + W*0.075],
                        radius=int(W*0.030), fill=LIME[:3] + (255,))
    return save(img, "icon_c_arc")

# ---------------- D: 玻璃拟态 O ----------------
def icon_d():
    img = canvas(bg_top=(24, 30, 40, 255), bg_bottom=(9, 12, 16, 255))
    img = glow(img, LIME, (W*0.34, W*0.30), W*0.55, 70)
    img = glow(img, CYAN, (W*0.72, W*0.74), W*0.42, 45)
    ring = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    dr = ImageDraw.Draw(ring)
    # 渐变环：逐角度画粗线段
    cx = cy = W*0.5
    r = W*0.245
    w = W*0.10
    steps = 720
    for i in range(steps):
        t = i / steps
        a0 = 2*math.pi*t
        ang = math.degrees(a0)
        rr = int(LIME[0] + (CYAN[0]-LIME[0])*t)
        gg = int(LIME[1] + (CYAN[1]-LIME[1])*t)
        bb = int(LIME[2] + (CYAN[2]-LIME[2])*t)
        dr.arc([cx-r, cy-r, cx+r, cy+r], start=ang, end=ang+1.2, fill=(rr, gg, bb, 255), width=int(w))
    img.alpha_composite(ring)
    d = ImageDraw.Draw(img)
    # 内高光
    d.arc([cx-r+w*0.34, cy-r+w*0.34, cx+r-w*0.34, cy+r-w*0.34], start=200, end=330,
          fill=(255, 255, 255, 165), width=int(w*0.24))
    # 中心亮点
    d.ellipse([cx-W*0.045, cy-W*0.045, cx+W*0.045, cy+W*0.045], fill=(255, 255, 255, 235))
    return save(img, "icon_d_glass")

# ---------------- E: 折叠丝带 O ----------------
def icon_e():
    img = canvas()
    img = glow(img, LIME, (W*0.5, W*0.42), W*0.5, 50)
    d = ImageDraw.Draw(img)
    cx = cy = W*0.5
    R = W*0.30
    t = W*0.088
    # 四条边（上下左右）偏移成折叠感
    d.rounded_rectangle([cx-R, cy-R, cx+R, cy-R+t], radius=int(t/2), fill=(232, 255, 170, 255))
    d.rounded_rectangle([cx-R, cy+R-t, cx+R, cy+R], radius=int(t/2), fill=LIME2)
    d.rounded_rectangle([cx-R, cy-R, cx-R+t, cy+R], radius=int(t/2), fill=LIME)
    d.rounded_rectangle([cx+R-t, cy-R, cx+R, cy+R], radius=int(t/2), fill=(176, 231, 62, 255))
    # 对角折叠阴影
    d.polygon([(cx-R, cy-R), (cx-R+t*1.1, cy-R), (cx-R, cy-R+t*1.1)], fill=(120, 180, 30, 255))
    d.polygon([(cx+R, cy+R), (cx+R-t*1.1, cy+R), (cx+R, cy+R-t*1.1)], fill=(120, 180, 30, 255))
    # 箭头
    ax, ay = cx, cy + W*0.045
    d.polygon([(ax - W*0.085, ay - W*0.06), (ax + W*0.085, ay - W*0.06), (ax, ay + W*0.062)], fill=LIME[:3] + (255,))
    return save(img, "icon_e_ribbon")

# ---------------- F: 负空间章鱼 ----------------
def icon_f():
    img = canvas(bg_top=(206, 250, 92, 255), bg_bottom=(150, 214, 40, 255))
    d = ImageDraw.Draw(img)
    cx, cy = W*0.5, W*0.46
    r = W*0.20
    # 深色挡板 + 章鱼负形
    for i, ang in enumerate([-1, -0.34, 0.34, 1]):
        x = cx + ang * r * 0.80
        d.rounded_rectangle([x - W*0.038, cy + r*0.42, x + W*0.038, cy + r*1.30],
                            radius=int(W*0.038), fill=DARK[:3] + (255,))
        d.ellipse([x - W*0.038, cy + r*1.12, x + W*0.038, cy + r*1.46], fill=DARK[:3] + (255,))
    d.ellipse([cx-r, cy-r, cx+r, cy+r*1.02], fill=DARK[:3] + (255,))
    # 亮色眼
    for ex in (-0.36, 0.36):
        d.ellipse([cx + ex*r - W*0.024, cy - W*0.05, cx + ex*r + W*0.024, cy + W*0.022], fill=(206, 250, 92, 255))
    # 箭头
    ax, ay = cx, cy - W*0.01
    d.rounded_rectangle([ax - W*0.021, ay - W*0.08, ax + W*0.021, ay + W*0.028], radius=int(W*0.010), fill=(206, 250, 92, 255))
    d.polygon([(ax - W*0.058, ay + W*0.012), (ax + W*0.058, ay + W*0.012), (ax, ay + W*0.082)], fill=(206, 250, 92, 255))
    return save(img, "icon_f_negative")

paths = [icon_a(), icon_b(), icon_c(), icon_d(), icon_e(), icon_f()]
for p in paths:
    print(p)
