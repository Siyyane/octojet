from PIL import Image, ImageDraw, ImageFont
import os
OUT = "/root/workspace/octojet-kmp/icon-design"
names = [("icon_a_octo","A 章鱼下载"),("icon_b_orbit","B 轨道 O"),("icon_c_arc","C 下载环"),
         ("icon_d_glass","D 玻璃 O"),("icon_e_jet","E 喷射 O"),("icon_f_negative","F 负空间")]
tile, pad, gap = 360, 28, 26
cols, rows = 3, 2
w = pad*2 + cols*tile + (cols-1)*gap
h = pad*2 + rows*(tile+34) + (rows-1)*gap
sheet = Image.new("RGB", (w, h), (16, 18, 22))
d = ImageDraw.Draw(sheet)
try:
    font = ImageFont.truetype("/system/fonts/NotoSansCJK-Regular.ttc", 21)
except Exception:
    font = ImageFont.load_default()
for i,(n,label) in enumerate(names):
    r, c = divmod(i, cols)
    x = pad + c*(tile+gap); y = pad + r*(tile+34+gap)
    ic = Image.open(os.path.join(OUT, n+".png")).convert("RGBA").resize((tile, tile), Image.LANCZOS)
    sheet.paste(ic, (x, y), ic)
    tw = d.textlength(label, font=font)
    d.text((x + (tile-tw)/2, y + tile + 6), label, font=font, fill=(190, 200, 210))
sheet.save(os.path.join(OUT, "icon-sheet.png"))
print(os.path.join(OUT, "icon-sheet.png"), sheet.size)
