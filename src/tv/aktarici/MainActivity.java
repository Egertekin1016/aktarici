/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Tek ekran: bekleme sayfasi, yansitma ve kumandayla acilan ayarlar. Uygulama acikken TV gorunur olur. */
public final class MainActivity extends Activity implements Sink, SurfaceHolder.Callback {
    // Degisim'in renkleri
    private static final int TOP = 0xff3b4a77, BOTTOM = 0xff4f3f8c, CARD = 0xf7202329, LINE = 0x30ffffff, FG = 0xfff3f5f8, SOFT = 0xffc3c8de, SLICE = 0xf0262a33, PANEL = 0xff202329, DIM = 0xffa3acba;
    private static final int GREEN = 0xff35b871, AMBER = 0xfff2a93b, BLUE = 0xff4c8df6, PURPLE = 0xffa77bf3, PINK = 0xffe56bb0, TEAL = 0xff2fbfa5;
    private static final int[] STEP_COLORS = {GREEN, BLUE, PINK};
    private static final String[] MODES = {"Oyun", "Dengeli", "Akıcı"}, MODE_HELP = {"En az gecikme", "Günlük kullanım", "Zayıf Wi-Fi için"};
    private static final int[] MODE_MS = {50, 100, 250};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private FrameLayout root; private SurfaceView surface; private boolean surfaceReady;
    private LinearLayout waiting, settings, ask; private Answer answer; private TextView status, stats, toast, about; private boolean open, live;
    private boolean auto; // telefon baglandigi icin kendiliginden acildi; bitince kapanir
    private final Object lock = new Object();
    private VideoPlayer video; private volatile AudioPlayer audio; private volatile float gain = 1; private volatile int samples = 480;
    private byte[] sps, pps; private int cw, ch, vw = 16, vh = 9;
    private volatile boolean mirroring;

    // ayarlar
    private int mode, audioMs, res, fps; private boolean showStats;

    private static Server server() { WaitService w = WaitService.self; return w == null ? null : w.server; }
    static void configure(Server s, SharedPreferences p) { s.latencyMs = MODE_MS[p.getInt("mode", 1)]; s.height = p.getInt("res", 1080); s.width = s.height * 16 / 9; s.fps = p.getInt("fps", 60); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Build.VERSION.SDK_INT >= 28) getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        prefs = WaitService.prefs(this); auto = getIntent().getBooleanExtra("auto", false);
        mode = prefs.getInt("mode", 1); audioMs = prefs.getInt("audioMs", 0); res = prefs.getInt("res", 1080); fps = prefs.getInt("fps", 60);
        showStats = prefs.getBoolean("stats", false);
        build();
        setContentView(root);
    }

    // ---------- ekran ----------
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private static GradientDrawable box(int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(r); return g; }

    private GradientDrawable card() { GradientDrawable g = box(CARD, dp(10)); g.setStroke(Math.max(1, dp(1)), LINE); return g; }

    private void build() {
        root = new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this); surface.getHolder().addCallback(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            if (r - l != or - ol || b - t != ob - ot) ui.post(new Runnable() { @Override public void run() { fit(); } });
        } });

        waiting = new LinearLayout(this); waiting.setOrientation(LinearLayout.VERTICAL); waiting.setGravity(Gravity.CENTER_VERTICAL);
        waiting.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {TOP, BOTTOM}));
        waiting.setPadding(dp(64), dp(32), dp(64), dp(32));
        TextView name = text(tvName(), 40, FG, true); name.setMaxLines(1); name.setEllipsize(android.text.TextUtils.TruncateAt.END); waiting.addView(name);
        status = text("Ağda duyuruluyor…", 18, SOFT, false); status.setPadding(0, dp(4), 0, dp(32)); waiting.addView(status);
        LinearLayout cards = new LinearLayout(this);
        String[][] steps = {{"Wi-Fi", "iPhone ile TV aynı Wi-Fi ağında olsun"}, {"Ekran Yansıtma", "iPhone'da Denetim Merkezi'ni aç, Ekran Yansıtma'ya dokun"}, {"TV'yi seç", "Listeden “" + tvName() + "” adına dokun"}};
        for (int i = 0; i < 3; i++) {
            LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(22), dp(22), dp(22), dp(22));
            l.setBackground(box(SLICE, dp(14))); l.setElevation(dp(8));
            l.addView(bar(STEP_COLORS[i]), new LinearLayout.LayoutParams(dp(26), dp(6)));
            TextView h = text(steps[i][0], 21, FG, true); h.setPadding(0, dp(14), 0, dp(6)); l.addView(h);
            TextView b = text(steps[i][1], 16, DIM, false); b.setLineSpacing(dp(2), 1); l.addView(b);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1); lp.setMargins(0, 0, i < 2 ? dp(16) : 0, 0);
            cards.addView(l, lp);
        }
        cards.setClipToPadding(false); waiting.setClipChildren(false); waiting.setClipToPadding(false);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(168)); waiting.addView(cards, cp);
        TextView hint = text("Ayarlar için kumandada OK tuşuna bas", 16, SOFT, false); hint.setPadding(0, dp(32), 0, 0); waiting.addView(hint);
        root.addView(waiting, new FrameLayout.LayoutParams(-1, -1));

        stats = text("", 13, FG, false); stats.setTypeface(Typeface.MONOSPACE); stats.setBackground(card()); stats.setPadding(dp(14), dp(10), dp(14), dp(10));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START); sp.setMargins(dp(32), dp(24), 0, 0);
        stats.setVisibility(View.GONE); root.addView(stats, sp);

        settings = new LinearLayout(this); settings.setOrientation(LinearLayout.VERTICAL); settings.setClipToPadding(false); settings.setClipChildren(false);
        settings.setBackground(box(PANEL, dp(16))); settings.setElevation(dp(16)); settings.setPadding(dp(16), dp(20), dp(16), dp(16));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(420), -2, Gravity.END | Gravity.CENTER_VERTICAL); p.setMargins(0, 0, dp(40), 0);
        settings.setVisibility(View.GONE); root.addView(settings, p);

        ask = new LinearLayout(this); ask.setOrientation(LinearLayout.VERTICAL); ask.setBackground(box(PANEL, dp(16))); ask.setElevation(dp(20)); ask.setPadding(dp(24), dp(22), dp(24), dp(22));
        ask.setClipChildren(false); ask.setClipToPadding(false); ask.setVisibility(View.GONE);
        FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(dp(480), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); ap.setMargins(0, 0, 0, dp(40));
        root.addView(ask, ap);

        toast = text("", 18, FG, false); toast.setBackground(card()); toast.setPadding(dp(20), dp(12), dp(20), dp(12)); toast.setVisibility(View.GONE);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); tp.setMargins(0, 0, 0, dp(40));
        root.addView(toast, tp);
    }
    private View bar(int color) { View b = new View(this); b.setBackground(box(color, dp(3))); return b; }

    private interface Row { String value(); String help(); void change(int dir); }

    /** Ayar satiri: secilince kendi rengiyle dolar ve hafifce disari cikar. */
    private void row(final String label, final int color, final Row r) {
        final LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setPadding(dp(16), dp(8), dp(16), dp(8)); l.setFocusable(true); l.setClickable(true);
        if (Build.VERSION.SDK_INT >= 26) l.setDefaultFocusHighlightEnabled(false);
        final View bar = bar(color); LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(20), dp(5)); bp.setMargins(0, 0, dp(16), 0); l.addView(bar, bp);
        LinearLayout names = new LinearLayout(this); names.setOrientation(LinearLayout.VERTICAL);
        final TextView help = text(r.help(), 13, DIM, false), value = text(r.value(), 17, FG, true);
        names.addView(text(label, 17, FG, true)); names.addView(help);
        l.addView(names, new LinearLayout.LayoutParams(0, -2, 1)); l.addView(value);
        l.setBackground(box(SLICE, dp(10)));
        final Runnable show = new Runnable() { @Override public void run() { help.setText(r.help()); value.setText(l.isFocused() ? "‹  " + r.value() + "  ›" : r.value()); } };
        l.setOnFocusChangeListener(new View.OnFocusChangeListener() { @Override public void onFocusChange(View x, boolean f) {
            l.setBackground(box(f ? color : SLICE, dp(10))); bar.setBackground(box(f ? Color.WHITE : color, dp(3))); help.setTextColor(f ? Color.WHITE : DIM);
            l.animate().translationX(f ? -dp(8) : 0).setDuration(90).start(); show.run();
        } });
        l.setOnKeyListener(new View.OnKeyListener() { @Override public boolean onKey(View x, int k, KeyEvent e) {
            if (k != KeyEvent.KEYCODE_DPAD_LEFT && k != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) { r.change(k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1); save(); show.run(); }
            return true;
        } });
        l.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { r.change(1); save(); show.run(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, 0, 0, dp(8)); settings.addView(l, lp);
    }
    private void openSettings() {
        open = true; settings.removeAllViews();
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(dp(4), 0, dp(4), dp(14));
        head.addView(text("Ayarlar", 22, FG, true), new LinearLayout.LayoutParams(0, -2, 1));
        about = text("Sürüm " + version(), 13, DIM, false); head.addView(about); settings.addView(head);
        ui.removeCallbacks(patience); ui.postDelayed(patience, 8000);
        row("Gecikme", GREEN, new Row() {
            public String value() { return MODES[mode]; }
            public String help() { return MODE_HELP[mode]; }
            public void change(int d) { mode = (mode + d + 3) % 3; Server v = server(); if (v != null) { v.latencyMs = MODE_MS[mode]; Server.Session s = v.session(); if (s != null && s.sync != null) s.sync.setBase(MODE_MS[mode]); } }
        });
        row("Ses kaydırma", AMBER, new Row() {
            public String value() { return (audioMs > 0 ? "+" : "") + audioMs + " ms"; }
            public String help() { return "Ses önden gidiyorsa artır"; }
            public void change(int d) { audioMs = Math.max(-300, Math.min(300, audioMs + d * 10)); AudioPlayer a = audio; if (a != null) a.offsetNs = audioMs * 1_000_000L; }
        });
        row("Çözünürlük", BLUE, new Row() {
            public String value() { return res + "p"; }
            public String help() { return "Yeniden bağlanınca geçerli"; }
            public void change(int d) { res = res == 1080 ? 720 : 1080; applyDisplay(); }
        });
        row("Kare hızı", PURPLE, new Row() {
            public String value() { return fps + " fps"; }
            public String help() { return "Yeniden bağlanınca geçerli"; }
            public void change(int d) { fps = fps == 60 ? 30 : 60; applyDisplay(); }
        });
        row("Bilgi ekranı", PINK, new Row() {
            public String value() { return showStats ? "Açık" : "Kapalı"; }
            public String help() { return "fps ve gecikmeyi gösterir"; }
            public void change(int d) { showStats = !showStats; }
        });
        row("Arka planda bekle", TEAL, new Row() {
            public String value() { return !WaitService.background(MainActivity.this) ? "Kapalı" : canPopUp() ? "Açık" : "İzin gerekli"; }
            public String help() { return "Kanaldayken de bağlanılır"; }
            public void change(int d) {
                if (WaitService.background(MainActivity.this) && !canPopUp()) {
                    try { startActivity(new android.content.Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + getPackageName()))); return; }
                    catch (Exception e) { say("TV bu izni ayarlardan açtırmıyor"); }
                }
                prefs.edit().putBoolean("arka", !WaitService.background(MainActivity.this)).apply();
            }
        });
        settings.setVisibility(View.VISIBLE); settings.setAlpha(0); settings.setTranslationX(dp(40));
        settings.animate().alpha(1).translationX(0).setDuration(140).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        if (!live) waiting.animate().alpha(.45f).setDuration(140).start();
        settings.getChildAt(1).requestFocus();
    }
    /** Android 10+ arka plandan ekran acmak icin bu izni ister. */
    private boolean canPopUp() { return Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(this); }
    /** Ayarlarda biraz sabredene. */
    private final Runnable patience = new Runnable() { @Override public void run() { about.setText(Signature.AUTHOR + " yaptı ♥"); about.setTextColor(PINK); } };
    private String version() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return ""; } }
    private void closeSettings() {
        open = false; ui.removeCallbacks(patience); settings.setVisibility(View.GONE);
        if (!live) waiting.animate().alpha(1).setDuration(140).start();
    }
    private void setLive(boolean on) {
        if (live == on) return;
        live = on;
        waiting.animate().cancel();
        if (on) waiting.animate().alpha(0).setDuration(250).withEndAction(new Runnable() { @Override public void run() { if (live) waiting.setVisibility(View.GONE); } }).start();
        else { waiting.setVisibility(View.VISIBLE); waiting.animate().alpha(open ? .45f : 1).setDuration(250).start(); }
    }
    private TextView button(String s, final int color, final boolean allow) {
        final TextView b = text(s, 18, FG, true); b.setGravity(Gravity.CENTER); b.setPadding(0, dp(12), 0, dp(12)); b.setFocusable(true); b.setFocusableInTouchMode(true); b.setClickable(true);
        if (Build.VERSION.SDK_INT >= 26) b.setDefaultFocusHighlightEnabled(false);
        b.setBackground(box(0xff2c3038, dp(10)));
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() { @Override public void onFocusChange(View x, boolean f) {
            b.setBackground(box(f ? color : 0xff2c3038, dp(10))); b.animate().translationY(f ? -dp(4) : 0).setDuration(90).start();
        } });
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { reply(allow); } });
        return b;
    }
    private void reply(boolean allow) { Answer a = answer; hideAsk(); if (a != null) a.reply(allow); }
    private void hideAsk() { answer = null; ask.setVisibility(View.GONE); ask.removeAllViews(); }
    @Override public void askTakeover(final String who, final int seconds, final Answer a) {
        Log.i("Aktarici", "izin soruluyor");
        ui.post(new Runnable() { @Override public void run() {
            if (open) closeSettings();
            hideAsk(); answer = a;
            ask.addView(bar(AMBER), new LinearLayout.LayoutParams(dp(26), dp(6)));
            TextView t = text(who + " bağlanmak istiyor", 21, FG, true); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); t.setPadding(0, dp(14), 0, dp(4)); ask.addView(t);
            TextView s = text("İzin verirsen şu anki yayın kapanır. " + seconds + " saniye içinde cevap vermezsen reddedilir.", 15, DIM, false); s.setPadding(0, 0, 0, dp(18)); ask.addView(s);
            LinearLayout l = new LinearLayout(MainActivity.this); l.setClipChildren(false); l.setClipToPadding(false);
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1), p2 = new LinearLayout.LayoutParams(0, -2, 1); p2.setMargins(dp(12), 0, 0, 0);
            TextView no = button("Reddet", PINK, false);
            l.addView(no, p1); l.addView(button("İzin ver", GREEN, true), p2); ask.addView(l);
            ask.setVisibility(View.VISIBLE); ask.setAlpha(0); ask.animate().alpha(1).setDuration(140).start();
            no.requestFocus(); // yanlislikla OK'a basmak yayini kapatmasin
        } });
    }
    @Override public void askCancelled() { ui.post(new Runnable() { @Override public void run() { hideAsk(); } }); }
    private void save() {
        prefs.edit().putInt("mode", mode).putInt("audioMs", audioMs).putInt("res", res).putInt("fps", fps).putBoolean("stats", showStats).apply();
    }
    private void applyDisplay() { Server s = server(); if (s != null) { s.height = res; s.width = res * 16 / 9; s.fps = fps; } }
    private void disconnect() { final Server s = server(); if (s != null) new Thread(new Runnable() { @Override public void run() { s.disconnect(); } }).start(); }

    @Override public boolean onKeyDown(int k, KeyEvent e) {
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_MENU;
        if (ok && !open && answer == null) { openSettings(); return true; }
        return super.onKeyDown(k, e);
    }
    @Override public void onBackPressed() {
        if (answer != null) reply(false);
        else if (open) closeSettings();
        else if (mirroring) disconnect();
        else super.onBackPressed();
    }

    private void say(final String s) {
        ui.post(new Runnable() { @Override public void run() {
            toast.setText(s); toast.setVisibility(View.VISIBLE); ui.removeCallbacks(hideToast); ui.postDelayed(hideToast, 6000);
        } });
    }
    private final Runnable hideToast = new Runnable() { @Override public void run() { toast.setVisibility(View.GONE); } };

    /** Goruntuyu oranini bozmadan ekrana sigdir. */
    private void fit() {
        int w = root.getWidth(), h = root.getHeight();
        if (w == 0 || h == 0) return;
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if ((long) w * vh > (long) h * vw) { p.height = h; p.width = Math.round((float) h * vw / vh); } else { p.width = w; p.height = Math.round((float) w * vh / vw); }
        surface.setLayoutParams(p);
    }

    // ---------- yasam dongusu ----------
    static String tvName(android.content.Context c) {
        String n = Build.VERSION.SDK_INT >= 25 ? Settings.Global.getString(c.getContentResolver(), "device_name") : null;
        n = n == null || n.trim().isEmpty() ? Build.MODEL : n.trim();
        return n.length() > 40 ? n.substring(0, 40) : n;
    }
    private String tvName() { return tvName(this); }
    boolean ready() { return surfaceReady; }

    @Override protected void onNewIntent(android.content.Intent i) { super.onNewIntent(i); auto = i.getBooleanExtra("auto", false); }
    @Override protected void onStart() {
        super.onStart();
        WaitService.screen = this;
        WaitService w = WaitService.self;
        if (w != null) status.setText(w.status);
        WaitService.start(this);
        ui.post(tick);
    }
    @Override protected void onStop() {
        super.onStop();
        ui.removeCallbacks(tick);
        if (answer != null) reply(false);
        if (WaitService.screen == this) {
            WaitService.screen = null;
            disconnect(); // ekrandan cikildiysa yayin da biter, bekleme surer
            if (!WaitService.background(this) && !isChangingConfigurations()) stopService(new android.content.Intent(this, WaitService.class));
        }
        mirroring = false; stopVideo();
        AudioPlayer a = audio; if (a != null) a.gain = 0;
        setLive(false); stats.setVisibility(View.GONE);
        if (auto) finish();
    }
    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
    void setStatus(final String s) { ui.post(new Runnable() { @Override public void run() { status.setText(s); } }); }

    @Override public void surfaceCreated(SurfaceHolder h) { synchronized (lock) { surfaceReady = true; if (mirroring && sps != null) openVideo(); } }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int ht) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { synchronized (lock) { surfaceReady = false; } stopVideo(); }

    // ---------- yayin (ag thread'leri) ----------
    private Sync sync() { Server s = server(); Server.Session x = s == null ? null : s.session(); return x == null ? null : x.sync; }

    @Override public boolean sessionStarted(final String who) {
        Log.i("Aktarici", "baglandi");
        // Baska telefon devraldiysa oynatici eskisinin saatine bagli kalir ve hicbir kareyi gostermez: bastan kurulsun
        mirroring = false; stopVideo();
        mirroring = true; gain = 1;
        ui.removeCallbacks(leave);
        setStatus(who + " bağlanıyor…");
        return true;
    }
    @Override public void sessionEnded() {
        Log.i("Aktarici", "ayrildi");
        Server s = server();
        if (s != null && s.session() != null) return; // yerine yenisi geldi
        mirroring = false; stopVideo();
        ui.post(new Runnable() { @Override public void run() { if (!mirroring) { setLive(false); stats.setVisibility(View.GONE); status.setText(WaitService.IDLE); if (auto) ui.postDelayed(leave, 700); } } });
    }
    /** Kendiliginden acildiysa kanala don. */
    private final Runnable leave = new Runnable() { @Override public void run() { if (!mirroring) finish(); } };
    private void openVideo() { // lock altinda
        Sync y = sync();
        if (video != null || !surfaceReady || y == null) return;
        video = new VideoPlayer(surface.getHolder().getSurface(), y, new VideoPlayer.Listener() {
            public void size(final int w, final int h) { ui.post(new Runnable() { @Override public void run() { vw = w; vh = h; fit(); setLive(true); } }); }
            public void failed(String why) { say(why); disconnect(); }
        });
        video.config(sps, pps, cw, ch);
    }
    private void stopVideo() { VideoPlayer v; synchronized (lock) { v = video; video = null; if (!mirroring) sps = null; } if (v != null) v.stop(); }

    @Override public void videoConfig(byte[] s, byte[] p, int w, int h) {
        Log.i("Aktarici", "goruntu " + w + "x" + h);
        synchronized (lock) { sps = s; pps = p; cw = w; ch = h; if (video != null) video.config(s, p, w, h); else openVideo(); }
    }
    @Override public void videoFrame(byte[] d, long t, boolean key) { synchronized (lock) { if (video != null) video.frame(d, t, key); } }
    @Override public void audioStarted(int n) { samples = n; }
    @Override public void audioFrame(byte[] d, long t) {
        AudioPlayer a = audio;
        if (a == null) { Sync y = sync(); if (y == null) return; a = new AudioPlayer(y, samples, audioMs); a.gain = gain; audio = a; }
        a.frame(d, t);
    }
    @Override public void audioStopped() { AudioPlayer a = audio; audio = null; if (a != null) a.close(); }
    @Override public void volume(float db) { gain = db <= -144 ? 0 : (float) Math.pow(10, Math.min(0, db) / 20); AudioPlayer a = audio; if (a != null) a.gain = gain; }
    @Override public void log(String m) { Log.w("Aktarici", m); if (m.contains("desteklen")) say(m); }

    private int lastShown; private long lastBytes;
    private final Runnable tick = new Runnable() { @Override public void run() {
        VideoPlayer v; synchronized (lock) { v = video; }
        Server s = server(); Server.Session x = s == null ? null : s.session();
        if (v != null && x != null && x.mirror != null && x.sync != null) {
            AudioPlayer a = audio; AudioStream as = x.audio;
            String t = String.format(Locale.US, "%dx%d  %d fps  %.1f Mbit/s\ngecikme payı %d ms  atlanan %d  sırada %d\nses farkı %d ms  ses kaybı %d  hizalama %d\n%s", v.width, v.height, Math.max(0, v.shown - lastShown),
                Math.max(0, x.mirror.bytes - lastBytes) * 8 / 1e6, x.sync.latency() / 1_000_000, v.dropped, v.waiting(), a == null ? 0 : a.errorMs, as == null ? 0 : as.lost, (a == null ? 0 : a.resyncs) + (as == null ? 0 : as.jumps), v.decoder);
            lastShown = v.shown; lastBytes = x.mirror.bytes;
            stats.setText(t); Log.d("Aktarici", t.replace('\n', ' ') + " atlananSes " + ((a == null ? 0 : a.skippedMs) + (as == null ? 0 : as.jumpedMs)) + " ms");
        }
        stats.setVisibility(showStats && v != null ? View.VISIBLE : View.GONE);
        ui.postDelayed(this, 1000);
    } };
}
