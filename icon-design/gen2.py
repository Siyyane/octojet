from PIL import Image, ImageDraw, ImageFilter, ImageFont
import math, os

S, K = 1024, 3
W = S * K
LIME  = (200, 246, 81)
LIME_D= (150, 208, 44)
LIME_L= (226, 255, 150)
DARK  = (13, 17, 23)
BG1, BG2 = (18, 24, 32), (9, 12, 16)
CYAN  = (34, 211, 238)
WHITE = (255, 255, 255)
OUT = "/root/workspace/octojet-kmp/icon-design"

def c3(c, a=255): return (c[0], c[1], c[2], a)

def squircle(img, radius=0.235):
    m = Image.new("L", img.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, W-1, W-1], radius=int(W*radius), fill=255)
    o = Image.new("RGBA", img.size, (0,0,0,0)); o.paste(img, (0,0), m); return o

def canvas(top=BG1, bottom=BG2):
    g = Image.new("RGBA", (1, W))
    for y in range(W):
        t = y/(W-1)
        g.putpixel((0,y), tuple(int(top[i]+(bottom[i]-top[i])*t) for i in range(3))+(255,))
    return g.resize((W, W))

def glow(img, color, c, r, a=80):
    lay = Image.new("RGBA", img.size, (0,0,0,0))
    ImageDraw.Draw(lay).ellipse([c[0]-r, c[1]-r, c[0]+r, c[1]+r], fill=c3(color, a))
    lay = lay.filter(ImageFilter.GaussianBlur(r*0.45))
    o = img.copy(); o.alpha_composite(lay); return o

def bez(p0, p1, p2, n=80):
    pts = []
    for i in range(n+1):
        t = i/n; u = 1-t
        pts.append((u*u*p0[0]+2*u*t*p1[0]+t*t*p2[0], u*u*p0[1]+2*u*t*p1[1]+t*t*p2[1]))
    return pts

def stroke(d, pts, w, color):
    for x, y in pts:
        d.ellipse([x-w/2, y-w/2, x+w/2, y+w/2], fill=c3(color))

def save(img, name):
    squircle(img).resize((S, S), Image.LANCZOS).save(os.path.join(OUT, name+".png"))
    return name

# ---- A：章鱼 + 下载箭头（触手用贝塞尔曲线，末端上卷）----
def a():
    img = canvas(); img = glow(img, LIME, (W*0.28, W*0.22), W*0.55, 70)
    d = ImageDraw.Draw(img)
    cx, cy = W*0.5, W*0.44
    rx, ry = W*0.205, W*0.185
    tw = W*0.072
    # 5 条触手：从头部下缘向外下落再上卷
    for i, u in enumerate([-0.82, -0.42, 0.0, 0.42, 0.82]):
        x0 = cx + u*rx*0.95
        y0 = cy + ry*0.72
        x1 = x0 + u*W*0.075
        y1 = cy + ry*1.75
        x2 = x0 + u*W*0.16
        y2 = cy + ry*1.18 + abs(u)*W*0.02
        stroke(d, bez((x0,y0), (x1,y1), (x2,y2), 90), tw, LIME)
    # 头
    d.ellipse([cx-rx, cy-ry, cx+rx, cy+ry], fill=c3(LIME))
    # 眼
    for ex in (-0.42, 0.42):
        d.ellipse([cx+ex*rx-W*0.026, cy-W*0.108, cx+ex*rx+W*0.026, cy-W*0.032], fill=c3(DARK))
    # 箭头（深色，位于眼睛下方、头部下缘）
    ax, ay = cx, cy + W*0.088
    d.rounded_rectangle([ax-W*0.019, ay-W*0.075, ax+W*0.019, ay+W*0.004], radius=int(W*0.008), fill=c3(DARK))
    d.polygon([(ax-W*0.055, ay), (ax+W*0.055, ay), (ax, ay+W*0.062)], fill=c3(DARK))
    return save(img, "icon_a_octo")

# ---- B：O 环 + 速度尾迹 ----
def b():
    img = canvas(); img = glow(img, LIME, (W*0.44, W*0.5), W*0.42, 55)
    d = ImageDraw.Draw(img)
    cx, cy = W*0.47, W*0.5
    r, w = W*0.235, W*0.098
    d.ellipse([cx-r, cy-r, cx+r, cy+r], outline=c3(LIME), width=int(w))
    # 尾迹：三条向右渐短的圆头线
    for i, off in enumerate([-0.62, 0.0, 0.62]):
        y = cy + off*r
        x0 = cx + r + W*0.055
        ln = W*0.155 - abs(off)*W*0.055
        d.rounded_rectangle([x0, y-W*0.024, x0+ln, y+W*0.024], radius=int(W*0.024), fill=c3(LIME))
    # 环内高光弧
    d.arc([cx-r+w*0.34, cy-r+w*0.34, cx+r-w*0.34, cy+r-w*0.34], start=200, end=340,
          fill=(255,255,255,70), width=int(w*0.10))
    return save(img, "icon_b_orbit")

# ---- C：下载环（弧 + 贴合箭头）----
def c():
    img = canvas(); img = glow(img, LIME, (W*0.5, W*0.46), W*0.42, 50)
    d = ImageDraw.Draw(img)
    cx, cy = W*0.5, W*0.5
    r, w = W*0.235, W*0.078
    d.ellipse([cx-r, cy-r, cx+r, cy+r], outline=c3(LIME), width=int(w))
    # 中心竖箭头
    d.rounded_rectangle([cx-W*0.030, cy-W*0.115, cx+W*0.030, cy+W*0.030], radius=int(W*0.012), fill=c3(LIME))
    d.polygon([(cx-W*0.092, cy+W*0.015), (cx+W*0.092, cy+W*0.015), (cx, cy+W*0.120)], fill=c3(LIME))
    return save(img, "icon_c_arc")

# ---- D：玻璃渐变 O（连续渐变，无接缝）----
def d_icon():
    img = canvas((24, 30, 40), (10, 13, 18))
    img = glow(img, LIME, (W*0.32, W*0.28), W*0.55, 65)
    img = glow(img, CYAN, (W*0.74, W*0.76), W*0.40, 40)
    ring = Image.new("RGBA", (W, W), (0,0,0,0))
    dr = ImageDraw.Draw(ring)
    cx = cy = W*0.5
    r, w = W*0.235, W*0.095
    steps = 900
    for i in range(steps):
        t = i/steps
        ang = 360*t
        # 27% 黄绿 → 50% 青 → 73% 黄绿（镜像，首尾同色无接缝）
        f = 1 - abs(2*t - 0.5) if t < 0.5 else 1 - abs(2*(t-0.5) - 0.5)
        f = min(1.0, max(0.0, (1 - abs(2*t - 1)) ** 1.0))
        mix = math.sin(math.pi*t)          # 0..1..0
        rr = int(LIME[0] + (CYAN[0]-LIME[0])*mix)
        gg = int(LIME[1] + (CYAN[1]-LIME[1])*mix)
        bb = int(LIME[2] + (CYAN[2]-LIME[2])*mix)
        dr.arc([cx-r, cy-r, cx+r, cy+r], start=ang, end=ang+1.0, fill=(rr, gg, bb, 255), width=int(w))
    img.alpha_composite(ring)
    dd = ImageDraw.Draw(img)
    dd.arc([cx-r+w*0.42, cy-r+w*0.42, cx+r-w*0.42, cy+r-w*0.42], start=196, end=332,
           fill=(255,255,255,165), width=int(w*0.16))
    return save(img, "icon_d_glass")

# ---- E：星芒 O（环 + 斜向箭头穿出）----
def e():
    img = canvas(); img = glow(img, LIME, (W*0.5, W*0.5), W*0.46, 45)
    d = ImageDraw.Draw(img)
    cx = cy = W*0.5
    r, w = W*0.225, W*0.088
    d.ellipse([cx-r, cy-r, cx+r, cy+r], outline=c3(LIME), width=int(w))
    # 对角箭头：从左下穿过环心射向右上
    import math as m
    ang = m.radians(-45)
    ux, uy = m.cos(ang), m.sin(ang)
    px, py = -uy, ux
    sx, sy = cx - ux*W*0.10, cy - uy*W*0.10
    ex, ey = cx + ux*W*0.135, cy + uy*W*0.135
    d.line([sx, sy, ex, ey], fill=c3(LIME), width=int(w*0.62))
    d.ellipse([sx-w*0.31, sy-w*0.31, sx+w*0.31, sy+w*0.31], fill=c3(LIME))
    head = (cx + ux*W*0.225, cy + uy*W*0.225)
    b1 = (ex + px*w*0.95, ey + py*w*0.95)
    b2 = (ex - px*w*0.95, ey - py*w*0.95)
    d.polygon([head, b1, b2], fill=c3(LIME))
    return save(img, "icon_e_jet")

# ---- F：负空间章鱼（亮底暗形）----
def f():
    img = canvas((206, 250, 92), (150, 214, 40))
    d = ImageDraw.Draw(img)
    cx, cy = W*0.5, W*0.45
    rx, ry = W*0.175, W*0.155
    tw = W*0.062
    for u in [-0.80, -0.40, 0.0, 0.40, 0.80]:
        x0 = cx + u*rx*0.95; y0 = cy + ry*0.70
        stroke(d, bez((x0,y0), (x0+u*W*0.065, cy+ry*1.60), (x0+u*W*0.135, cy+ry*1.05)), tw, DARK)
    d.ellipse([cx-rx, cy-ry, cx+rx, cy+ry], fill=c3(DARK))
    for ex in (-0.44, 0.44):
        d.ellipse([cx+ex*rx-W*0.022, cy-W*0.098, cx+ex*rx+W*0.022, cy-W*0.026], fill=(206, 250, 92, 255))
    ax, ay = cx, cy + W*0.072
    d.rounded_rectangle([ax-W*0.016, ay-W*0.066, ax+W*0.016, ay+W*0.002], radius=int(W*0.007), fill=(206, 250, 92, 255))
    d.polygon([(ax-W*0.046, ay), (ax+W*0.046, ay), (ax, ay+W*0.052)], fill=(206, 250, 92, 255))
    return save(img, "icon_f_negative")

names = [a(), b(), c(), d_icon(), e(), f()]
print(names)
