/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;
import android.util.Log;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** H.264'u donanimla cozer ve her kareyi zaman damgasina gore ekrana verir. */
final class VideoPlayer {
    interface Listener { void size(int w, int h); void failed(String why); }

    private static final class Item { byte[] sps, pps, data; int w, h; long remoteNs; boolean key; }
    private static final class Out { int index; long remoteNs; }

    private final Surface surface; private final Sync sync; private final Listener listener;
    private final LinkedBlockingQueue<Item> queue = new LinkedBlockingQueue<>();
    private volatile boolean running = true;
    private final Thread thread;
    volatile int shown, dropped, width, height; volatile String decoder = "";

    private MediaCodec codec;
    private Item config; private byte[] prepend;
    private boolean needKey; private long needKeySince, openedAt;
    private final ArrayDeque<Out> ready = new ArrayDeque<>();

    VideoPlayer(Surface surface, Sync sync, Listener listener) {
        this.surface = surface; this.sync = sync; this.listener = listener;
        thread = new Thread(new Runnable() { @Override public void run() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY);
            loop();
        } }, "goruntu");
        thread.start();
    }
    void config(byte[] sps, byte[] pps, int w, int h) { Item i = new Item(); i.sps = sps; i.pps = pps; i.w = w; i.h = h; queue.add(i); }
    void frame(byte[] d, long remoteNs, boolean key) { Item i = new Item(); i.data = d; i.remoteNs = remoteNs; i.key = key; queue.add(i); }
    int waiting() { return queue.size(); }
    /** Cozucu birakilana kadar bekler; yuzey bundan sonra yok edilebilir. */
    void stop() { running = false; thread.interrupt(); try { thread.join(1500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    private void loop() {
        Item pending = null; int failures = 0;
        while (running) {
            try {
                if (pending == null) pending = queue.poll(codec == null ? 100 : 1, TimeUnit.MILLISECONDS);
                boolean busy = false;
                if (pending != null) {
                    if (pending.data == null) { configure(pending); pending = null; busy = true; }
                    else if (codec == null || needKey && !pending.key) {
                        if (needKey && System.nanoTime() - needKeySince > 3_000_000_000L) { listener.failed("Görüntü bozuldu, yeniden bağlan"); return; }
                        pending = null; continue;
                    } else if (feed(pending)) { pending = null; busy = true; }
                }
                if (codec != null) { drain(); render(); }
                if (!busy && pending != null) Thread.sleep(1); // cozucu dolu
                if (shown > 60) failures = 0;
            } catch (InterruptedException e) { break;
            } catch (Exception e) {
                Log.e("Aktarici", "goruntu cozucu", e);
                if (++failures > 3 || config == null) { listener.failed("TV görüntüyü çözemedi: " + e.getMessage()); break; }
                release();
                try { create(); needKey = true; needKeySince = System.nanoTime(); } catch (Exception x) { listener.failed("Çözücü açılamadı: " + x.getMessage()); break; }
            }
        }
        release();
    }

    private void configure(Item c) throws Exception {
        boolean same = config != null && codec != null && java.util.Arrays.equals(config.sps, c.sps) && java.util.Arrays.equals(config.pps, c.pps);
        config = c;
        prepend = Util.concat(c.sps, c.pps);
        if (same) return;
        release(); // telefon dondu / cozunurluk degisti: TV cozuculerinde en guvenlisi bastan acmak
        create();
        needKey = false;
    }

    private void create() throws Exception {
        int w = config.w > 0 ? config.w : 1920, h = config.h > 0 ? config.h : 1080;
        MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h);
        f.setByteBuffer("csd-0", ByteBuffer.wrap(config.sps));
        f.setByteBuffer("csd-1", ByteBuffer.wrap(config.pps));
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2_000_000);
        f.setInteger(MediaFormat.KEY_PRIORITY, 0);
        MediaCodec c = MediaCodec.createDecoderByType("video/avc");
        try {
            decoder = c.getName();
            if (Build.VERSION.SDK_INT >= 30 && c.getCodecInfo().getCapabilitiesForType("video/avc")
                    .isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            if (decoder.toLowerCase(java.util.Locale.ROOT).contains("amlogic")) f.setInteger("vendor.low-latency.enable", 1);
            c.configure(f, surface, null, 0);
            c.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT);
            c.start();
        } catch (Exception e) { c.release(); throw e; }
        codec = c; openedAt = System.nanoTime();
    }

    private void release() {
        ready.clear();
        MediaCodec c = codec; codec = null;
        if (c == null) return;
        try { c.stop(); } catch (Exception e) { /* zaten hatali olabilir */ }
        c.release();
    }

    private boolean feed(Item i) {
        int n = codec.dequeueInputBuffer(0);
        if (n < 0) return false;
        ByteBuffer b = codec.getInputBuffer(n);
        byte[] pre = prepend; prepend = null; needKey = false;
        int len = i.data.length + (pre == null ? 0 : pre.length);
        if (len > b.capacity()) throw new IllegalStateException("kare cok buyuk: " + len);
        b.clear();
        if (pre != null) b.put(pre);
        b.put(i.data);
        codec.queueInputBuffer(n, 0, len, i.remoteNs / 1000, i.key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
        return true;
    }

    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private void drain() {
        int n;
        while ((n = codec.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
            if (n == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat f = codec.getOutputFormat();
                int w = f.getInteger(MediaFormat.KEY_WIDTH), h = f.getInteger(MediaFormat.KEY_HEIGHT);
                if (f.containsKey("crop-right")) { w = f.getInteger("crop-right") - f.getInteger("crop-left") + 1; h = f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1; }
                width = w; height = h;
                listener.size(w, h);
            } else if (n >= 0) {
                Out o = new Out(); o.index = n; o.remoteNs = info.presentationTimeUs * 1000;
                // acilistaki yigilma agin degil cozucunun isi, payi buyutmesin
                if (System.nanoTime() - openedAt > 1_000_000_000L) sync.report(sync.playAt(o.remoteNs) - System.nanoTime());
                ready.add(o);
            }
        }
    }

    private void render() {
        long now = System.nanoTime();
        while (!ready.isEmpty()) {
            long at = sync.playAt(ready.peek().remoteNs);
            if (at - now > 12_000_000L) return; // erken: cozucude beklesin
            Out o = ready.poll();
            // Gec kalmis ve arkasindaki kare de vakti gelmisse atla; boylece birikme olmaz
            if (at < now - 20_000_000L && !ready.isEmpty() && sync.playAt(ready.peek().remoteNs) <= now) {
                codec.releaseOutputBuffer(o.index, false); dropped++;
            } else { codec.releaseOutputBuffer(o.index, Math.max(at, now)); shown++; }
        }
    }
}
