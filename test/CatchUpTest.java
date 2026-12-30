/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;
/** Eski ve yeni kurali ayni sahte hoparlorde kosturur: 60 sn ses, belli araliklarda yavaslayan/duran cihaz. */
public class CatchUpTest {
    static final double B = 480 / 44.1; // kare, ms
    // speed(t): cihazin calma hizi; lead: sesin hedeften kac ms once geldigi
    interface Speed { double at(double ms); }
    static String run(boolean old, Speed sp, double lead) {
        double backlog = 0, now = 0, latency = 0, maxErr = 0, skipped = 0; int cuts = 0; boolean prevDrop = false, settled = false; CatchUp c = new CatchUp();
        final double hw = 40;
        for (double target = lead; target < 60000 + lead; target += B) {
            double arrive = target - lead;
            while (now < arrive || backlog > 90) { now += 1; backlog = Math.max(0, backlog - sp.at(now)); } // yazma bloklar
            double err = now + backlog + hw - (target + latency); boolean drop = false;
            if (old) {
                if (err < -60 || !settled && err < -5) { backlog += -err; settled = true; }
                else if (err > 60) { settled = false; drop = true; } else settled = true;
            } else {
                CatchUp.Do d = c.next((long) (err * 1e6), backlog < B, (long) (now * 1e6)); latency += c.raise() / 1e6;
                if (d == CatchUp.Do.SILENCE) backlog += -err; drop = d == CatchUp.Do.DROP;
            }
            if (drop) { skipped += B; if (!prevDrop) cuts++; } else { backlog += B; if (err > 4) backlog -= .08; else if (err < -4) backlog += .08; }
            prevDrop = drop; if (now > 1000) maxErr = Math.max(maxErr, err);
        }
        return String.format("kesinti %4d  atlanan %6.0f ms  en buyuk gecikme %4.0f ms", cuts, skipped, maxErr);
    }
    static int cuts(String s) { return Integer.parseInt(s.substring(8, 13).trim()); }
    public static void main(String[] a) {
        Object[][] cases = {
            {"normal", (Speed) t -> 1, 250.0}, {"300 ms tek donma", (Speed) t -> t > 20000 && t < 20300 ? 0 : 1, 250.0},
            {"20 sn %70 hiz", (Speed) t -> t > 10000 && t < 30000 ? .7 : 1, 250.0}, {"20 sn %95 hiz", (Speed) t -> t > 10000 && t < 30000 ? .95 : 1, 250.0},
            {"ses gec geliyor", (Speed) t -> 1, -80.0}};
        for (Object[] c : cases) {
            String o = run(true, (Speed) c[1], (Double) c[2]), n = run(false, (Speed) c[1], (Double) c[2]);
            System.out.println(c[0] + "\n   eski: " + o + "\n   yeni: " + n);
            if (cuts(n) > cuts(o) && cuts(o) > 0) throw new AssertionError("yeni daha kotu: " + c[0]);
        }
    }
}
