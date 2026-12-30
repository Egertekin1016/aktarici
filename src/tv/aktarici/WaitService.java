/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;
import java.util.Locale;

/** Baglantiyi arka planda bekler; telefon baglaninca ekrani acar. Goruntu ve ses isi MainActivity'dedir. */
public final class WaitService extends Service implements Sink {
    static volatile WaitService self;
    static volatile MainActivity screen;      // su an gorunen ekran, yoksa null

    volatile Server server; volatile String status = "Ağda duyuruluyor…";
    private Discovery discovery;
    private volatile MainActivity owner;   // yayini oynatan ekran; kapansa da sesini kapatabilmesi icin tutulur

    /** TV acilinca ve uygulama guncellenince beklemeye baslar. */
    public static final class Starter extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { if (background(c)) start(c); }
    }
    /** Yedek: TV'nin temizleyicisi hizmeti kapattiysa 15 dakikada bir geri getirir. */
    public static final class Watch extends JobService {
        @Override public boolean onStartJob(JobParameters p) { if (self == null && background(this)) WaitService.start(this); return false; }
        @Override public boolean onStopJob(JobParameters p) { return false; }
    }
    private void watch() {
        JobScheduler js = (JobScheduler) getSystemService(JOB_SCHEDULER_SERVICE);
        if (js.getAllPendingJobs().isEmpty()) js.schedule(new JobInfo.Builder(1, new ComponentName(this, Watch.class)).setPeriodic(15 * 60_000L).setPersisted(true).build());
    }
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ayar", MODE_PRIVATE); }
    static boolean background(Context c) { return prefs(c).getBoolean("arka", true); }
    static void start(Context c) {
        Intent i = new Intent(c, WaitService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) { front(); return START_STICKY; }

    /** Kalici hizmet ol. TCL bunu kendiliginden baslayan uygulamaya yasaklar, elle acilinca izin verir; o yuzden her baslatmada denenir. */
    private void front() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("bekle", "Arka planda bekleme", NotificationManager.IMPORTANCE_MIN));
            b = new Notification.Builder(this, "bekle");
        } else b = new Notification.Builder(this);
        startForeground(1, b.setSmallIcon(R.drawable.icon).setContentTitle(Signature.APP).setContentText("iPhone bağlantısı bekleniyor").build());
    }

    @Override public void onCreate() {
        super.onCreate();
        front();
        self = this;
        watch();
        try {
            FairPlay.load(getAssets().open("fp.bin"));
            Log.i("Aktarici", FairPlay.maker);
            SharedPreferences p = prefs(this);
            String seed = p.getString("seed", null), id = p.getString("id", null);
            if (seed == null || id == null) {
                byte[] r = new byte[38]; new java.security.SecureRandom().nextBytes(r);
                seed = Util.hex(java.util.Arrays.copyOf(r, 32)); r[32] = (byte) (r[32] & 0xfc | 2);
                id = String.format(Locale.US, "%02X:%02X:%02X:%02X:%02X:%02X", r[32], r[33], r[34], r[35], r[36], r[37]);
                p.edit().putString("seed", seed).putString("id", id).apply();
            }
            server = new Server(MainActivity.tvName(this), id, Util.unhex(seed), this);
            MainActivity.configure(server, p);
            discovery = new Discovery(this, server, new Discovery.Listener() {
                public void ready() { status(IDLE); }
                public void failed(String why) { status(why); }
            });
        } catch (Exception e) { Log.e("Aktarici", "baslatma", e); status("Başlatılamadı: " + e.getMessage()); }
    }
    @Override public void onDestroy() {
        super.onDestroy();
        self = null;
        if (discovery != null) discovery.stop();
        final Server s = server; server = null;
        if (s != null) s.closeDoor();
        // Sistem durdurduysa (kullanici degil) yeniden basla: Android, geri getirdigi hizmeti uygulama bosta diye durduruyor
        if (background(this)) { Log.i("Aktarici", "hizmet durduruldu, yeniden basliyor"); start(this); }
        if (s != null) new Thread(new Runnable() { @Override public void run() { s.stop(); } }).start();
    }
    static final String IDLE = "Hazır, iPhone bekleniyor";
    private void status(String s) { status = s; MainActivity m = screen; if (m != null) m.setStatus(s); }

    /** Ekran kapaliysa acar ve goruntu yuzeyi hazir olana kadar telefonu bekletir; yoksa ilk (anahtar) kare kacar. */
    @Override public boolean sessionStarted(String who) {
        MainActivity m = screen;
        if (m == null || !m.ready()) {
            boolean auto = m == null;
            Log.i("Aktarici", "ekran aciliyor");
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("auto", auto));
            for (int i = 0; i < 60 && ((m = screen) == null || !m.ready()); i++)
                try { Thread.sleep(100); } catch (InterruptedException e) { return false; }
            if (m == null || !m.ready()) { Log.w("Aktarici", "ekran acilamadi: ustte gosterme izni yok ya da TV uykuda"); return false; }
        }
        owner = m;
        return m.sessionStarted(who);
    }
    @Override public void sessionEnded() { MainActivity m = owner; if (m != null) m.sessionEnded(); }
    @Override public void askTakeover(String who, int s, Answer a) { MainActivity m = screen; if (m != null) m.askTakeover(who, s, a); else a.reply(false); }
    @Override public void askCancelled() { MainActivity m = screen; if (m != null) m.askCancelled(); }
    @Override public void videoConfig(byte[] s, byte[] p, int w, int h) { MainActivity m = screen; if (m != null) m.videoConfig(s, p, w, h); }
    @Override public void videoFrame(byte[] d, long t, boolean key) { MainActivity m = screen; if (m != null) m.videoFrame(d, t, key); }
    @Override public void audioStarted(int n) { MainActivity m = owner; if (m != null) m.audioStarted(n); }
    @Override public void audioFrame(byte[] d, long t) { MainActivity m = owner; if (m != null) m.audioFrame(d, t); }
    @Override public void audioStopped() { MainActivity m = owner; if (m != null) m.audioStopped(); }
    @Override public void volume(float db) { MainActivity m = owner; if (m != null) m.volume(db); }
    @Override public void log(String s) { MainActivity m = screen; if (m != null) m.log(s); else Log.w("Aktarici", s); }
}
