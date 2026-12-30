<div align="center">

# Aktarıcı

**iPhone'da Ekran Yansıtma'ya dokun, TV'yi seç. Bitti.**

Android TV'ler için ücretsiz ve reklamsız iPhone ekran yansıtma alıcısı.<br>
Telefona uygulama kurmak gerekmez, görüntü ev ağından dışarı çıkmaz.

![Android TV](https://img.shields.io/badge/Android%20TV-6%2B-4C8DF6)
![Java](https://img.shields.io/badge/Java-saf-A77BF3)
![Lisans](https://img.shields.io/badge/lisans-GPL--3.0-35B871)

### [⬇ Aktarıcı'yı indir](https://github.com/Egertekin1016/aktarici/releases/latest/download/Aktarici.apk)

<img src="docs/tanitim.gif" width="480" alt="iPhone'da Ekran Yansıtma'ya dokunup TV'yi seçince telefon ekranının TV'de açılması">

</div>

## Neden

iPhone ekranını Android TV'ye yansıtan uygulamaların çoğu ya paralı ya da görüntü takılıyor, ses kayıyor. Aktarıcı bunu ücretsiz yapmak ve sesi görüntüyle aynı saate göre çalmak için yazıldı.

## Nasıl kullanılır

1. iPhone ile TV aynı Wi-Fi ağında olsun.
2. iPhone'da Denetim Merkezi'ni aç, **Ekran Yansıtma**'ya dokun.
3. Listeden TV'nin adını seç.

Kumandada **OK** ayarları açar, **Geri** yansıtmayı bitirir.

<img src="docs/bekleme.png" width="720" alt="Aktarıcı'nın üç adımı gösteren bekleme ekranı">

## Neler yapar

| | |
|---|---|
| Görüntü | 1080p, 60 fps'ye kadar, TV'nin donanım çözücüsüyle |
| Ses | Görüntüyle aynı saate göre çalar, kayma sürekli düzeltilir |
| Zayıf Wi-Fi | Gecikme payı kendiliğinden ayarlanır, kaybolan ses paketleri yeniden istenir |
| Arka planda bekleme | Kanal izlerken de bağlanılır, yansıtma bitince önceki ekrana döner |
| Onay | Biri yansıtırken başkası bağlanırsa kumandayla sorulur |

## Başkası bağlanmak isterse

İlk yayın sürerken TV'de sorulur. 20 saniye içinde cevap verilmezse reddedilir.

<img src="docs/onay.png" width="720" alt="Yansıtma sırasında çıkan Reddet ve İzin ver kutusu">

## Ayarlar

<img src="docs/ayarlar.png" width="720" alt="Gecikme, ses kaydırma, çözünürlük, kare hızı, bilgi ekranı ve arka planda bekleme ayarları">

## Kurulum

1. [Aktarici.apk](https://github.com/Egertekin1016/aktarici/releases/latest/download/Aktarici.apk) dosyasını indir.
2. TV'ye USB bellekle ya da `adb install Aktarici.apk` ile kur. TV "bilinmeyen kaynak" izni isteyebilir.
3. Kanal izlerken de bağlanabilmek için Aktarıcı'ya **diğer uygulamaların üzerinde göster** izni ver. TV'nin ayarlarında bulamazsan:

```powershell
adb shell appops set tv.aktarici SYSTEM_ALERT_WINDOW allow
```

> [!NOTE]
> Aktarıcı şifre sormaz. Arka planda bekleme açıkken aynı Wi-Fi'daki herkes yansıtma başlatabilir. İstemezsen Ayarlar'dan **Arka planda bekle**'yi kapat.

## Bilinen sınırlar

- Netflix ve Apple TV gibi korumalı içerikler yansımaz.
- Yalnızca ekran yansıtma desteklenir. Ekransız müzik gönderme ve H.265 yok.
- TCL Smart TV Pro (Android 11) üzerinde denendi. Başka TV'lerde sonuç değişebilir.
- Bazı TV'ler arka plandaki uygulamaları kapatır. Aktarıcı kapatılınca kendini yeniden başlatır, yine de TV listede görünmezse bir kez aç. TCL'de otomatik başlatmayı Güvenlik uygulamasındaki **İzin Koruması → Otomatik Başlatma İzni** yönetir.

## Kaynaktan derleme

Gradle gerekmez. Windows'ta Android Studio, Android SDK (`platforms;android-36.1`, `build-tools;36.1.0`) ve Python 3 kuruluyken:

```powershell
python build.py
```

`Aktarici.apk` oluşur. İlk derlemede sana özel bir imza anahtarı (`imza.keystore`) üretilir; güncelleme yapabilmek için onu sakla, kimseyle paylaşma.

## Kullanılan projeler

- [UxPlay](https://github.com/FDH2/UxPlay) (GPL-3.0): FairPlay çözümü olan `playfair` ve `fairplay_playfair.c` buradan alınıp Java'ya aktarıldı. AirPlay protokolünün ayrıntıları için de bu projeden yararlanıldı.

Aktarıcı'nın Apple ile bağlantısı yoktur. AirPlay, iPhone ve FairPlay, Apple Inc.'in markalarıdır.

## Yapan

**Ege Ertekin** · [GPL-3.0 lisansı](LICENSE)

<sub>Ayarlar'da biraz sabredersen bir şey bulabilirsin.</sub>
