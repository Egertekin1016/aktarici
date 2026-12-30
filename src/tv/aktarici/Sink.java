/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

/** Agdan gelen yayini oynatan taraf. Cagrilar ag thread'lerinden gelir. */
interface Sink {
    /** false: ekran acilamadi, baglanti reddedilsin. */
    boolean sessionStarted(String deviceName);
    void sessionEnded();
    /** Biri yansitirken baskasi baglanmak istiyor; cevap verilene ya da askCancelled gelene kadar ilk yayin surer. */
    void askTakeover(String deviceName, int seconds, Answer answer);
    void askCancelled();
    interface Answer { void reply(boolean allow); }
    void videoConfig(byte[] sps, byte[] pps, int width, int height);
    void videoFrame(byte[] annexB, long remoteNs, boolean key);
    /** samples: bir AAC karesindeki ornek sayisi (iPhone 480 yollar). */
    void audioStarted(int samples);
    /** Sirali AAC-ELD karesi; bloklayabilir. */
    void audioFrame(byte[] aac, long remoteNs);
    void audioStopped();
    void volume(float db);
    void log(String msg);
}
