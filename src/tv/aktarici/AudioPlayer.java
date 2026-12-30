/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.util.Log;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** AAC-ELD cozer ve goruntuyle ayni saate gore calar. Tek thread'den (ses-cikis) kullanilir. */
final class AudioPlayer {
    private static final int RATE = 44100;
    private final Sync sync; private final int samples;
    private MediaCodec codec; private AudioTrack track;
    private long written; private double drift; private CatchUp catchUp = new CatchUp();
    private final AudioTimestamp stamp = new AudioTimestamp(); private long stampAt; private boolean stampOk;
    private int channels = 2; private float setGain = 1;
    volatile long offsetNs; volatile float gain = 1; volatile int errorMs, resyncs, skippedMs;

    AudioPlayer(Sync sync, int samples, int offsetMs) { this.sync = sync; this.samples = samples; offsetNs = offsetMs * 1_000_000L; }

    private void open() throws Exception {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
        MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 2);
        f.setByteBuffer("csd-0", ByteBuffer.wrap(new byte[] {(byte) 0xf8, (byte) 0xe8, (byte) (samples == 512 ? 0x40 : 0x50), 0x00})); // AAC-ELD 44100 stereo
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, 39);
        codec = MediaCodec.createDecoderByType("audio/mp4a-latm");
        codec.configure(f, null, null, 0);
        codec.start();
        int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        track = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(Math.max(min * 2, RATE * 4 / 12)).setTransferMode(AudioTrack.MODE_STREAM).build();
        track.play();
    }

    void frame(byte[] aac, long remoteNs) {
        try {
            if (codec == null) open();
            int n = codec.dequeueInputBuffer(20_000);
            if (n >= 0) {
                ByteBuffer b = codec.getInputBuffer(n); b.clear(); b.put(aac);
                codec.queueInputBuffer(n, 0, aac.length, remoteNs / 1000, 0);
            }
            MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
            // beklemeden al: cozucu yan tarafta calisir, hazir olmayan kare bir sonraki turda gelir
            while ((n = codec.dequeueOutputBuffer(i, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (n == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) channels = codec.getOutputFormat().getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                if (n < 0) continue;
                ByteBuffer b = codec.getOutputBuffer(n); b.position(i.offset); b.limit(i.offset + i.size);
                short[] in = new short[i.size / 2];
                b.order(ByteOrder.nativeOrder()).asShortBuffer().get(in);
                codec.releaseOutputBuffer(n, false);
                if (in.length > 0) play(channels == 1 ? stereo(in) : in, i.presentationTimeUs * 1000);
            }
        } catch (Exception e) {
            Log.e("Aktarici", "ses", e);
            close();
        }
    }
    private static short[] stereo(short[] m) { short[] s = new short[m.length * 2]; for (int i = 0; i < m.length; i++) s[2 * i] = s[2 * i + 1] = m[i]; return s; }

    /** Simdi yazilacak ilk ornegin hoparlorden cikacagi an. */
    private long nextPlayTime() {
        long now = System.nanoTime();
        if (now - stampAt > (stampOk ? 500_000_000L : 50_000_000L)) {
            stampAt = now;
            stampOk = track.getTimestamp(stamp) && stamp.framePosition > 0 && Math.abs(now - stamp.nanoTime) < 2_000_000_000L;
        }
        long head = track.getPlaybackHeadPosition() & 0xffffffffL;
        long rough = now + (written - head) * 1_000_000_000L / RATE + 40_000_000L;
        if (!stampOk) return rough;
        long exact = stamp.nanoTime + (written - stamp.framePosition) * 1_000_000_000L / RATE;
        exact = Math.max(exact, now + 5_000_000L); // tampon bosaldiysa hesap gecmisi gosterir; ses gecmiste calamaz
        return Math.abs(exact - rough) > 400_000_000L ? rough : exact; // bazi TV'ler sacma deger donduruyor
    }

    private void play(short[] pcm, long remoteNs) {
        if (gain != setGain) { setGain = gain; track.setVolume(setGain); }
        long now = System.nanoTime(), head = track.getPlaybackHeadPosition() & 0xffffffffL;
        long err = nextPlayTime() - (sync.playAt(remoteNs) + offsetNs); // + gec, - erken
        CatchUp.Do todo = catchUp.next(err, written - head < pcm.length / 2, now);
        resyncs = catchUp.jumps;
        if (catchUp.raise() > 0) sync.need(catchUp.raise());
        switch (todo) {
            case DROP: skippedMs += pcm.length * 500L / RATE; return;
            case FADE_OUT: fade(pcm, false); write(pcm); return;
            case FADE_IN: fade(pcm, true); drift = 0; write(pcm); return;
            case SILENCE: write(new short[(int) Math.min(RATE, -err * RATE / 1_000_000_000L) * 2]); fade(pcm, true); drift = 0; write(pcm); return;
            default:
        }
        drift += (err - drift) * 0.05;
        errorMs = (int) (drift / 1e6);
        int frames = pcm.length / 2, want = frames;
        if (drift > 4e6) want -= Math.min(4, 1 + (int) (drift / 5e6)); // en cok %0.8 hizlan/yavasla, kulak duymaz
        else if (drift < -4e6) want += Math.min(4, 1 + (int) (-drift / 5e6));
        write(want == frames || frames < 16 ? pcm : stretch(pcm, frames, want));
    }
    /** Atlama yerinde cit sesi olmasin diye kareyi yumusatir. */
    private static void fade(short[] s, boolean in) {
        int n = s.length / 2;
        for (int i = 0; i < n; i++) { float g = (float) (in ? i : n - i) / n; s[2 * i] *= g; s[2 * i + 1] *= g; }
    }
    private static short[] stretch(short[] in, int n, int m) {
        short[] out = new short[m * 2];
        for (int i = 0; i < m; i++) {
            double p = (double) i * (n - 1) / (m - 1); int k = Math.min((int) p, n - 2); double f = p - k;
            for (int c = 0; c < 2; c++) out[2 * i + c] = (short) Math.round(in[2 * k + c] * (1 - f) + in[2 * k + 2 + c] * f);
        }
        return out;
    }
    private void write(short[] s) {
        int o = 0;
        while (o < s.length) { int n = track.write(s, o, s.length - o); if (n <= 0) throw new IllegalStateException("AudioTrack " + n); o += n; }
        written += s.length / 2;
    }
    void close() {
        if (codec != null) { try { codec.stop(); } catch (Exception e) { /* kapaniyor */ } codec.release(); codec = null; }
        if (track != null) { try { track.pause(); track.flush(); } catch (Exception e) { /* kapaniyor */ } track.release(); track = null; }
        written = 0; drift = 0; catchUp = new CatchUp(); stampOk = false; stampAt = 0; setGain = 1;
    }
}
