# Aktarıcı · © 2026 Ege Ertekin · GPL-3.0
"""hand_garble.c -> Garble.java. C'nin int / unsigned int kurallarini birebir korur."""
import re, sys
src = open('third_party/playfair/hand_garble.c', encoding='utf-8').read()
body = src[src.index('void garble('):]
body = body[body.index('{') + 1: body.rindex('}')]
body = re.sub(r'//[^\n]*', '', body)
body = re.sub(r'printf\([^;]*\);', '', body)
TOK = re.compile(r'\s*(0x[0-9a-fA-F]+|\d+|[A-Za-z_]\w*|<<=|>>=|<<|>>|[-+*/%&|^]=|[-+*/%&|^~()\[\],=])')
PREC = {'|': 1, '^': 2, '&': 3, '<<': 4, '>>': 4, '+': 5, '-': 5, '*': 6, '/': 6, '%': 6}
RET = {'rol8': 'i', 'rol8x': 'u', 'weird_ror8': 'u', 'weird_rol8': 'u', 'weird_rol32': 'u'}

class P:
    def __init__(s, text):
        s.t = []; i = 0; text = text.strip()
        while i < len(text):
            m = TOK.match(text, i)
            if not m: raise SyntaxError(text[i:i+40])
            s.t.append(m.group(1)); i = m.end()
        s.i = 0
    def peek(s): return s.t[s.i] if s.i < len(s.t) else None
    def next(s): s.i += 1; return s.t[s.i-1]
    def expect(s, x):
        g = s.next()
        if g != x: raise SyntaxError(f'{x} beklenirken {g}')
    def expr(s, p=1):
        a, ta = s.unary()
        while s.peek() in PREC and PREC[s.peek()] >= p:
            op = s.next(); b, tb = s.expr(PREC[op] + 1)
            t = ta if op in ('<<', '>>') else ('u' if 'u' in (ta, tb) else 'i')
            if t == 'u' and op == '/': a = f'Integer.divideUnsigned({a}, {b})'
            elif t == 'u' and op == '%': a = f'Integer.remainderUnsigned({a}, {b})'
            elif t == 'u' and op == '>>': a = f'({a} >>> {b})'
            else: a = f'({a} {op} {b})'
            ta = t
        return a, ta
    def unary(s):
        k = s.next()
        if k == '(':
            e = s.expr(); s.expect(')'); return e
        if k in '~-':
            e, t = s.unary(); return f'({k}{e})', t
        if k[0].isdigit():
            v = int(k, 0)
            return (f'0x{v:x}' if v > 0x7fffffff else str(v)), ('u' if v > 0x7fffffff else 'i')
        if s.peek() == '(':
            s.next(); a, _ = s.expr(); s.expect(','); b, _ = s.expr(); s.expect(')')
            return f'{k}({a}, {b})', RET[k]
        if s.peek() == '[':
            s.next(); a, _ = s.expr(); s.expect(']'); return f'{k}[{a}]', 'i'
        return k, 'u'

out = []
for st in body.split(';'):
    st = ' '.join(st.split())
    if not st or st.startswith('unsigned int '): continue
    p = P(st); lhs, _ = p.unary(); op = p.next(); rhs, _ = p.expr()
    if p.peek() is not None: raise SyntaxError(st)
    if op != '=': rhs = f'({lhs} {op[0]} {rhs})'
    out.append(f'        {lhs} = {rhs}' + (' & 0xff;' if '[' in lhs else ';'))
java = '''/* playfair ve UxPlay kodundan Java'ya aktarıldı (GPL-3.0, bkz. third_party/playfair).
 * Java aktarımı: Aktarıcı · © 2026 Ege Ertekin */
package tv.aktarici;

/** Otomatik uretildi: tools/gen_garble.py (kaynak: playfair/hand_garble.c, GPL-3.0). Elle degistirmeyin. */
final class Garble {
    private Garble() {}
    static int rol8(int x, int c) { x &= 0xff; return ((x << c) | (x >> (8 - c))) & 0xff; }
    static int rol8x(int x, int c) { x &= 0xff; return (x << c) | (x >> (8 - c)); }
    static int weird_ror8(int x, int c) { x &= 0xff; return c == 0 ? 0 : ((x >> c) & 0xff) | (x << (8 - c)); }
    static int weird_rol8(int x, int c) { x &= 0xff; return c == 0 ? 0 : ((x << c) & 0xff) | (x >> (8 - c)); }
    static int weird_rol32(int x, int c) { x &= 0xff; return c == 0 ? 0 : (x << c) ^ (x >> (8 - c)); }

    static void garble(int[] buffer0, int[] buffer1, int[] buffer2, int[] buffer3, int[] buffer4) {
        int tmp, tmp2, tmp3, A, B, C, D, E, M, J, G, F, H, K, R, S, T, U, V, W, X, Y, Z;
''' + '\n'.join(out) + '\n    }\n}\n'
open('src/tv/aktarici/Garble.java', 'w', encoding='utf-8', newline='\n').write(java)
print(len(out), 'satir cevrildi')
