/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

/**
 * Ses geride ya da onde kaldiginda ne yapilacagina karar verir. Esik asilinca bir kez atlayip farki tamamen kapatir;
 * esigin hemen altinda durup surekli kucuk parcalar atlamaz (kesik kesik ses bundan olur).
 */
final class CatchUp {
    enum Do { PLAY, SILENCE, FADE_OUT, DROP, FADE_IN }
    private static final long MS = 1_000_000L, MIN = 60 * MS, MAX = 200 * MS;

    private boolean started, dropping;
    private long limit = MIN, lastJump;
    int jumps;

    /**
     * err: sesin hedefe gore farki (+ gec). empty: hoparlor tamponu bos, yani atlamak artik kazandirmaz.
     * raise() pozitif donerse ortak gecikme payi o kadar buyutulmeli.
     */
    Do next(long err, boolean empty, long now) {
        raise = 0;
        if (limit > MIN && now - lastJump > 10_000 * MS) limit = MIN;
        if (dropping) {
            if (err > 5 * MS && !empty) return Do.DROP;
            if (err > 5 * MS) raise = err; // paket zaten gec geliyor: atlamaya devam etmek sesi tamamen susturur
            dropping = false; lastJump = now;
            return Do.FADE_IN;
        }
        if (!started) { started = true; if (err < -5 * MS) return Do.SILENCE; }
        if (err < -MIN) { jumps++; return Do.SILENCE; }
        if (err > limit) {
            // kisa surede tekrarliyorsa cihaz yetisemiyor: daha seyrek atla
            limit = now - lastJump < 3_000 * MS && jumps > 0 ? Math.min(MAX, limit * 2) : limit;
            if (err <= limit) return Do.PLAY;
            dropping = true; jumps++; lastJump = now;
            return Do.FADE_OUT;
        }
        return Do.PLAY;
    }
    private long raise;
    long raise() { return raise; }
}
