# Yakyn

Aynı ağdaki telefonlar için sohbet, sesli ve görüntülü arama. Kotlin + Jetpack Compose. Sunucu, hesap ve internet gerekmez: iki telefonun aynı Wi-Fi'da (veya birinin hotspot'unda) olması yeter.

- **Etraf:** aynı ağda Yakyn'i açan herkes kendiliğinden görünür
- **Sohbet:** metin, fotoğraf, video, dosya, sesli mesaj; yanıtlama, tepki, düzenleme, herkesten silme, iletme, arama; iletildi ve okundu bilgisi, yazıyor bilgisi
- **Aramalar:** sesli ve görüntülü, birebir veya grup (en çok 8 kişi); kilit ekranında çalma, küçük pencere, kulaklık ve Bluetooth
- **Gruplar:** yöneticiler, grup fotoğrafı; o an ağda olmayan üye, kaçırdığı mesajları sonra herhangi bir üyeden alır
- **Gizlilik:** "herkes" veya "sadece sohbet ettiklerim"; engellenen kişi seni göremez, yazamaz, arayamaz
- **Profil:** fotoğraf, kapak, unvan, hakkında, iletişim bilgileri ve herkesin kendi "ışık" rengi

## Derleme

Gerekenler: JDK 21 ve Android SDK. Platformlar ilk derlemede kendiliğinden iner.

```bash
./gradlew :app:assembleRelease     # APK: app/build/outputs/apk/release
./gradlew :core:test               # ağ çekirdeği: aynı süreçte birkaç telefon
./gradlew :app:testDebugUnitTest   # mesajlaşma ve ekranlar (görüntüler: app/build/screenshots)

# Emülatörde üç kişi: uygulama üç kez kurulur; birbirlerini bulur, yazışır, arar, engeller, grup kurar
./gradlew :app:assembleRelease :app:assembleTwin :app:assembleThird :device-test:assembleDebug -Pyakyn.abis=x86_64
bash tools/device-check.sh
```

GitHub Actions (`build-yakyn-apk.yml`) hepsini her gönderimde çalıştırır. APK, çalışmanın `yakyn-apk` çıktısındadır; `main` dalında ayrıca `yakyn-latest` sürümü olarak yayımlanır.
Güncellemelerin eski sürümün üstüne kurulabilmesi için depo gizli değişkenlerine `YAKYN_KEYSTORE_B64` ve `YAKYN_KEYSTORE_PASSWORD` ekleyin (anahtar takma adı `yakyn`); yoksa her derleme farklı bir deneme anahtarıyla imzalanır.

## Modüller

| Modül | İçerik |
| --- | --- |
| `core` | Android'siz Kotlin: kimlik, şifreleme, keşif, bağlantılar, protokol |
| `app` | Veritabanı (Room), mesajlaşma, dosya aktarımı, aramalar (WebRTC), servis, ekranlar |
| `device-test` | Yayımlanan uygulamayı dışarıdan, bir insan gibi kullanan test |

## Nasıl çalışır

**Keşif.** Her telefon ağa küçük bir işaret paketi yollar (UDP 47771, çoklu yayın ve genel yayın; ikisini de yutan modemler için tek tek adreslere). Pakette isim yoktur, yalnızca rastgele bir numara ve bir kapı bulunur. Bu numarayı duyan, TCP ile bağlanıp tanışır.

**Tanışma.** Önce geçici anahtarlarla (P-256 ECDH) şifreli bir kanal kurulur, sonra iki taraf kendini imzayla tanıtır. Mesajlar AES-256-GCM ile, aramalar WebRTC'nin DTLS-SRTP'siyle şifrelenir.

**Engelleme.** Kimlikten önce iki taraf birbirine "örtü" gönderir: engellediklerinin, o bağlantıya özel karması. Kendini orada bulan uygulama sessizce ayrılır ve kiminle karşılaştığını öğrenmez. Engel sürerken yazılanlar, engel kalkınca da ulaşmaz.

**Sadece sohbet ettiklerim.** İşaret paketine her tanıdık için yalnızca onun tanıyabileceği bir damga eklenir. Yabancılar "burada bir cihaz var" bilgisinden fazlasını görmez; sen onları görmeye devam edersin.

**Mesajlar.** Karşı taraf onaylayana kadar gönderenin telefonunda bekler. Grup mesajları yazarın imzasını taşır, bu yüzden her üye onları güvenle başkasına aktarabilir.

## Sınırlar

- Cihazları birbirinden ayıran ağlarda (çoğu misafir ağı) telefonlar birbirini göremez. Çözüm: telefonlardan birinin hotspot'u.
- Açık bir VPN yerel ağı da kapatabilir; uygulama bunu fark edip söyler.
- Uygulama kapalıyken ulaşılabilir kalmak için sessiz bir bildirim ve pil izni gerekir, çünkü telefonu uyandıracak bir sunucu yoktur.
- Uygulamasını silip yeniden kuran biri ağda yeni bir kişidir; engel eski kimliğe aittir.

## Lisanslar

Wix Madefor (SIL OFL 1.1) ve Phosphor Icons (MIT), bkz. `licenses/`. WebRTC: BSD 3-Clause. Haze, Coil, AndroidX: Apache 2.0.
