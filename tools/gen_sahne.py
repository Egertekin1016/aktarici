# Aktarıcı · © 2026 Ege Ertekin · GPL-3.0
"""README görselleri için video oynatıcı görünümünde özgün bir manzara çizer. Gerekenler: Pillow, numpy."""
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
W, H, HZ = 1920, 1080, 640  # HZ: ufuk
rng = np.random.default_rng(16)
yy, xx = np.mgrid[0:H, 0:W].astype(float)

def ramp(t, stops):
    p, c = zip(*stops); return np.stack([np.interp(t, p, [k[i] for k in c]) for i in range(3)], -1)
def noise(w, h, cells):
    n = rng.random((cells[1], cells[0]))
    return np.asarray(Image.fromarray((n * 255).astype('uint8')).resize((w, h), Image.BICUBIC)) / 255.0

SX, SY = 1330, 520
sky = ramp(yy / HZ, [(0, (38, 44, 92)), (.35, (96, 74, 138)), (.65, (222, 122, 118)), (.88, (255, 184, 120)), (1, (255, 214, 158))])
d = np.hypot(xx - SX, (yy - SY) * 1.05)
sky += np.exp(-(d / 330) ** 2)[..., None] * np.array([70, 52, 18]) + np.exp(-(d / 95) ** 2)[..., None] * np.array([60, 60, 60])
cl = sum(noise(W, H, c) * a for c, a in [((7, 22), .5), ((16, 50), .3), ((40, 110), .2)])   # yatay uzanan bulutlar
m = np.clip((cl - .52) * 4.2, 0, 1) * np.clip(1 - np.abs(yy - 270) / 300, 0, 1)
sky = sky * (1 - m[..., None] * .55) + ramp(yy / HZ, [(0, (120, 100, 160)), (.6, (255, 170, 150)), (1, (255, 226, 190))]) * m[..., None] * .55
img = np.clip(sky, 0, 255)
img[d < 47] = (255, 246, 222)

def ridge(base, amp, seed):
    r = np.random.default_rng(seed); x = np.arange(W); y = np.zeros(W)
    for o in range(7):
        k = 3 * 2 ** o + 1; y += np.interp(x, np.linspace(0, W, k), r.random(k)) * amp / 1.8 ** o
    return base - y
for base, amp, seed, col in [(690, 210, 5, (146, 100, 142)), (705, 170, 11, (98, 74, 122)), (690, 95, 23, (56, 50, 92))]:
    y = ridge(base, amp, seed)[None, :]; a = np.clip(yy - y, 0, 1)[..., None]
    haze = np.clip((yy - y) / 170, 0, 1)[..., None] * .38
    img = img * (1 - a) + (np.array(col) * (1 - haze) + np.array((236, 160, 142)) * haze) * a

# göl: üst yarının dalgalı yansıması
depth = np.clip((yy - HZ) / (H - HZ), 0, 1)
off = (noise(W, H, (30, 260)) - .5) * (6 + 70 * depth)
sy = np.clip(HZ - (yy - HZ) * 1.25 + off * .5, 0, HZ - 1).astype(int); sx = np.clip(xx + off, 0, W - 1).astype(int)
water = img[sy, sx] * (.80 - .38 * depth)[..., None] + np.array((22, 26, 58)) * (.18 + .3 * depth)[..., None]
glit = np.clip(noise(W, H, (150, 300)) - .60, 0, 1) * 4 * np.exp(-((xx - SX) / (60 + 190 * depth)) ** 2)
water += glit[..., None] * np.array((255, 196, 130))
img = np.where((yy >= HZ)[..., None], water, img)
im = Image.fromarray(np.clip(img, 0, 255).astype('uint8')).filter(ImageFilter.GaussianBlur(.7))

# ön plan: iki kıyıda çamlar
fg = Image.new('RGBA', (W * 2, H * 2)); g = ImageDraw.Draw(fg); DARK = (17, 18, 38, 255)
def pine(x, y, h):
    for i in range(11):
        t = i / 11; w = h * (.05 + .19 * t) * rng.uniform(.85, 1.12); ty = y - h + h * .9 * t
        g.polygon([(x, ty - h * .07), (x - w, ty + h * .12), (x, ty + h * .08), (x + w, ty + h * .12)], fill=DARK)
    g.rectangle([x - h * .012, y - h * .12, x + h * .012, y + 20], fill=DARK)
for side in (0, 1):
    X = lambda v: (v if side == 0 else W - v) * 2
    edge = [(X(-10), 2 * H)] + [(X(v), 2 * (H - (230 if side == 0 else 180) * max(0, 1 - v / 560) ** .8 - rng.uniform(0, 7))) for v in range(-10, 561, 14)] + [(X(560), 2 * H)]
    g.polygon(edge, fill=DARK)
    for v, h in ([(20, 640), (95, 500), (165, 570), (240, 400), (310, 300), (380, 210)] if side == 0 else [(15, 520), (90, 400), (170, 300), (245, 230)]):
        base = H - (230 if side == 0 else 180) * (1 - v / 560) ** .8; pine(X(v), 2 * base + 14, h * 2)
im.paste(fg.resize((W, H), Image.LANCZOS), (0, 0), fg.resize((W, H), Image.LANCZOS))

# oynatıcı
a = np.zeros((H, W)); a[:210] = np.linspace(.62, 0, 210)[:, None]; a[-250:] = np.linspace(0, .74, 250)[:, None]
im = Image.composite(Image.new('RGB', (W, H)), im, Image.fromarray((a * 255).astype('uint8')))
S = 3; ui = Image.new('RGBA', (W * S, H * S)); q = ImageDraw.Draw(ui); WH = (255, 255, 255, 255)
F = lambda n, s: ImageFont.truetype('C:/Windows/Fonts/' + n, s * S)
R = lambda *b, **k: q.rounded_rectangle([v * S for v in b], **k)
P = lambda pts: q.polygon([(x * S, y * S) for x, y in pts], fill=WH)
q.ellipse([v * S for v in (56, 44, 120, 108)], fill=(242, 169, 59, 255)); q.text((88 * S, 75 * S), 'D', font=F('seguisb.ttf', 34), fill=WH, anchor='mm')
q.text((142 * S, 40 * S), 'Göl kıyısında gün batımı', font=F('seguisb.ttf', 34), fill=WH)
q.text((142 * S, 82 * S), 'Doğa Günlüğü', font=F('segoeui.ttf', 23), fill=(220, 224, 232, 255))
R(56, 1006, 1864, 1011, radius=3 * S, fill=(255, 255, 255, 85)); R(56, 1006, 1080, 1011, radius=3 * S, fill=(255, 255, 255, 130)); R(56, 1006, 706, 1011, radius=3 * S, fill=(242, 60, 60, 255))
q.ellipse([v * S for v in (697, 999, 716, 1018)], fill=(242, 60, 60, 255))
R(62, 1032, 70, 1060, radius=2 * S, fill=WH); R(77, 1032, 85, 1060, radius=2 * S, fill=WH)
P([(116, 1032), (138, 1046), (116, 1060)]); R(140, 1032, 144, 1060, radius=S, fill=WH)
P([(176, 1040), (184, 1040), (195, 1031), (195, 1061), (184, 1052), (176, 1052)])
for r in (10, 18): q.arc([v * S for v in (195 - r, 1046 - r, 195 + r, 1046 + r)], -48, 48, fill=WH, width=3 * S)
q.text((236 * S, 1046 * S), '3:07 / 8:42', font=F('segoeui.ttf', 22), fill=WH, anchor='lm')
R(1716, 1034, 1746, 1058, radius=4 * S, outline=WH, width=3 * S); R(1721, 1049, 1730, 1052, radius=S, fill=WH); R(1733, 1049, 1741, 1052, radius=S, fill=WH)
q.text((1782 * S, 1046 * S), 'HD', font=F('seguisb.ttf', 21), fill=WH, anchor='mm')
for x, y, dx, dy in ((1824, 1034, 1, 1), (1852, 1034, -1, 1), (1824, 1058, 1, -1), (1852, 1058, -1, -1)): q.line([((x + 9 * dx) * S, y * S), (x * S, y * S), (x * S, (y + 8 * dy) * S)], fill=WH, width=3 * S)
u = ui.resize((W, H), Image.LANCZOS); im.paste(u, (0, 0), u)
im.save('test/sahne.png', optimize=True)
