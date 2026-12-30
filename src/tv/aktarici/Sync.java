/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;

/**
 * Telefonun saatini TV'nin saatine (System.nanoTime) cevirir ve ortak gecikme payini tutar.
 * Ses de goruntu de ayni playAt() degerini kullandigi icin birbirinden kayamaz.
 */
final class Sync {
    private volatile long offset;              // telefon - TV
    private volatile boolean ntpReady, guessed;
    private volatile long latency, base;
    private final long max = 500_000_000L;
    private DatagramSocket sock;
    private volatile boolean running;

    // payi ayarlayan pencere
    private long lastRaise, windowStart, windowMin = Long.MAX_VALUE;

    Sync(int baseMs) { setBase(baseMs); }
    final synchronized void setBase(int ms) { base = ms * 1_000_000L; latency = base; }
    long latency() { return latency; }
    synchronized void need(long ns) { latency = Math.min(max, latency + ns); }
    boolean ready() { return ntpReady || guessed; }

    /** NTP cevabi gelene kadar ilk karenin varisini esas al. */
    void guess(long remoteNs) { if (!ready()) { offset = remoteNs - System.nanoTime(); guessed = true; } }

    long playAt(long remoteNs) { return remoteNs - offset + latency; }
    long remoteNow() { return System.nanoTime() + offset; }

    /** headroom: kare hazir oldugunda gosterilmesine kalan sure. Negatifse gec kaldi, payi buyut; uzun sure bolsa kucult. */
    synchronized void report(long headroom) {
        long now = System.nanoTime();
        if (headroom < 0) {
            if (now - lastRaise > 100_000_000L) {
                latency = Math.min(max, latency + Math.min(20_000_000L, 5_000_000L - headroom));
                lastRaise = now;
            }
            windowStart = now; windowMin = Long.MAX_VALUE;
            return;
        }
        windowMin = Math.min(windowMin, headroom);
        if (now - windowStart > 10_000_000_000L) {
            if (windowMin > 30_000_000L && windowMin != Long.MAX_VALUE) latency = Math.max(base, latency - 5_000_000L);
            windowStart = now; windowMin = Long.MAX_VALUE;
        }
    }

    int start(final InetAddress phone, final int port) throws Exception {
        sock = new DatagramSocket();
        sock.setSoTimeout(400);
        running = true;
        Thread t = new Thread(new Runnable() { @Override public void run() { loop(phone, port); } }, "saat");
        t.setPriority(Thread.MAX_PRIORITY);
        t.start();
        return sock.getLocalPort();
    }
    void stop() { running = false; if (sock != null) sock.close(); }

    private void loop(InetAddress phone, int port) {
        final int n = 8;
        long[] offs = new long[n], delays = new long[n];
        java.util.Arrays.fill(delays, Long.MAX_VALUE);
        int count = 0;
        byte[] req = new byte[32], res = new byte[128];
        req[0] = (byte) 0x80; req[1] = (byte) 0xd2; req[3] = 7;
        while (running) {
            try {
                long ntp = Util.nanosToNtp(System.nanoTime());
                Util.putBe32(req, 24, (int) (ntp >>> 32)); Util.putBe32(req, 28, (int) ntp);
                sock.send(new DatagramPacket(req, 32, phone, port));
                DatagramPacket p = new DatagramPacket(res, res.length);
                do {
                    sock.receive(p);
                } while (p.getLength() < 32 || Util.be64(res, 8) != ntp); // gec gelen eski cevaplari at
                long t4 = System.nanoTime(), t1 = Util.ntpToNanos(ntp);
                long t2 = Util.ntpToNanos(Util.be64(res, 16)), t3 = Util.ntpToNanos(Util.be64(res, 24));
                int i = count++ % n;
                delays[i] = (t4 - t1) - (t3 - t2);
                offs[i] = ((t2 - t1) + (t3 - t4)) / 2;
                int best = 0;
                for (int k = 1; k < n; k++) if (delays[k] < delays[best]) best = k; // en az gecikmeli olcum en dogrusu
                offset = offs[best]; ntpReady = true;
                Thread.sleep(count < n ? 100 : 2000);
            } catch (SocketTimeoutException e) { // cevap yok, tekrar dene
            } catch (Exception e) { if (running) try { Thread.sleep(200); } catch (InterruptedException x) { return; } }
        }
    }
}
