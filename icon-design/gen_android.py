from PIL import Image, ImageDraw, ImageFilter
import math, os

OUT = "/root/workspace/octojet-kmp/composeApp/src/androidMain/res"
LIME = (200, 246, 81)
CYAN = (34, 211, 238)
BG1, BG2 = (24, 30, 40), (9, 12, 16)

K = 4  # 超采样

def bg_gradient(size):
    W = size * K
    g = Image.new("RGBA", (1, W))
    for y in range(W):
        t = y / (W - 1)
        g.putpixel((0, y), tuple(int(BG1[i] + (BG2[i]-BG1[i])*t) for i in range(3)) + (255,))
    return g.resize((W, W))

def draw_ring(img, cx, cy, r, w, steps=1200):
    d = ImageDraw.Draw(img)
    for i in range(steps):
        t = i / steps
        ang = 360 * t
        mix = math.sin(math.pi * t)      # 首尾同色，无接缝
        rr = int(LIME[0] + (CYAN[0]-LIME[0])*mix)
        gg = int(LIME[1] + (CYAN[1]-LIME[1])*mix)
        bb = int(LIME[2] + (CYAN[2]-LIME[2])*mix)
        d.arc([cx-r, cy-r, cx+r, cy+r], start=ang, end=ang+1.0, fill=(rr, gg, bb, 255), width=int(w))
    # 玻璃高光
    d.arc([cx-r+w*0.42, cy-r+w*0.42, cx+r-w*0.42, cy+r-w*0.42], start=196, end=332,
          fill=(255, 255, 255, 165), width=int(w*0.16))

def foreground(size):
    W = size * K
    img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    cx = cy = W / 2
    r = W * 0.285          # 落在自适应图标安全区内
    draw_ring(img, cx, cy, r, r * 0.40)
    return img.resize((size, size), Image.LANCZOS)

def background(size):
    W = size * K
    img = bg_gradient(size).resize((W, W), Image.LANCZOS)
    glare = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(glare)
    d.ellipse([-W*0.25, -W*0.30, W*0.75, W*0.62], fill=(200, 246, 81, 46))
    d.ellipse([W*0.45, W*0.45, W*1.35, W*1.30], fill=(34, 211, 238, 34))
    glare = glare.filter(ImageFilter.GaussianBlur(W*0.16))
    img.alpha_composite(glare)
    return img.resize((size, size), Image.LANCZOS)

def legacy(size, round_=False):
    W = size * K
    img = bg_gradient(size).resize((W, W), Image.LANCZOS)
    draw_ring(img, W/2, W/2, W*0.29, W*0.29*0.40)
    if round_:
        m = Image.new("L", (W, W), 0)
        ImageDraw.Draw(m).ellipse([0, 0, W-1, W-1], fill=255)
    else:
        m = Image.new("L", (W, W), 0)
        ImageDraw.Draw(m).rounded_rectangle([0, 0, W-1, W-1], radius=int(W*0.235), fill=255)
    out = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    out.paste(img, (0, 0), m)
    return out.resize((size, size), Image.LANCZOS)

densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for name, px in densities.items():
    folder = os.path.join(OUT, f"mipmap-{name}")
    os.makedirs(folder, exist_ok=True)
    legacy(px).save(os.path.join(folder, "ic_launcher.png"))
    legacy(px, True).save(os.path.join(folder, "ic_launcher_round.png"))
    foreground(px).save(os.path.join(folder, "ic_launcher_foreground.png"))
    background(px).save(os.path.join(folder, "ic_launcher_background.png"))
    print("wrote", folder, px)
