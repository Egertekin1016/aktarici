/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;
import java.nio.file.*;
import java.util.*;
public class CryptoTest {
    static void eq(String what, Object a, Object b) { if (!a.equals(b)) throw new AssertionError(what + "\n beklenen " + a + "\n gelen    " + b); System.out.println("OK  " + what); }
    public static void main(String[] a) throws Exception {
        FairPlay.load(Files.newInputStream(Paths.get("assets/fp.bin")));
        eq("Mühür", "Bu uygulamayı Ege Ertekin yaptı. Aktarıcı, 2026.", Signature.maker());
        eq("Veri dosyasındaki mühür", Signature.maker(), FairPlay.maker);
        int n = 0, bad = 0;
        for (String l : Files.readAllLines(Paths.get(a[0]))) {
            String[] p = l.split(" "); n++;
            if (!Util.hex(FairPlay.decrypt(Util.unhex(p[0]), Util.unhex(p[1]))).equals(p[2])) bad++;
        }
        eq("FairPlay " + n + " vektor, C ile ayni", 0, bad);
        // RFC 7748
        eq("X25519", "c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552", Util.hex(Crypto.x25519(
            Util.unhex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"), Util.unhex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c"))));
        // RFC 8032
        byte[] seed = Util.unhex("4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb"), pub = Crypto.ed25519Public(seed);
        eq("Ed25519 acik anahtar", "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c", Util.hex(pub));
        eq("Ed25519 imza", "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00",
            Util.hex(Crypto.ed25519Sign(seed, pub, new byte[] {0x72})));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", -5L); m.put("s", "Salon TV İ"); m.put("d", 1 / 60.0); m.put("b", true); m.put("big", 0x5A7FFEE6L); m.put("l", Arrays.asList(1L, "x", 70000L));
        eq("bplist gidis-donus", m, BPlist.parseDict(BPlist.write(m)));
        if (a.length > 1) Files.write(Paths.get(a[1]), BPlist.write(m));
        long ns = 123456789012345L; eq("NTP cevrimi", true, Math.abs(Util.ntpToNanos(Util.nanosToNtp(ns)) - ns) < 3);
    }
}
