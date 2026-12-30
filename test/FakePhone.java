/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import android.media.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;

/** iPhone taklidi: app_process ile Android uzerinde calisir. Gercek protokolu, sifrelemeyi ve bozuk ag kosullarini uygular. */
public class FakePhone {
    static long SKEW = 98_765_000_000_000L; // telefon saati TV'ninkinden cok farkli
    static long now() { return System.nanoTime() + SKEW; }
    static long ntp(long ns, boolean epoch) { long v = Util.nanosToNtp(ns); return epoch ? v : v - (2208988800L << 32); }
    static void be64(byte[] b, int o, long v) { Util.putBe32(b, o, (int) (v >>> 32)); Util.putBe32(b, o + 4, (int) v); }
    static class Clip { byte[] sps, pps; List<byte[]> frames = new ArrayList<>(); int w, h; }
    static Socket rtsp; static InputStream in; static int cseq;

    static byte[] call(String method, String path, String type, byte[] body) throws Exception {
        String h = method + " " + path + " RTSP/1.0\r\nCSeq: " + (cseq++) + "\r\n" + (type == null ? "" : "Content-Type: " + type + "\r\n") + "Content-Length: " + body.length + "\r\n\r\n";
        rtsp.getOutputStream().write(Util.concat(h.getBytes(), body));
        StringBuilder s = new StringBuilder(); int c;
        while (!s.toString().endsWith("\r\n\r\n")) { if ((c = in.read()) < 0) throw new EOFException(method); s.append((char) c); }
        String r = s.toString(); if (!r.startsWith("RTSP/1.0 200")) throw new IOException(method + " " + path + " -> " + r);
        int n = Integer.parseInt(r.replaceAll("(?s).*Content-Length: (\\d+).*", "$1")); byte[] b = new byte[n];
        new DataInputStream(in).readFully(b); return b;
    }

    static Clip encode(int w, int h, int count) throws Exception {
        Clip clip = new Clip(); clip.w = w; clip.h = h;
        MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 12_000_000); f.setInteger(MediaFormat.KEY_FRAME_RATE, 60); f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 100);
        MediaCodec c = MediaCodec.createEncoderByType("video/avc"); c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); c.start();
        int[] px = null; // varsa deneme deseni yerine bu resmi yansit
        if (new File("/data/local/tmp/sahne.png").exists()) {
            android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(android.graphics.BitmapFactory.decodeFile("/data/local/tmp/sahne.png"), w, h, true);
            px = new int[w * h]; s.getPixels(px, 0, w, 0, 0, w, h);
        }
        int sent = 0; MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        while (clip.frames.size() < count) {
            int n = sent < count ? c.dequeueInputBuffer(1000) : -1;
            if (n >= 0) {
                Image im = c.getInputImage(n); byte[] row = new byte[w];
                for (int p = 0; p < 3; p++) {
                    Image.Plane pl = im.getPlanes()[p]; ByteBuffer b = pl.getBuffer(); int ps = pl.getPixelStride(), ph = p == 0 ? h : h / 2, pw = p == 0 ? w : w / 2;
                    int bar = (int) ((long) sent * pw / count);
                    for (int y = 0; y < ph; y++) {
                        if (px != null) {
                            for (int x = 0; x < pw; x++) {
                                int c0 = p == 0 ? px[y * w + x] : px[2 * y * w + 2 * x], R = c0 >> 16 & 255, G = c0 >> 8 & 255, B = c0 & 255;
                                b.put(y * pl.getRowStride() + x * ps, (byte) (p == 0 ? 16 + (66 * R + 129 * G + 25 * B >> 8) : p == 1 ? 128 + (-38 * R - 74 * G + 112 * B >> 8) : 128 + (112 * R - 94 * G - 18 * B >> 8)));
                            }
                            continue;
                        }
                        if (ps == 1) { for (int x = 0; x < pw; x++) row[x] = (byte) (p == 0 ? (Math.abs(x - bar) < 20 ? 235 : 40 + 150 * y / ph) : p == 1 ? 90 + 80 * x / pw : 150); b.position(y * pl.getRowStride()); b.put(row, 0, pw); }
                        else for (int x = 0; x < pw; x++) b.put(y * pl.getRowStride() + x * ps, (byte) (p == 1 ? 90 + 80 * x / pw : 150));
                    }
                }
                c.queueInputBuffer(n, 0, w * h * 3 / 2, sent++ * 16666L, 0);
            }
            n = c.dequeueOutputBuffer(i, 1000);
            if (n < 0) continue;
            ByteBuffer b = c.getOutputBuffer(n); byte[] d = new byte[i.size]; b.position(i.offset); b.get(d); c.releaseOutputBuffer(n, false);
            List<byte[]> nals = split(d); ByteArrayOutputStream o = new ByteArrayOutputStream();
            for (byte[] x : nals) { int t = x[0] & 31; if (t == 7) clip.sps = x; else if (t == 8) clip.pps = x; else { byte[] l = new byte[4]; Util.putBe32(l, 0, x.length); o.write(l); o.write(x); } }
            if (o.size() > 0) clip.frames.add(o.toByteArray());
        }
        c.stop(); c.release(); return clip;
    }
    static List<byte[]> split(byte[] d) {
        List<byte[]> r = new ArrayList<>(); int s = -1;
        for (int i = 0; i + 3 <= d.length; i++) if (d[i] == 0 && d[i+1] == 0 && d[i+2] == 1) { if (s >= 0) r.add(Arrays.copyOfRange(d, s, i > 0 && d[i-1] == 0 ? i - 1 : i)); s = i + 3; i += 2; }
        r.add(Arrays.copyOfRange(d, s, d.length)); return r;
    }
    static List<byte[]> beeps(int count) throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", 44100, 2);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, 39); f.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
        MediaCodec c = MediaCodec.createEncoderByType("audio/mp4a-latm"); c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); c.start();
        List<byte[]> r = new ArrayList<>(); long pos = 0; MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        while (r.size() < count) {
            int n = c.dequeueInputBuffer(1000);
            if (n >= 0) { ByteBuffer b = c.getInputBuffer(n); b.order(java.nio.ByteOrder.nativeOrder()); int k = Math.min(512, b.capacity() / 4);
                for (int x = 0; x < k; x++, pos++) { short v = (short) (pos % 44100 < 4410 ? 9000 * Math.sin(pos * 2 * Math.PI * 440 / 44100) : 0); b.putShort(v); b.putShort(v); }
                c.queueInputBuffer(n, 0, k * 4, pos * 1000000 / 44100, 0); }
            while ((n = c.dequeueOutputBuffer(i, 0)) != -1) if (n >= 0) { byte[] d = new byte[i.size]; ByteBuffer b = c.getOutputBuffer(n); b.position(i.offset); b.get(d); if ((i.flags & 2) != 0) System.out.println("ELD ASC " + Util.hex(d)); else r.add(d); c.releaseOutputBuffer(n, false); }
        }
        c.stop(); c.release(); return r;
    }

    static volatile boolean run = true;
    public static void main(String[] a) throws Exception {
        int seconds = Integer.parseInt(a[0]); final int jitter = Integer.parseInt(a[1]), loss = Integer.parseInt(a[2]);
        if (a.length > 3) SKEW = Long.parseLong(a[3]) * 1_000_000_000L;
        FairPlay.load(new FileInputStream("/data/local/tmp/fp.bin"));
        System.out.println("kodlaniyor..."); int clip = a.length > 4 ? Integer.parseInt(a[4]) : 240; Clip land = encode(1920, 1080, clip), port = new File("/data/local/tmp/sahne.png").exists() ? land : encode(608, 1080, clip); final List<byte[]> snd = beeps(a.length > 4 ? 300 : 4600);
        rtsp = new Socket("127.0.0.1", 7000); rtsp.setTcpNoDelay(true); in = new BufferedInputStream(rtsp.getInputStream());
        String bp = "application/x-apple-binary-plist", oct = "application/octet-stream";
        Map<?, ?> info = BPlist.parseDict(call("GET", "/info", null, new byte[0])); System.out.println("info: " + info.get("name") + " " + info.get("displays"));
        call("POST", "/pair-setup", oct, new byte[32]);
        byte[] priv = new byte[32]; new Random().nextBytes(priv);
        byte[] r = call("POST", "/pair-verify", oct, Util.concat(new byte[] {1, 0, 0, 0}, Crypto.x25519Base(priv), new byte[32]));
        byte[] shared = Crypto.x25519(priv, Arrays.copyOf(r, 32));
        call("POST", "/pair-verify", oct, new byte[68]);
        byte[] m1 = new byte[16]; m1[4] = 3; m1[14] = 1; if (call("POST", "/fp-setup", oct, m1).length != 142) throw new Exception("fp1");
        byte[] m3 = new byte[164]; new Random().nextBytes(m3); m3[4] = 3; m3[12] = 1; if (call("POST", "/fp-setup", oct, m3).length != 32) throw new Exception("fp2");
        byte[] ekey = new byte[72], eiv = new byte[16]; new Random().nextBytes(ekey); new Random().nextBytes(eiv);
        byte[] key = Arrays.copyOf(Crypto.sha512(FairPlay.decrypt(m3, ekey), shared), 16);

        final DatagramSocket time = new DatagramSocket();
        new Thread() { public void run() { byte[] b = new byte[128]; while (true) try { DatagramPacket p = new DatagramPacket(b, 128); time.receive(p); long t2 = now();
            byte[] o = new byte[32]; o[0] = (byte) 0x80; o[1] = (byte) 0xd3; o[3] = 7; System.arraycopy(b, 24, o, 8, 8); be64(o, 16, ntp(t2, true)); be64(o, 24, ntp(now(), true)); time.send(new DatagramPacket(o, 32, p.getSocketAddress())); } catch (Exception e) { return; } } }.start();
        call("SETUP", "rtsp://x/1", bp, BPlist.write(Server.map("ekey", ekey, "eiv", eiv, "timingPort", (long) time.getLocalPort(), "timingProtocol", "NTP", "name", a.length > 5 ? a[5] : "iPhone 1", "deviceID", "AA:" + SKEW)));
        long id = -1234567890123L; // isaretsiz 64 bit olarak yorumlanmali
        Map<?, ?> v = (Map<?, ?>) ((List<?>) BPlist.parseDict(call("SETUP", "rtsp://x/1", bp, BPlist.write(Server.map("streams", Arrays.asList(Server.map("type", 110L, "streamConnectionID", id)))))).get("streams")).get(0);
        final DatagramSocket ctl = new DatagramSocket(), dat = new DatagramSocket();
        final Map<?, ?> s = (Map<?, ?>) ((List<?>) BPlist.parseDict(call("SETUP", "rtsp://x/1", bp, BPlist.write(Server.map("streams", Arrays.asList(Server.map("type", 96L, "ct", 8L, "spf", 512L, "controlPort", (long) ctl.getLocalPort())))))).get("streams")).get(0);
        call("RECORD", "rtsp://x/1", null, new byte[0]); call("SET_PARAMETER", "rtsp://x/1", "text/parameters", "volume: -6.0\r\n".getBytes());
        final InetAddress lo = InetAddress.getByName("127.0.0.1"); final int cp = ((Long) s.get("controlPort")).intValue(), dp = ((Long) s.get("dataPort")).intValue();
        final long t0 = now(); final byte[][] sentPk = new byte[65536][]; final int[] resent = {0};
        final Cipher cbc = Cipher.getInstance("AES/CBC/NoPadding"); final SecretKeySpec k = new SecretKeySpec(key, "AES"); final IvParameterSpec iv = new IvParameterSpec(eiv);
        new Thread() { public void run() { byte[] b = new byte[64]; while (run) try { DatagramPacket p = new DatagramPacket(b, 64); ctl.receive(p); int f = Util.be16(b, 4), n = Util.be16(b, 6);
            for (int i = 0; i < n; i++) { byte[] q = sentPk[f + i & 65535]; if (q == null) continue; resent[0]++; dat.send(new DatagramPacket(Util.concat(new byte[] {(byte) 0x80, (byte) 0xd6, 0, 1}, q), q.length + 4, lo, cp)); } } catch (Exception e) { return; } } }.start();
        new Thread() { public void run() { try { Random rnd = new Random(5); // ses: goruntuden 250 ms onden, iPhone gibi
            for (int i = 0; run; i++) { long at = t0 + i * 512L * 1000000000L / 44100; long w = at - now(); if (w > 0) Thread.sleep(w / 1000000);
                if (i % 92 == 0) { byte[] y = new byte[20]; y[0] = (byte) 0x80; y[1] = (byte) 0xd4; y[3] = 4; Util.putBe32(y, 4, 7000 + i * 512); be64(y, 8, ntp(at + 250_000_000L, true)); dat.send(new DatagramPacket(y, 20, lo, cp)); }
                byte[] d = snd.get(i % snd.size()).clone(); cbc.init(Cipher.ENCRYPT_MODE, k, iv); cbc.doFinal(d, 0, d.length & ~15, d, 0);
                byte[] h = new byte[12]; h[0] = (byte) 0x80; h[1] = 0x60; int sq = 65000 + i & 65535; h[2] = (byte) (sq >> 8); h[3] = (byte) sq; Util.putBe32(h, 4, 7000 + i * 512);
                byte[] q = Util.concat(h, d); sentPk[sq] = q; if (rnd.nextInt(100) >= loss) dat.send(new DatagramPacket(q, q.length, lo, dp)); } } catch (Exception e) { if (run) e.printStackTrace(); } } }.start();

        Socket vs = new Socket("127.0.0.1", ((Long) v.get("dataPort")).intValue()); vs.setTcpNoDelay(true);
        String u = Long.toUnsignedString(id); Cipher ctr = Crypto.aesCtr(MirrorStream.derive("AirPlayStreamKey" + u, key), MirrorStream.derive("AirPlayStreamIV" + u, key));
        Clip cur = null; int fi = 0; Random rnd = new Random(9); int total = seconds * 60; OutputStream vo = vs.getOutputStream(); long stall = 0;
        for (int i = 0; i < total; i++) {
            long at = t0 + i * 1000000000L / 60; Clip want = i < total * 2 / 3 ? land : port;
            long j = jitter == 0 ? 0 : (long) (rnd.nextDouble() * rnd.nextDouble() * jitter * 1e6); // ag gecikmesi
            long w = at + j - now(); if (w > 0) Thread.sleep(w / 1000000, (int) (w % 1000000));
            if (want != cur || fi == cur.frames.size()) { cur = want; fi = 0;
                byte[] c = Util.concat(new byte[] {1, 0x64, 0, 0x28, (byte) 0xff, (byte) 0xe1, (byte) (cur.sps.length >> 8), (byte) cur.sps.length}, cur.sps, new byte[] {1, (byte) (cur.pps.length >> 8), (byte) cur.pps.length}, cur.pps);
                vo.write(Util.concat(head(1, c.length, at, cur), c)); }
            byte[] e = ctr.update(cur.frames.get(fi++)); vo.write(Util.concat(head(0, e.length, at, cur), e));
            if (i % 120 == 0) call("POST", "/feedback", null, new byte[0]);
        }
        System.out.println("gonderildi: " + total + " kare, tekrar istenen ses paketi " + resent[0]);
        run = false; call("TEARDOWN", "rtsp://x/1", bp, BPlist.write(Server.map("streams", Arrays.asList(Server.map("type", 110L))))); call("TEARDOWN", "rtsp://x/1", null, new byte[0]);
        System.exit(0);
    }
    static byte[] head(int type, int size, long at, Clip c) {
        byte[] h = new byte[128]; Util.putBe32(h, 0, Integer.reverseBytes(size)); h[4] = (byte) type; if (type == 1) { h[6] = 0x16; h[7] = 1; }
        be64(h, 8, Long.reverseBytes(ntp(at, false)));
        for (int o : new int[] {16, 40, 56}) { Util.putBe32(h, o, Integer.reverseBytes(Float.floatToIntBits(c.w))); Util.putBe32(h, o + 4, Integer.reverseBytes(Float.floatToIntBits(c.h))); }
        return h;
    }
}
