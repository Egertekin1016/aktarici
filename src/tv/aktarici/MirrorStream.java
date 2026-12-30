/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.Cipher;

/** Goruntu: TCP uzerinden 128 baytlik baslik + AES-CTR sifreli H.264. */
final class MirrorStream {
    private final ServerSocket server;
    private final Sink sink; private final Sync sync; private final Cipher cipher;
    private volatile boolean running = true;
    private volatile Socket socket; private final Thread thread;
    volatile long bytes;

    MirrorStream(byte[] key, long connectionId, Sync sync, Sink sink) throws Exception {
        this.sink = sink; this.sync = sync;
        String id = Long.toUnsignedString(connectionId);
        cipher = Crypto.aesCtr(derive("AirPlayStreamKey" + id, key), derive("AirPlayStreamIV" + id, key));
        server = new ServerSocket(0);
        server.setReceiveBufferSize(1 << 20);
        thread = new Thread(new Runnable() { @Override public void run() { loop(); } }, "goruntu-ag");
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }
    static byte[] derive(String s, byte[] key) { return Arrays.copyOf(Crypto.sha512(s.getBytes(StandardCharsets.US_ASCII), key), 16); }
    int port() { return server.getLocalPort(); }
    void stop() {
        running = false;
        try { server.close(); } catch (IOException e) { /* kapaniyor */ }
        Socket s = socket;
        if (s != null) try { s.close(); } catch (IOException e) { /* kapaniyor */ }
        Util.join(thread);
    }

    private void loop() {
        try (Socket s = server.accept()) {
            socket = s;
            if (!running) return;
            DataInputStream in = new DataInputStream(s.getInputStream());
            byte[] h = new byte[128];
            while (running) {
                in.readFully(h);
                int size = Util.le32(h, 0);
                if (size < 0 || size > 16 << 20) throw new IOException("gecersiz paket boyu " + size);
                byte[] p = new byte[size];
                in.readFully(p);
                bytes += size + 128;
                if (!running) break;
                if (h[4] == 0) frame(h, p);
                else if (h[4] == 1) config(h, p);
            }
        } catch (Exception e) {
            if (running) sink.log("Görüntü akışı bitti: " + e);
        }
    }

    private void frame(byte[] h, byte[] enc) throws Exception {
        byte[] d = cipher.update(enc);
        if (d == null || d.length != enc.length) throw new IOException("sifre cozme");
        boolean key = false;
        int o = 0;
        while (o + 4 < d.length) {
            int n = Util.be32(d, o);
            if (n <= 0 || n > d.length - o - 4 || d[o + 4] < 0) throw new IOException("goruntu verisi cozulemedi");
            Util.putBe32(d, o, 1); // uzunluk yerine 00 00 00 01
            key |= (d[o + 4] & 31) == 5;
            o += 4 + n;
        }
        long t = Util.ntpToNanos(Util.le64(h, 8));
        sync.guess(t);
        sink.videoFrame(d, t, key);
    }

    private void config(byte[] h, byte[] p) throws IOException {
        if (p.length < 12) return;
        if (new String(p, 4, 4, StandardCharsets.US_ASCII).equals("hvc1")) throw new IOException("H.265 desteklenmiyor");
        int n = Util.be16(p, 6), q = 8 + n;
        if (q + 3 > p.length) return;
        int m = Util.be16(p, q + 1);
        if (q + 3 + m > p.length) return;
        byte[] start = {0, 0, 0, 1};
        int w = Math.round(Float.intBitsToFloat(Util.le32(h, 56))), ht = Math.round(Float.intBitsToFloat(Util.le32(h, 60)));
        sink.videoConfig(Util.concat(start, Arrays.copyOfRange(p, 8, q)), Util.concat(start, Arrays.copyOfRange(p, q + 3, q + 3 + m)), w, ht);
    }
}
