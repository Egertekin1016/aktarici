# Aktarıcı · © 2026 Ege Ertekin · GPL-3.0
"""docs/tanitim.gif: telefondan TV'ye yansıtmayı adım adım gösterir. TV'deki ekranlar uygulamanın gerçek görüntüleridir."""
from PIL import Image, ImageDraw, ImageFilter, ImageFont
W, H, K = 720, 760, 2
TOP, BOT = (59, 74, 119), (79, 63, 140)
SLICE, PANEL, TEXT, DIM = (38, 42, 51), (27, 30, 37), (243, 245, 248), (163, 172, 186)
GREEN, AMBER, BLUE, PURPLE, PINK, TEAL, ORANGE = (53, 184, 113), (242, 169, 59), (76, 141, 246), (167, 123, 243), (229, 107, 176), (47, 191, 165), (240, 128, 60)
F = lambda s, b=True: ImageFont.truetype('C:/Windows/Fonts/' + ('seguisb.ttf' if b else 'segoeui.ttf'), round(s))
mix = lambda a, b, t: tuple(round(x + (y - x) * t) for x, y in zip(a, b))
ease = lambda t: 1 - (1 - t) ** 3

def grad(w, h, a, b):
    g = Image.new('RGB', (1, h)); g.putdata([mix(a, b, y / (h - 1)) for y in range(h)]); return g.resize((w, h))
BG = grad(W * K, H * K, TOP, BOT)

def mask(w, h, r):
    m = Image.new('L', (w * 2, h * 2)); ImageDraw.Draw(m).rounded_rectangle([0, 0, w * 2 - 1, h * 2 - 1], r * 2, fill=255); return m.resize((w, h), Image.LANCZOS)
def center(d, x, y, s, f, c): d.text((x, y), s, font=f, fill=c, anchor='mm')

PW, PH = 600, 1200   # telefon ekranı
def tiles(sel=0.0, tap=0.0):
    im = grad(PW, PH, (46, 58, 98), (62, 50, 112)); d = ImageDraw.Draw(im)
    d.text((44, 46), '21:16', font=F(30), fill=TEXT, anchor='lm'); d.rounded_rectangle([500, 34, 550, 58], 7, outline=TEXT, width=3); d.rounded_rectangle([505, 39, 538, 53], 3, fill=TEXT)
    d.text((44, 142), 'Denetim Merkezi', font=F(42), fill=TEXT, anchor='lm')
    def tile(x, y, w, h, s, c, t=0.0):
        g = round(9 * t); d.rounded_rectangle([x - g, y - g, x + w + g, y + h + g], 30, fill=mix(SLICE, c, t))
        cx, cy = x + w / 2, y + h / 2; d.rounded_rectangle([cx - 24, cy - 32, cx + 24, cy - 21], 6, fill=mix(c, (255, 255, 255), t)); center(d, cx, cy + 16, s, F(30), TEXT)
    for i, (s, c) in enumerate([('Wi-Fi', GREEN), ('Bluetooth', TEAL), ('Parlaklık', AMBER), ('Ses', PURPLE), ('El feneri', ORANGE), ('Kamera', PINK)]):
        r = i // 2; tile(40 + i % 2 * 268, 210 + (r + (r > 0)) * 208, 252, 192, s, c)
    tile(40, 418, 520, 192, 'Ekran Yansıtma', BLUE, sel)
    return touch(im, 430, 560, tap)
def touch(im, x, y, a):
    if a <= 0: return im
    o = Image.new('L', im.size); ImageDraw.Draw(o).ellipse([x - 44, y - 44, x + 44, y + 44], fill=round(150 * a)); im.paste((255, 255, 255), (0, 0), o); return im
def devices(sel=0.0, tap=0.0, sub='AirPlay'):
    im = tiles(1).filter(ImageFilter.GaussianBlur(14)); im = Image.blend(im, Image.new('RGB', im.size, (18, 20, 30)), .55); d = ImageDraw.Draw(im)
    d.rounded_rectangle([30, 330, 570, 800], 42, fill=PANEL); d.text((72, 402), 'Ekran Yansıtma', font=F(38), fill=TEXT, anchor='lm')
    g = round(8 * sel)
    d.rounded_rectangle([58 - g, 466 - g, 542 + g, 606 + g], 28, fill=mix(SLICE, GREEN, sel)); d.rounded_rectangle([86, 530, 126, 541], 6, fill=mix(GREEN, (255, 255, 255), sel))
    d.text((152, 518), 'TCL TV', font=F(35), fill=TEXT, anchor='lm'); d.text((152, 562), sub, font=F(25, 0), fill=mix(DIM, (255, 255, 255), sel), anchor='lm')
    d.rounded_rectangle([58, 626, 542, 766], 28, fill=SLICE); d.rounded_rectangle([86, 690, 126, 701], 6, fill=PURPLE)
    d.text((152, 678), 'Mutfak hoparlörü', font=F(35), fill=TEXT, anchor='lm'); d.text((152, 722), 'Ses', font=F(25, 0), fill=DIM, anchor='lm')
    return touch(im, 440, 570, tap)

wait, scene, ask = (Image.open(p).convert('RGB') for p in ('docs/bekleme.png', 'test/sahne.png', 'docs/onay.png'))
def device(screen, w, h, r, rim):
    """Çerçeveli cihaz, saydam zeminde."""
    im = Image.new('RGBA', (w + 2 * rim, h + 2 * rim)); im.paste((14, 16, 20, 255), (0, 0), mask(w + 2 * rim, h + 2 * rim, r + rim))
    im.paste(screen.resize((w, h), Image.LANCZOS), (rim, rim), mask(w, h, r)); return im
def put(base, im, cx, cy, a=1.0, shade=True):
    x, y = round(cx - im.width / 2), round(cy - im.height / 2); al = im.getchannel('A').point(lambda v: round(v * a))
    if shade:
        s = Image.new('L', base.size); s.paste(al.point(lambda v: round(v * .42)), (x, y + 14)); base.paste((14, 12, 34), (0, 0), s.filter(ImageFilter.GaussianBlur(20)))
    base.paste(im.convert('RGB'), (x, y), al)
def caption(im, s): center(ImageDraw.Draw(im), W * K / 2, 729 * K, s, F(22 * K), (255, 255, 255))
def phone(screen, w): return device(screen, w, round(w * PH / PW), round(w * .115), round(w * .032))
def tv(base, screen, a=1.0, dy=0):
    cx, cy = W * K / 2, 214 * K + dy; w, h = 616 * K, round(616 * K * 9 / 16)
    foot = Image.new('RGBA', (300 * K, 30 * K)); d = ImageDraw.Draw(foot); d.rectangle([140 * K, 0, 160 * K, 22 * K], fill=(14, 16, 20, 255)); d.rounded_rectangle([75 * K, 18 * K, 225 * K, 25 * K], 4 * K, fill=(14, 16, 20, 255))
    put(base, foot, cx, cy + h / 2 + 19 * K, a, False); put(base, device(screen, w, h, 8 * K, 5 * K), cx, cy, a)

frames, times = [], []
def add(im, ms): frames.append(im.resize((W, H), Image.LANCZOS)); times.append(ms)
def big(screen, cap, ms):
    im = BG.copy(); put(im, phone(screen, 316 * K), W * K / 2, 352 * K); caption(im, cap); add(im, ms)
def both(tvs, ph, land, cap, ms, t=1.0):
    """t: büyük telefondan TV'li sahneye geçiş; land: telefonun yan dönmesi."""
    im = BG.copy()
    if t > 0: tv(im, tvs, min(1, t * 1.2), round((1 - t) * -60 * K))
    w = round((316 + (124 - 316) * t) * K)
    p = phone(ph, w)
    if land: p = p.rotate(90 * land, expand=True, resample=Image.BICUBIC)
    put(im, p, W * K / 2, (352 + (556 - 352) * t) * K); caption(im, cap); add(im, ms)

upright = lambda im: im.resize((PH, PW), Image.LANCZOS).rotate(-90, expand=True)   # yan duran telefonun ekranı
C1, C2, C3, C4 = "1. Ekran Yansıtma'ya dokun", "2. TV'yi seç", '3. Telefonun ekranı TV\'de', '4. Başkası bağlanırsa TV sorar'
big(tiles(), C1, 1100)
for t in (.4, .8): big(tiles(t, t), C1, 50)
big(tiles(1, 1), C1, 650)
big(devices(), C2, 900)
for t in (.4, .8): big(devices(t, t), C2, 50)
big(devices(1, 1, 'Bağlanıyor…'), C2, 700)
dev = devices(1, 0, 'Bağlandı'); video = upright(scene)
for i in range(1, 8): both(wait, dev, 0, C3, 45, ease(i / 7))
both(wait, dev, 0, C3, 450)
for i in range(1, 7):
    t = ease(i / 6); both(Image.blend(wait, scene, t), Image.blend(dev, video, t), t, C3, 50)
both(scene, video, 1, C3, 2100)
for t in (.35, .7): both(Image.blend(scene, ask, t), video, 1, C4, 60)
both(ask, video, 1, C4, 2500)

strip = Image.new('RGB', (W, H * 6)); pick = [0, 3, 7, len(frames) - 11, len(frames) - 4, len(frames) - 1]
for i, k in enumerate(pick): strip.paste(frames[k], (0, H * i))
keep = [GREEN, AMBER, BLUE, PURPLE, PINK, TEAL, ORANGE, (242, 60, 60), (250, 178, 80), TEXT, DIM, SLICE, PANEL, (255, 255, 255), (232, 90, 90), (150, 156, 170)]   # vurgu renkleri palette kaybolmasın
base = strip.quantize(255 - len(keep), method=Image.MEDIANCUT).getpalette()[:3 * (255 - len(keep))]
pal = Image.new('P', (1, 1)); pal.putpalette(base + [v for c in keep for v in c] + [0, 0, 0])
q = [f.quantize(palette=pal, dither=Image.FLOYDSTEINBERG) for f in frames]
q[0].save('docs/tanitim.gif', save_all=True, append_images=q[1:], duration=times, loop=0, optimize=True, disposal=1)
import os
print(len(frames), 'kare', sum(times) / 1000, 'sn', os.path.getsize('docs/tanitim.gif') // 1024, 'KB')
