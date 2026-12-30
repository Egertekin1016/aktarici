# Aktarıcı · © 2026 Ege Ertekin · GPL-3.0
"""Simge ve TV banner'ini harici kutuphane olmadan PNG olarak cizer."""
import struct, zlib
def png(path, w, h, px):
    raw = b''.join(b'\0' + b''.join(bytes(px(x, y)) for x in range(w)) for y in range(h))
    c = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    open(path, 'wb').write(b'\x89PNG\r\n\x1a\n' + c(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + c(b'tEXt', b'Author\0Ege Ertekin') + c(b'IDAT', zlib.compress(raw, 9)) + c(b'IEND', b''))
TOP, BOT, DARK, TEXT, BLUE = (59, 74, 119), (79, 63, 140), (32, 35, 41), (243, 245, 248), (76, 141, 246)
COL = [(53, 184, 113), (242, 169, 59), (229, 107, 176)]
def rounded(u, v, w, h, r):
    x, y = max(abs(u) - w + r, 0), max(abs(v) - h + r, 0); return abs(u) <= w and abs(v) <= h and x * x + y * y <= r * r
def art(h, cx, cy, s):
    """Mavi-mor gecis ustunde koyu ekran, renkli cizgiler ve yansitma ucgeni. 3x3 ornekleme."""
    def one(x, y):
        t = y / h; u, v = (x - cx) / s, (y - cy) / s
        if .12 < v < .72 and abs(u) < (v - .12) * .85: return BLUE
        for k in range(3):
            if rounded(u - (k - 1) * .36, v + .3, .13, .045, .045): return COL[k]
        if rounded(u, v + .08, .92, .56, .14) and not (v > .02 and abs(u) < (v + .02) * .85): return DARK
        return tuple(a + (b - a) * t for a, b in zip(TOP, BOT))
    def f(x, y):
        p = [one(x + (i + .5) / 3, y + (j + .5) / 3) for i in range(3) for j in range(3)]
        return [round(sum(c[k] for c in p) / 9) for k in range(3)]
    return f
png('res/drawable/icon.png', 192, 192, art(192, 96, 94, 78))
png('res/drawable/banner.png', 320, 180, art(180, 160, 88, 84))
