/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Eski Android surumlerinde X25519 / Ed25519 olmadigi icin BigInteger ile yazildi (sadece el sikismada kullanilir). */
final class Crypto {
    private Crypto() {}

    static byte[] sha512(byte[]... parts) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-512");
            for (byte[] p : parts) d.update(p);
            return d.digest();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    static byte[] derive(String label, byte[] secret) { return Arrays.copyOf(sha512(label.getBytes(), secret), 16); }

    static Cipher aesCtr(byte[] key, byte[] iv) throws Exception {
        Cipher c = Cipher.getInstance("AES/CTR/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return c;
    }

    // ---- egri aritmetigi ----
    private static final BigInteger ONE = BigInteger.ONE, TWO = BigInteger.valueOf(2);
    private static final BigInteger P = ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger L = ONE.shiftLeft(252).add(new BigInteger("27742317777372353535851937790883648493"));
    private static final BigInteger D = BigInteger.valueOf(-121665).multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P);
    private static final BigInteger D2 = D.shiftLeft(1).mod(P);
    private static final BigInteger BX = new BigInteger("15112221349535400772501151409588531511454012693041857206046113283949847762202");
    private static final BigInteger BY = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P);

    private static BigInteger mul(BigInteger a, BigInteger b) { return a.multiply(b).mod(P); }
    private static BigInteger fromLe(byte[] b) {
        byte[] r = new byte[b.length];
        for (int i = 0; i < b.length; i++) r[i] = b[b.length - 1 - i];
        return new BigInteger(1, r);
    }
    private static byte[] toLe(BigInteger v) {
        byte[] be = v.toByteArray(), r = new byte[32];
        for (int i = 0; i < 32 && i < be.length; i++) r[i] = be[be.length - 1 - i];
        return r;
    }

    static byte[] x25519Base(byte[] scalar) { byte[] u = new byte[32]; u[0] = 9; return x25519(scalar, u); }

    static byte[] x25519(byte[] scalar, byte[] point) {
        byte[] k = scalar.clone(), pt = point.clone();
        k[0] &= (byte) 248; k[31] &= 127; k[31] |= 64; pt[31] &= 127;
        BigInteger e = fromLe(k), x1 = fromLe(pt).mod(P), a24 = BigInteger.valueOf(121665);
        BigInteger x2 = ONE, z2 = BigInteger.ZERO, x3 = x1, z3 = ONE;
        boolean swap = false;
        for (int t = 254; t >= 0; t--) {
            boolean bit = e.testBit(t);
            if (bit != swap) { BigInteger q = x2; x2 = x3; x3 = q; q = z2; z2 = z3; z3 = q; }
            swap = bit;
            BigInteger a = x2.add(z2), aa = mul(a, a), b = x2.subtract(z2), bb = mul(b, b), ee = aa.subtract(bb);
            BigInteger da = mul(x3.subtract(z3), a), cb = mul(x3.add(z3), b);
            BigInteger s = da.add(cb), d = da.subtract(cb);
            x3 = mul(s, s); z3 = mul(x1, mul(d, d));
            x2 = mul(aa, bb); z2 = mul(ee, aa.add(a24.multiply(ee)));
        }
        if (swap) { x2 = x3; z2 = z3; }
        return toLe(mul(x2, z2.modPow(P.subtract(TWO), P)));
    }

    /** k * B, genisletilmis Edwards koordinatlari. */
    private static byte[] edBase(BigInteger k) {
        BigInteger[] r = {BigInteger.ZERO, ONE, ONE, BigInteger.ZERO}, b = {BX, BY, ONE, mul(BX, BY)};
        for (int i = k.bitLength() - 1; i >= 0; i--) { r = edAdd(r, r); if (k.testBit(i)) r = edAdd(r, b); }
        BigInteger zi = r[2].modInverse(P), x = mul(r[0], zi);
        byte[] out = toLe(mul(r[1], zi));
        if (x.testBit(0)) out[31] |= (byte) 128;
        return out;
    }
    private static BigInteger[] edAdd(BigInteger[] p, BigInteger[] q) {
        BigInteger a = mul(p[1].subtract(p[0]), q[1].subtract(q[0])), b = mul(p[1].add(p[0]), q[1].add(q[0]));
        BigInteger c = mul(mul(p[3], D2), q[3]), d = mul(p[2].shiftLeft(1), q[2]);
        BigInteger e = b.subtract(a), f = d.subtract(c), g = d.add(c), h = b.add(a);
        return new BigInteger[] {mul(e, f), mul(g, h), mul(f, g), mul(e, h)};
    }
    private static byte[] edScalar(byte[] h) {
        byte[] a = Arrays.copyOf(h, 32); a[0] &= (byte) 248; a[31] &= 63; a[31] |= 64; return a;
    }
    static byte[] ed25519Public(byte[] seed) { return edBase(fromLe(edScalar(sha512(seed)))); }

    static byte[] ed25519Sign(byte[] seed, byte[] pub, byte[] msg) {
        byte[] h = sha512(seed);
        BigInteger a = fromLe(edScalar(h)), r = fromLe(sha512(Arrays.copyOfRange(h, 32, 64), msg)).mod(L);
        byte[] rp = edBase(r);
        BigInteger s = r.add(fromLe(sha512(rp, pub, msg)).multiply(a)).mod(L);
        return Util.concat(rp, toLe(s));
    }
}
