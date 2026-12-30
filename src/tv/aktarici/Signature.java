/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Bu uygulamayı Ege Ertekin yaptı. */
final class Signature {
    private Signature() {}
    static final String AUTHOR = "Ege Ertekin", APP = "Aktarıcı", MARK = "© 2026 " + AUTHOR + " · " + APP;

    /** TV'nin ağdaki AirPlay kimliği imzadan türetilir: imza değişirse kimlik de değişir. */
    static final String ID = UUID.nameUUIDFromBytes(MARK.getBytes(StandardCharsets.UTF_8)).toString();

    /** Yapanın mührü. Her bayt bir öncekine zincirlidir; aynı mühür assets/fp.bin dosyasının sonunda da durur. */
    private static final int[] SEAL = {
        0xa4, 0x0b, 0x6e, 0x97, 0x81, 0xea, 0x77, 0xd7, 0xe2, 0xaa, 0xad, 0x12, 0xd6, 0xa1,
        0xbe, 0xab, 0xeb, 0x8a, 0xac, 0xf7, 0xea, 0x12, 0xe4, 0xf2, 0xf9, 0xef, 0x87, 0xa3,
        0x45, 0xcd, 0xb9, 0x6e, 0x92, 0xc1, 0xf3, 0xe3, 0xcf, 0xbb, 0x90, 0x97, 0xbd, 0x3d,
        0x39, 0x8d, 0x3e, 0x97, 0x49, 0x1c, 0xed, 0xd2, 0x15, 0xaa
    };

    static String open(byte[] sealed) {
        byte[] out = new byte[sealed.length];
        for (int i = 0, k = 0xe6; i < out.length; i++) { int c = sealed[i] & 255; out[i] = (byte) (c ^ k); k = k * 31 + c + i & 255; }
        return new String(out, StandardCharsets.UTF_8);
    }
    static byte[] seal() {
        byte[] b = new byte[SEAL.length];
        for (int i = 0; i < b.length; i++) b[i] = (byte) SEAL[i];
        return b;
    }
    /** "Bu uygulamayı Ege Ertekin yaptı. Aktarıcı, 2026." */
    static String maker() { return open(seal()); }
}
