/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** TV'yi iPhone'un Ekran Yansitma listesinde gosterir (Bonjour). */
final class Discovery {
    interface Listener { void ready(); void failed(String why); }
    private final NsdManager nsd; private final WifiManager.MulticastLock lock; private final Listener listener;
    private final List<NsdManager.RegistrationListener> active = new ArrayList<>();
    private int ok;

    Discovery(Context c, Server s, Listener l) {
        listener = l;
        nsd = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
        lock = ((WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).createMulticastLock("aktarici");
        lock.setReferenceCounted(false); lock.acquire();
        register(s.name, "_airplay._tcp", s.port(), s.airplayTxt());
        register(s.deviceId.replace(":", "") + "@" + s.name, "_raop._tcp", s.port(), s.raopTxt());
    }
    private void register(String name, String type, int port, Map<String, String> txt) {
        NsdServiceInfo i = new NsdServiceInfo();
        i.setServiceName(name); i.setServiceType(type); i.setPort(port);
        for (Map.Entry<String, String> e : txt.entrySet()) i.setAttribute(e.getKey(), e.getValue());
        NsdManager.RegistrationListener l = new NsdManager.RegistrationListener() {
            @Override public void onServiceRegistered(NsdServiceInfo x) { if (++ok == 2) listener.ready(); }
            @Override public void onRegistrationFailed(NsdServiceInfo x, int code) { synchronized (active) { active.remove(this); } listener.failed("Ağda duyurulamadı (kod " + code + ")"); }
            @Override public void onServiceUnregistered(NsdServiceInfo x) { }
            @Override public void onUnregistrationFailed(NsdServiceInfo x, int code) { }
        };
        synchronized (active) { active.add(l); }
        nsd.registerService(i, NsdManager.PROTOCOL_DNS_SD, l);
    }
    void stop() {
        synchronized (active) {
            for (NsdManager.RegistrationListener l : active) try { nsd.unregisterService(l); } catch (IllegalArgumentException e) { /* kayitli degil */ }
            active.clear();
        }
        lock.release();
    }
}
