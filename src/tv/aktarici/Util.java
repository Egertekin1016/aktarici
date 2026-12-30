/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

final class Util {
    private Util() {}
    /** Thread'in bitmesini bekler; boylece eski oturum yenisinin oynaticisina dokunamaz. */
    static void join(Thread t) {
        if (t == null || t == Thread.currentThread()) return;
        try { t.join(1500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    static byte[] unhex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }
    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }
    static byte[] concat(byte[]... parts) {
        int n = 0; for (byte[] p : parts) n += p.length;
        byte[] r = new byte[n]; n = 0;
        for (byte[] p : parts) { System.arraycopy(p, 0, r, n, p.length); n += p.length; }
        return r;
    }
    static int be16(byte[] b, int o) { return (b[o] & 255) << 8 | (b[o+1] & 255); }
    static int be32(byte[] b, int o) { return be16(b, o) << 16 | be16(b, o + 2); }
    static long be64(byte[] b, int o) { return (long) be32(b, o) << 32 | be32(b, o + 4) & 0xffffffffL; }
    static int le32(byte[] b, int o) { return Integer.reverseBytes(be32(b, o)); }
    static long le64(byte[] b, int o) { return Long.reverseBytes(be64(b, o)); }
    static void putBe32(byte[] b, int o, int v) { b[o] = (byte) (v >> 24); b[o+1] = (byte) (v >> 16); b[o+2] = (byte) (v >> 8); b[o+3] = (byte) v; }

    private static final long EPOCH = 2208988800L; // 1900 -> 1970

    /** 32.32 NTP -> nanosaniye. Apple bazi paketlerde 1900 farkini ekliyor, bazilarinda eklemiyor; ikisi de ayni saate iner. */
    static long ntpToNanos(long ntp) {
        long sec = ntp >>> 32;
        if (sec >= EPOCH) sec -= EPOCH;
        return sec * 1000000000L + ((ntp & 0xffffffffL) * 1000000000L >>> 32);
    }
    static long nanosToNtp(long ns) {
        return (ns / 1000000000L + EPOCH) << 32 | ((ns % 1000000000L) << 32) / 1000000000L;
    }
}
