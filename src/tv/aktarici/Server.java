/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** AirPlay kontrol baglantisi (RTSP). Ayni anda tek telefon; yeni gelen eskisinin yerini alir. */
final class Server {
    static final String MODEL = "AppleTV3,2", VERSION = "220.68", PI = Signature.ID;
    static final long FEATURES = 0x5A7FFEE6L;

    final String name, deviceId; final byte[] seed, publicKey;
    volatile int width = 1920, height = 1080, fps = 60, latencyMs = 100;
    private final Sink sink;
    private final ServerSocket server;
    private volatile boolean running = true;
    private volatile Session active;
    static final int ASK_SECONDS = 20;
    private final java.util.concurrent.atomic.AtomicBoolean asking = new java.util.concurrent.atomic.AtomicBoolean();

    Server(String name, String deviceId, byte[] seed, Sink sink) throws IOException {
        this.name = name; this.deviceId = deviceId; this.seed = seed; this.sink = sink;
        publicKey = Crypto.ed25519Public(seed);
        ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        try { s.bind(new InetSocketAddress(7000)); } catch (IOException e) { s.close(); s = new ServerSocket(0); }
        server = s;
        new Thread(new Runnable() { @Override public void run() { acceptLoop(); } }, "airplay").start();
    }
    int port() { return server.getLocalPort(); }
    Session session() { return active; }
    void stop() {
        running = false;
        try { server.close(); } catch (IOException e) { /* kapaniyor */ }
        disconnect();
    }
    /** Yalniz kapiyi kapatir; ayni port hemen yeniden kullanilabilsin. */
    void closeDoor() { running = false; try { server.close(); } catch (IOException e) { /* kapaniyor */ } }
    void disconnect() { Session s = active; if (s != null) s.close(); }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = server.accept();
                s.setTcpNoDelay(true); s.setKeepAlive(true);
                new Thread(new Runnable() { @Override public void run() { new Session(s).run(); } }, "telefon").start();
            } catch (IOException e) { if (running) sink.log("Bağlantı kabul: " + e); }
        }
    }

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    final class Session {
        private final Socket sock; private final InetAddress phone;
        private final FairPlay fairPlay = new FairPlay();
        private byte[] shared, aesKey, aesIv; private String phoneId; private InputStream input;
        private float volume = 0;
        private boolean closed, announced;
        volatile Sync sync; volatile MirrorStream mirror; volatile AudioStream audio;
        // istek
        private String method, path; private Map<String, String> headers; private byte[] body;
        // cevap
        private String status, type; private byte[] out; private String extra; private boolean hangUp;

        Session(Socket s) { sock = s; phone = s.getInetAddress(); }

        void run() {
            try {
                InputStream in = input = new BufferedInputStream(sock.getInputStream());
                while (read(in)) {
                    status = "200 OK"; type = null; out = new byte[0]; extra = "";
                    handle();
                    write();
                    if (hangUp) break;
                }
            } catch (Exception e) { if (!closed) sink.log("Bağlantı: " + e); }
            close();
        }

        void close() {
            synchronized (this) { if (closed) return; closed = true; }
            try { sock.close(); } catch (IOException e) { /* kapaniyor */ }
            stopAudio(); stopMirror();
            if (sync != null) sync.stop();
            synchronized (Server.this) { if (active == this) active = null; }
            if (announced) sink.sessionEnded();
        }
        private void stopAudio() { AudioStream a = audio; audio = null; if (a != null) a.stop(); }
        private void stopMirror() { MirrorStream m = mirror; mirror = null; if (m != null) m.stop(); }

        private String line(InputStream in) throws IOException {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); int c;
            while ((c = in.read()) >= 0 && c != '\n') { if (c != '\r') b.write(c); if (b.size() > 8192) throw new IOException("uzun satir"); }
            return c < 0 && b.size() == 0 ? null : b.toString("UTF-8");
        }
        private boolean read(InputStream in) throws IOException {
            String l = line(in);
            if (l == null) return false;
            String[] p = l.split(" ");
            if (p.length < 3) throw new IOException("bozuk istek");
            method = p[0]; path = p[1]; headers = new LinkedHashMap<>();
            while ((l = line(in)) != null && !l.isEmpty()) {
                int i = l.indexOf(':');
                if (i > 0) headers.put(l.substring(0, i).trim().toLowerCase(Locale.ROOT), l.substring(i + 1).trim());
            }
            String len = headers.get("content-length");
            int n = len == null ? 0 : Integer.parseInt(len);
            if (n < 0 || n > 8 << 20) throw new IOException("buyuk istek");
            body = new byte[n];
            for (int o = 0; o < n; ) { int r = in.read(body, o, n - o); if (r < 0) return false; o += r; }
            return true;
        }
        private void write() throws IOException {
            StringBuilder h = new StringBuilder("RTSP/1.0 ").append(status).append("\r\n");
            if (headers.containsKey("cseq")) h.append("CSeq: ").append(headers.get("cseq")).append("\r\n");
            h.append("Server: AirTunes/").append(VERSION).append("\r\n").append(extra);
            if (type != null) h.append("Content-Type: ").append(type).append("\r\n");
            h.append("Content-Length: ").append(out.length).append("\r\n\r\n");
            sock.getOutputStream().write(Util.concat(h.toString().getBytes(StandardCharsets.UTF_8), out));
        }
        private void binary(byte[] b) { type = "application/octet-stream"; out = b; }
        private void plist(Object o) { type = "application/x-apple-binary-plist"; out = BPlist.write(o); }
        private void fail(String s) { status = s; }

        private void handle() throws Exception {
            String key = method.equals("GET") || method.equals("POST") ? method + " " + path.split("\\?")[0] : method;
            switch (key) {
                case "GET /info": info(); break;
                case "POST /pair-setup": if (body.length == 32) binary(publicKey); else fail("400 Bad Request"); break;
                case "POST /pair-verify": pairVerify(); break;
                case "POST /fp-setup": {
                    byte[] r = fairPlay.setup(body);
                    if (r != null) binary(r); else { sink.log("Desteklenmeyen FairPlay isteği"); fail("501 Not Implemented"); }
                    break;
                }
                case "OPTIONS": extra = "Public: SETUP, RECORD, PAUSE, FLUSH, TEARDOWN, OPTIONS, GET_PARAMETER, SET_PARAMETER, POST, GET\r\n"; break;
                case "SETUP": setup(); break;
                case "RECORD": extra = "Audio-Latency: 11025\r\nAudio-Jack-Status: connected; type=analog\r\n"; break;
                case "FLUSH": if (audio != null) audio.flush(); break;
                case "GET_PARAMETER":
                    if (new String(body, StandardCharsets.US_ASCII).startsWith("volume")) {
                        type = "text/parameters";
                        out = String.format(Locale.US, "volume: %.6f\r\n", volume).getBytes(StandardCharsets.US_ASCII);
                    }
                    break;
                case "SET_PARAMETER": setParameter(); break;
                case "TEARDOWN": teardown(); break;
                case "POST /feedback": case "POST /audioMode": case "POST /command": break;
                default: sink.log("Bilinmeyen istek: " + key); fail("404 Not Found");
            }
        }

        private void info() {
            List<Object> lat = new ArrayList<>(), fmt = new ArrayList<>();
            for (long t = 100; t <= 101; t++) {
                lat.add(map("type", t, "audioType", "default", "inputLatencyMicros", 0L, "outputLatencyMicros", 0L));
                fmt.add(map("type", t, "audioInputFormats", 0x3fffffcL, "audioOutputFormats", 0x3fffffcL));
            }
            Map<String, Object> d = map("uuid", "e0ff8a27-6738-3d56-8a16-cc53aacee925", "widthPhysical", 0L, "heightPhysical", 0L,
                "width", (long) width, "height", (long) height, "widthPixels", (long) width, "heightPixels", (long) height,
                "rotation", false, "refreshRate", 1.0 / fps, "maxFPS", (long) fps, "overscanned", false, "features", 14L);
            Map<String, Object> r = map("deviceID", deviceId, "macAddress", deviceId, "pk", publicKey, "features", FEATURES, "name", name,
                "pi", PI, "vv", 2L, "statusFlags", 68L, "keepAliveLowPower", true, "sourceVersion", VERSION, "keepAliveSendStatsAsBody", true,
                "model", MODEL, "initialVolume", (double) volume, "audioLatencies", lat, "audioFormats", fmt, "displays", Arrays.<Object>asList(d));
            Object q = BPlist.parseDict(body).get("qualifier");
            if (q instanceof List && ((List<?>) q).contains("txtAirPlay")) r.put("txtAirPlay", txt(airplayTxt()));
            if (q instanceof List && ((List<?>) q).contains("txtRAOP")) r.put("txtRAOP", txt(raopTxt()));
            plist(r);
        }

        private void pairVerify() throws Exception {
            if (body.length == 68 && body[0] == 1) {
                byte[] theirs = Arrays.copyOfRange(body, 4, 36), priv = new byte[32];
                new java.security.SecureRandom().nextBytes(priv);
                byte[] ours = Crypto.x25519Base(priv);
                shared = Crypto.x25519(priv, theirs);
                byte[] sig = Crypto.ed25519Sign(seed, publicKey, Util.concat(ours, theirs));
                byte[] enc = Crypto.aesCtr(Crypto.derive("Pair-Verify-AES-Key", shared), Crypto.derive("Pair-Verify-AES-IV", shared)).doFinal(sig);
                binary(Util.concat(ours, enc));
            } else if (body.length == 68 && body[0] == 0) {
                binary(new byte[0]); // PIN yok: evdeki her telefon kabul edilir, istemci imzasi yetki vermiyor
            } else fail("400 Bad Request");
        }

        private void setup() throws Exception {
            Map<?, ?> req = BPlist.parseDict(body);
            Map<String, Object> res = map();
            if (req.get("ekey") instanceof byte[] && req.get("eiv") instanceof byte[]) {
                byte[] k = fairPlay.decryptKey((byte[]) req.get("ekey"));
                if (k == null) { sink.log("FairPlay anahtarı çözülemedi"); fail("400 Bad Request"); return; }
                String who = req.get("name") == null ? "iPhone" : String.valueOf(req.get("name"));
                phoneId = req.get("deviceID") == null ? phone.getHostAddress() : String.valueOf(req.get("deviceID"));
                if (!mayTakeOver(who)) { sink.log("İzin verilmedi: ikinci telefon"); fail("401 Unauthorized"); hangUp = true; return; }
                aesKey = shared == null ? k : Arrays.copyOf(Crypto.sha512(k, shared), 16);
                aesIv = (byte[]) req.get("eiv");
                Session old;
                synchronized (Server.this) { old = active; active = this; }
                if (old != null && old != this) old.close();
                if (sync != null) sync.stop();
                sync = new Sync(latencyMs);
                res.put("eventPort", 0L);
                res.put("timingPort", (long) sync.start(phone, num(req.get("timingPort"))));
                if (!announced) { if (!sink.sessionStarted(who)) { fail("503 Service Unavailable"); hangUp = true; return; } announced = true; }
            }
            if (req.get("streams") instanceof List) {
                if (aesKey == null) { fail("400 Bad Request"); return; }
                List<Object> streams = new ArrayList<>();
                for (Object o : (List<?>) req.get("streams")) {
                    Map<?, ?> s = (Map<?, ?>) o; int t = num(s.get("type"));
                    if (t == 110) {
                        stopMirror();
                        Object id = s.get("streamConnectionID");
                        mirror = new MirrorStream(aesKey, id instanceof Long ? (Long) id : 0, sync, sink);
                        streams.add(map("type", 110L, "dataPort", (long) mirror.port()));
                    } else if (t == 96) {
                        stopAudio();
                        if (num(s.get("ct")) != 8) { sink.log("Bu ses biçimi desteklenmiyor (yalnız müzik yansıtma): ct=" + s.get("ct")); fail("400 Bad Request"); return; }
                        audio = new AudioStream(phone, num(s.get("controlPort")), num(s.get("spf")) == 512 ? 512 : 480, aesKey, aesIv, sync, sink);
                        streams.add(map("type", 96L, "dataPort", (long) audio.dataPort(), "controlPort", (long) audio.controlPort()));
                    } else sink.log("Bilinmeyen akış türü: " + t);
                }
                res.put("streams", streams);
            }
            plist(res);
        }
        /** Ekran bossa ya da ayni telefon geri geldiyse sormaz. Bekleyen telefon vazgecerse ilk yayina dokunulmaz. */
        private boolean mayTakeOver(String who) throws IOException {
            Session cur = active;
            if (cur == null || cur == this || phoneId.equals(cur.phoneId)) return true;
            if (!asking.compareAndSet(false, true)) return false; // zaten baska biri icin soruluyor
            final Boolean[] reply = {null};
            try {
                sink.askTakeover(who, ASK_SECONDS, new Sink.Answer() { @Override public void reply(boolean allow) { synchronized (reply) { reply[0] = allow; } } });
                long end = System.nanoTime() + ASK_SECONDS * 1_000_000_000L;
                sock.setSoTimeout(200);
                while (running && System.nanoTime() < end) {
                    synchronized (reply) { if (reply[0] != null) return reply[0]; }
                    if (active == null) return true; // ilk yayin bu arada kendi bitti
                    input.mark(1);
                    try {
                        if (input.read() < 0) return false; // telefon vazgecti
                        input.reset();
                        Thread.sleep(200);
                    } catch (java.net.SocketTimeoutException e) { // hala bekliyor
                    } catch (InterruptedException e) { return false; }
                }
                return false;
            } finally {
                sock.setSoTimeout(0);
                asking.set(false);
                sink.askCancelled();
            }
        }
        private int num(Object o) { return o instanceof Number ? ((Number) o).intValue() : 0; }

        private void setParameter() {
            if (!"text/parameters".equals(headers.get("content-type"))) return;
            String s = new String(body, StandardCharsets.US_ASCII).trim();
            if (s.startsWith("volume:")) try { volume = Float.parseFloat(s.substring(7).trim()); sink.volume(volume); } catch (NumberFormatException e) { /* yok say */ }
        }

        private void teardown() {
            Object st = BPlist.parseDict(body).get("streams");
            if (!(st instanceof List)) { hangUp = true; extra = "Connection: close\r\n"; return; }
            for (Object o : (List<?>) st) {
                int t = o instanceof Map ? num(((Map<?, ?>) o).get("type")) : 0;
                if (t == 96) stopAudio(); else if (t == 110) stopMirror();
            }
        }
    }

    Map<String, String> airplayTxt() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("deviceid", deviceId); m.put("features", "0x5A7FFEE6,0x0"); m.put("flags", "0x4"); m.put("model", MODEL);
        m.put("pk", Util.hex(publicKey)); m.put("pi", PI); m.put("srcvers", VERSION); m.put("vv", "2"); m.put("pw", "false");
        return m;
    }
    Map<String, String> raopTxt() {
        Map<String, String> m = new LinkedHashMap<>();
        String[] kv = {"ch", "2", "cn", "0,1,2,3", "da", "true", "et", "0,3,5", "vv", "2", "ft", "0x5A7FFEE6,0x0", "am", MODEL, "md", "0,1,2",
            "rhd", "5.6.0.0", "pw", "false", "sr", "44100", "ss", "16", "sv", "false", "tp", "UDP", "txtvers", "1", "sf", "0x4", "vs", VERSION, "vn", "65537"};
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        m.put("pk", Util.hex(publicKey));
        return m;
    }
    private static byte[] txt(Map<String, String> m) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (Map.Entry<String, String> e : m.entrySet()) {
            byte[] b = (e.getKey() + "=" + e.getValue()).getBytes(StandardCharsets.UTF_8);
            o.write(b.length); o.write(b, 0, b.length);
        }
        return o.toByteArray();
    }
}
