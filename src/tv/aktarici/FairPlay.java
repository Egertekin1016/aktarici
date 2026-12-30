/* playfair ve UxPlay kodundan Java'ya aktarıldı (GPL-3.0, bkz. third_party/playfair).
 * Java aktarımı: Aktarıcı · © 2026 Ege Ertekin */
package tv.aktarici;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/** FairPlay (SAP v3) el sikismasi ve anahtar cozme. playfair C kodunun Java karsiligi (GPL-3.0). */
final class FairPlay {
    private static byte[] messageKey, messageIv, zKey, xKey, tKey, s1, s2, s3, s4, s10;
    private static int[] s5, s6, s7, s8, s9;

    /** Veri dosyasının sonundaki mühür: uygulamayı yapan. */
    static String maker = "";
    private byte[] keyMessage;

    static synchronized void load(InputStream raw) throws IOException {
        if (s9 != null) { raw.close(); return; }
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw))) {
            messageKey = bytes(in, 576); messageIv = bytes(in, 64);
            zKey = bytes(in, 16); xKey = bytes(in, 16); tKey = bytes(in, 16);
            s1 = bytes(in, 10240); s2 = bytes(in, 36864); s3 = bytes(in, 4096);
            s4 = bytes(in, 36864); s10 = bytes(in, 4096);
            s5 = ints(in, 256); s6 = ints(in, 256); s7 = ints(in, 256); s8 = ints(in, 256);
            s9 = ints(in, 1024);
            maker = Signature.open(bytes(in, in.readUnsignedByte()));
        }
    }
    private static byte[] bytes(DataInputStream in, int n) throws IOException { byte[] b = new byte[n]; in.readFully(b); return b; }
    private static int[] ints(DataInputStream in, int n) throws IOException { int[] a = new int[n]; for (int i = 0; i < n; i++) a[i] = in.readInt(); return a; }

    /** 16 baytlik istek -> 142 baytlik cevap, 164 baytlik istek -> 32 baytlik cevap. Desteklenmiyorsa null. */
    byte[] setup(byte[] req) {
        if (req.length == 16 && req[4] == 3 && req[14] >= 0 && req[14] < 4) {
            return Util.unhex(FairPlayReplies.REPLY[req[14]]);
        }
        if (req.length == 164 && req[4] == 3 && req[12] >= 0 && req[12] < 4) {
            keyMessage = req.clone();
            byte[] res = new byte[32];
            System.arraycopy(Util.unhex("46504c590301040000000014"), 0, res, 0, 12);
            System.arraycopy(req, 144, res, 12, 20);
            return res;
        }
        return null;
    }

    byte[] decryptKey(byte[] ekey) {
        if (keyMessage == null || ekey.length != 72) return null;
        return decrypt(keyMessage, ekey);
    }

    static byte[] decrypt(byte[] message, byte[] cipher) {
        int[][] ks = keySchedule(sessionKey(message), 0);
        byte[] block = new byte[16];
        for (int i = 0; i < 16; i++) block[i] = (byte) (cipher[56 + i] ^ zKey[i]);
        cycle(block, ks);
        for (int i = 0; i < 16; i++) block[i] ^= cipher[16 + i] ^ xKey[i] ^ zKey[i];
        return block;
    }

    private static int le(byte[] b, int o) { return (b[o] & 255) | (b[o+1] & 255) << 8 | (b[o+2] & 255) << 16 | b[o+3] << 24; }
    private static void putLe(byte[] b, int o, int v) { b[o] = (byte) v; b[o+1] = (byte) (v >> 8); b[o+2] = (byte) (v >> 16); b[o+3] = (byte) (v >> 24); }

    private static final int[] MANGLE = {1, 2, 4, 8, 0x10, 0x20, 0x40, 0x80, 0x1b, 0x36, 0x6c};

    private static int[][] keySchedule(byte[] key, int off) {
        int[][] ks = new int[11][4];
        byte[] b = new byte[16];
        for (int i = 0; i < 16; i++) b[i] = (byte) (key[off + i] ^ tKey[i]);
        int ti = 0;
        for (int r = 0; r < 11; r++) {
            ks[r][0] = le(b, 0);
            b[0] ^= t1(ti++, b[13]) ^ MANGLE[r];
            b[1] ^= t1(ti++, b[14]);
            b[2] ^= t1(ti++, b[15]);
            b[3] ^= t1(ti++, b[12]);
            ks[r][1] = le(b, 4);
            for (int i = 4; i < 8; i++) b[i] ^= b[i - 4];
            ks[r][2] = le(b, 8);
            for (int i = 8; i < 12; i++) b[i] ^= b[i - 4];
            ks[r][3] = le(b, 12);
            for (int i = 12; i < 16; i++) b[i] ^= b[i - 4];
        }
        return ks;
    }
    private static byte t1(int i, byte x) { return s1[((31 * i) % 0x28 << 8) + (x & 255)]; }

    /** Ters satir kaydirma: her cikis baytinin hangi giris baytindan geldigi. */
    private static final int[] SHIFT = {0, 13, 10, 7, 4, 1, 14, 11, 8, 5, 2, 15, 12, 9, 6, 3};

    /** Orijinaldeki permute_block_1; duz satir kaydirmadan farkli tablolar kullandigi icin ayri. */
    private static void permute1(byte[] b) {
        byte[] o = b.clone();
        for (int i = 0; i < 16; i++) b[i] = s3[P1_TABLE[i] + (o[SHIFT[i]] & 255)];
    }
    private static final int[] P1_TABLE = {0x0, 0x500, 0xa00, 0xf00, 0x400, 0x900, 0xe00, 0x300, 0x800, 0xd00, 0x200, 0x700, 0xc00, 0x100, 0x600, 0xb00};

    private static void permute2(byte[] b, int round) {
        byte[] o = b.clone();
        for (int i = 0; i < 16; i++) b[i] = s4[((71 * (round * 16 + i)) % 144 << 8) + (o[SHIFT[i]] & 255)];
    }

    private static void cycle(byte[] b, int[][] ks) {
        for (int i = 0; i < 4; i++) putLe(b, i * 4, le(b, i * 4) ^ ks[10][i]);
        permute1(b);
        for (int r = 0; r < 9; r++) {
            for (int i = 0; i < 4; i++) {
                int x = le(b, i * 4) ^ ks[9 - r][i];
                putLe(b, i * 4, s8[x & 255] ^ s7[x >> 8 & 255] ^ s6[x >> 16 & 255] ^ s5[x >>> 24]);
            }
            permute2(b, 8 - r);
        }
        for (int i = 0; i < 4; i++) putLe(b, i * 4, le(b, i * 4) ^ ks[0][i]);
    }

    private static byte[] decryptMessage(byte[] m) {
        int mode = m[12];
        byte[] out = new byte[128], b = new byte[16];
        for (int i = 0; i < 8; i++) {
            int src = mode == 3 ? 0x80 - 0x10 * i : 0x10 * (i + 1);
            System.arraycopy(m, src, b, 0, 16);
            for (int j = 0; j < 9; j++) {
                int base = 0x80 - 0x10 * j;
                byte[] o = b.clone();
                for (int k = 0; k < 16; k++)
                    b[k] = (byte) (s2[((97 * (base + k)) % 144 << 8) + (o[SHIFT[k]] & 255)] ^ messageKey[mode * 144 + base + k]);
                for (int k = 0; k < 16; k += 4)
                    putLe(b, k, s9[b[k] & 255] ^ s9[0x100 + (b[k+1] & 255)] ^ s9[0x200 + (b[k+2] & 255)] ^ s9[0x300 + (b[k+3] & 255)]);
            }
            byte[] o = b.clone();
            for (int k = 0; k < 16; k++) b[k] = s10[(k << 8) + (o[SHIFT[k]] & 255)];
            int dst = mode == 3 ? 0x70 - 0x10 * i : 0x10 * i;
            for (int k = 0; k < 16; k++) {
                byte prev = dst == 0 ? messageIv[mode * 16 + k] : m[dst + k];
                out[dst + k] = (byte) (b[k] ^ prev);
            }
        }
        return out;
    }

    private static final String INITIAL_KEY = "dcdcf3b90b74dcfb867ff76016729051";
    private static final String SOURCE1 = "fa9cad4d4b68268c7ff38899de922e951e";
    private static final String SOURCE2 = "ec4e275efdf2e83097ae70fbe0003f1c39800000000000000000000000000000000000000000001009000000000000";
    private static final String DEFAULT_SAP = "0001cc342a5e5b1a6773c20e21b8224df862481864ef810aae2e3703c8819c23539de5f5d749bc5b7a266c496283ce7f03937ae1f616de0c15ff338ccaffb09eaabbe40f5d5f558fb97f1731f8f7da60a0ec6579c33ea98312c3b67135a6694ff82305d9ba5c615fa254d2b1834583cee42d4426c835a7a5f6c8421c0da3f1c7";

    private static byte[] sessionKey(byte[] message) {
        byte[] sap = new byte[320];
        System.arraycopy(Util.unhex(SOURCE1), 0, sap, 0, 0x11);
        System.arraycopy(decryptMessage(message), 0, sap, 0x11, 0x80);
        System.arraycopy(Util.unhex(DEFAULT_SAP), 0, sap, 0x91, 0x80);
        System.arraycopy(Util.unhex(SOURCE2), 0, sap, 0x111, 0x2f);
        byte[] key = Util.unhex(INITIAL_KEY);
        for (int r = 0; r < 5; r++) {
            int[] md5 = modifiedMd5(sap, r * 64, key);
            byte[] h = sapHash(sap, r * 64);
            for (int i = 0; i < 4; i++) putLe(key, i * 4, le(h, i * 4) + md5[i]);
        }
        byte[] out = new byte[16];
        for (int i = 0; i < 16; i++) out[i] = (byte) (key[i ^ 3] ^ 121);
        return out;
    }

    private static final int[] ROT = {7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21};

    private static int[] modifiedMd5(byte[] in, int off, byte[] key) {
        int[] w = new int[16];
        for (int i = 0; i < 16; i++) w[i] = Integer.reverseBytes(le(in, off + i * 4));
        int a = le(key, 0), b = le(key, 4), c = le(key, 8), d = le(key, 12);
        for (int i = 0; i < 64; i++) {
            int j, f;
            if (i < 16) { j = i; f = (b & c) | (~b & d); }
            else if (i < 32) { j = (5 * i + 1) % 16; f = (b & d) | (c & ~d); }
            else if (i < 48) { j = (3 * i + 5) % 16; f = b ^ c ^ d; }
            else { j = 7 * i % 16; f = c ^ (b | ~d); }
            int k = (int) (long) (4294967296.0 * Math.abs(StrictMath.sin(i + 1)));
            int z = Integer.rotateLeft(a + w[j] + k + f, ROT[(i >> 4) * 4 + (i & 3)]) + b;
            a = d; d = c; c = b; b = z;
            if (i == 31) {
                swap(w, a & 15, b & 15);
                swap(w, c & 15, d & 15);
                swap(w, a >> 4 & 15, b >> 4 & 15);
                swap(w, a >> 8 & 15, b >> 8 & 15);
                swap(w, a >> 12 & 15, b >> 12 & 15);
            }
        }
        return new int[] {le(key, 0) + a, le(key, 4) + b, le(key, 8) + c, le(key, 12) + d};
    }
    private static void swap(int[] w, int i, int j) { int t = w[i]; w[i] = w[j]; w[j] = t; }

    private static int[] unsigned(String hex) {
        byte[] b = Util.unhex(hex); int[] r = new int[b.length];
        for (int i = 0; i < b.length; i++) r[i] = b[i] & 255;
        return r;
    }
    private static final int[] I0 = {18, 22, 23, 0, 5, 19, 32, 31, 10, 21, 30};

    private static byte[] sapHash(byte[] in, int off) {
        int[] b0 = unsigned("965fc653f846cc18dfbeb2f838d7ec2203d1208f");
        int[] b1 = new int[210];
        int[] b2 = unsigned("4354627a18c3d6b39a56f61c143f0c1d3b3683b139514aaa093efe44afdec3209d423a");
        int[] b3 = new int[132];
        int[] b4 = unsigned("ed25d1bbbc279f02a2a911000cb352c0bde31b49c7");
        for (int i = 0; i < 210; i++) b1[i] = in[off + ((i % 64) ^ 3)] & 255;
        for (int i = 0; i < 840; i++) {
            int x = b1[Integer.remainderUnsigned(i - 155, 210)], y = b1[Integer.remainderUnsigned(i - 57, 210)];
            int z = b1[Integer.remainderUnsigned(i - 13, 210)], w = b1[i % 210];
            b1[i % 210] = (Garble.rol8(y, 5) + (Garble.rol8(z, 3) ^ w) - Garble.rol8(x, 7)) & 255;
        }
        Garble.garble(b0, b1, b2, b3, b4);
        int[] o = new int[16];
        java.util.Arrays.fill(o, 0xe1);
        for (int i = 0; i < 11; i++) o[i] = i == 3 ? 0x3d : (o[i] + b3[I0[i] * 4]) & 255;
        for (int i = 0; i < 20; i++) o[i % 16] ^= b0[i];
        for (int i = 0; i < 35; i++) o[i % 16] ^= b2[i];
        for (int i = 0; i < 210; i++) o[i % 16] ^= b1[i];
        for (int j = 0; j < 16; j++)
            for (int i = 0; i < 16; i++)
                o[i] = Garble.rol8(o[(i - 7) & 15], 1) ^ o[i] ^ Garble.rol8(o[(i - 37) & 15], 6) ^ Garble.rol8(o[(i - 177) & 15], 5);
        byte[] r = new byte[16];
        for (int i = 0; i < 16; i++) r[i] = (byte) o[i];
        return r;
    }
}
