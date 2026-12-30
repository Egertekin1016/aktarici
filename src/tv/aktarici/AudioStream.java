/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Ses: UDP/RTP. Paketleri siraya dizer, kaybolani telefondan tekrar ister, zamani gelene kadar bekler. */
final class AudioStream {
    private static final class Frame { byte[] data; int rtp; }

    private final DatagramSocket data = new DatagramSocket(), control = new DatagramSocket();
    private final InetAddress phone; private final int phoneControl, samples;
    private final Sync sync; private final Sink sink;
    private final Cipher cipher; private final SecretKeySpec key; private final IvParameterSpec iv;
    private final TreeMap<Long, Frame> buf = new TreeMap<>(); // genisletilmis sira no -> kare
    private long next = -1, newest = -1;
    private long syncRemote; private int syncRtp; private boolean synced;
    private int resendSeq; private final Thread output;
    private volatile boolean running = true;
    volatile int lost, jumps, jumpedMs;

    AudioStream(InetAddress phone, int phoneControl, int samples, byte[] key, byte[] iv, Sync sync, Sink sink) throws Exception {
        this.phone = phone; this.phoneControl = phoneControl; this.samples = samples; this.sync = sync; this.sink = sink;
        this.key = new SecretKeySpec(key, "AES"); this.iv = new IvParameterSpec(iv);
        cipher = Cipher.getInstance("AES/CBC/NoPadding");
        data.setReceiveBufferSize(1 << 19);
        thread("ses-veri", new Runnable() { @Override public void run() { receive(data, false); } });
        thread("ses-kontrol", new Runnable() { @Override public void run() { receive(control, true); } });
        output = thread("ses-cikis", new Runnable() { @Override public void run() { deliver(); } });
    }
    private static Thread thread(String name, Runnable r) { Thread t = new Thread(r, name); t.setPriority(Thread.MAX_PRIORITY); t.start(); return t; }
    int dataPort() { return data.getLocalPort(); }
    int controlPort() { return control.getLocalPort(); }
    void stop() { running = false; data.close(); control.close(); synchronized (buf) { buf.notifyAll(); } Util.join(output); }
    void flush() { synchronized (buf) { buf.clear(); next = -1; newest = -1; } }

    private void receive(DatagramSocket s, boolean isControl) {
        byte[] b = new byte[4096];
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(b, b.length);
                s.receive(p);
                int n = p.getLength();
                if (!isControl) { packet(b, 0, n); continue; }
                int type = b[1] & 0x7f;
                if (type == 0x56) packet(b, 4, n - 4);
                else if (type == 0x54 && n >= 20) synchronized (buf) {
                    syncRtp = Util.be32(b, 4); syncRemote = Util.ntpToNanos(Util.be64(b, 8)); synced = true;
                    buf.notifyAll();
                }
            } catch (Exception e) { if (running) sink.log("Ses paketi: " + e); }
        }
    }

    private void packet(byte[] b, int o, int len) {
        if (len < 12) return;
        int seq = Util.be16(b, o + 2), from = -1, count = 0;
        synchronized (buf) {
            long s = newest < 0 ? seq + 0x10000L : newest + (short) (seq - (int) newest);
            if (next >= 0 && s < next || buf.containsKey(s)) return; // tekrar gonderilen ya da cok gec
            if (!synced) { // ilk senkron paketine kadar tahmin: ses yaklasik 200 ms onden gelir
                if (!sync.ready()) return;
                syncRtp = Util.be32(b, o + 4); syncRemote = sync.remoteNow() + 200_000_000L; synced = true;
            }
            Frame f = new Frame();
            f.rtp = Util.be32(b, o + 4);
            f.data = java.util.Arrays.copyOfRange(b, o + 12, o + len);
            buf.put(s, f);
            if (newest >= 0 && s > newest + 1 && s - newest < 64) { from = (int) (newest + 1) & 0xffff; count = (int) (s - newest - 1); }
            newest = Math.max(newest, s);
            if (buf.size() > 400) { buf.clear(); next = -1; }
            buf.notifyAll();
        }
        if (count > 0 && phoneControl != 0) {
            byte[] r = {(byte) 0x80, (byte) 0xd5, (byte) (resendSeq >> 8), (byte) resendSeq++, (byte) (from >> 8), (byte) from, (byte) (count >> 8), (byte) count};
            try { control.send(new DatagramPacket(r, 8, phone, phoneControl)); } catch (Exception e) { /* bir sonraki pakette tekrar denenir */ }
        }
    }

    private long remote(int rtp) { return syncRemote + (long) (rtp - syncRtp) * 1_000_000_000L / 44100; }

    /** Paketin calinma anina kalan sure, ms. */
    private long lead(Map.Entry<Long, Frame> e) { return (sync.playAt(remote(e.getValue().rtp)) - System.nanoTime()) / 1_000_000L; }

    private void deliver() {
        sink.audioStarted(samples);
        try {
            while (running) {
                Frame f; long t;
                synchronized (buf) {
                    Map.Entry<Long, Frame> e = buf.firstEntry();
                    if (e == null) { buf.wait(200); continue; }
                    if (buf.size() > 8 && lead(e) < 20) { // cihaz geride kalmis: vakti gecenleri cozmeden tek seferde atla
                        int n = 0;
                        while (buf.size() > 4 && lead(buf.firstEntry()) < 200) { buf.pollFirstEntry(); n++; }
                        jumps++; jumpedMs += n * samples * 10 / 441;
                        next = -1;
                        e = buf.firstEntry();
                    }
                    t = remote(e.getValue().rtp);
                    if (next >= 0 && e.getKey() > next) { // arada kayip var: son ana kadar tekrar gonderimi bekle
                        long wait = (sync.playAt(t) - System.nanoTime()) / 1_000_000L - 60;
                        if (wait > 0) { buf.wait(wait); continue; }
                        lost += (int) (e.getKey() - next);
                    }
                    f = buf.pollFirstEntry().getValue();
                    next = e.getKey() + 1;
                }
                byte[] d = f.data;
                if (d.length <= 4) continue; // "veri yok" isareti
                cipher.init(Cipher.DECRYPT_MODE, key, iv);
                cipher.doFinal(d, 0, d.length & ~15, d, 0);
                sink.audioFrame(d, t);
            }
        } catch (InterruptedException e) { // kapaniyor
        } catch (Exception e) { sink.log("Ses: " + e); }
        sink.audioStopped();
    }
}
