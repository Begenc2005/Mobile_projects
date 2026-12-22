# Perde

Android için piyano. Kotlin + Jetpack Compose arayüz, C++ (Oboe) ses motoru. İnternet, hesap ve izin istemez.

- **Ses:** kayıtlı konser piyanosu (120 örnek, 4 vuruş gücü) ve 11 enstrüman daha, SF2 açma, üç pedal, yankı, koro, eko, ekolayzer
- **Şarkılar:** kamu malı 23 parça; bekleyen öğrenme modu, puanlı çalma, dinleme, tek el, %25-150 hız, döngü
- **Müziklerim:** kayıt, MIDI ekleme, WAV ve MIDI paylaşma
- **Klavye:** 88 tuş, kaydırma, yakınlaştırma, mini harita, tek/çift/karşılıklı düzen, USB MIDI
- **Görünüm:** 5 tema, sese tepki veren perde, ışık huzmeleri, akor adları, metronom

## Derleme

Gerekenler: JDK 17 veya 21 ve Android SDK. NDK, CMake ve platformlar ilk derlemede kendiliğinden iner.

```bash
./gradlew :app:assembleRelease        # APK: app/build/outputs/apk/release
./gradlew testDebugUnitTest           # Kotlin ve ekran testleri (görüntüler: */build/screenshots)

# Ses motoru testleri; Android araçları gerekmez
cmake -S core-audio/src/hostTest/cpp -B build/engine-tests -DCMAKE_BUILD_TYPE=Release
cmake --build build/engine-tests && ctest --test-dir build/engine-tests --output-on-failure

bash tools/device-check.sh            # bağlı cihaz veya emülatörde uçtan uca kontrol
```

GitHub Actions (`build-perde-apk.yml`) hepsini her gönderimde çalıştırır. APK, çalışmanın `perde-apk` çıktısındadır.
Güncellemelerin eski sürümün üstüne kurulabilmesi için depo gizli değişkenlerine `PERDE_KEYSTORE_B64` ve
`PERDE_KEYSTORE_PASSWORD` ekleyin (anahtar takma adı `perde`); yoksa her derleme farklı bir deneme anahtarıyla imzalanır.

## Modüller

| Modül | İçerik |
| --- | --- |
| `app` | Activity, gezinme, Hilt kökü |
| `core-audio` | C++ motor, Oboe çıkışı, ses odağı, gecikme ölçümü |
| `core-midi` | Notalar, MIDI dosyaları, akor tanıma, şarkı yazımı, kitaplık (Room) |
| `core-ui` | Klavye, sahne ve efektler, temalar, tercihler |
| `feature-piano` | Serbest çalma ekranı |
| `feature-settings` | Ayarlar ve gecikme raporu |
| `feature-learn` | Şarkı listesi ve oyun |
| `feature-studio` | Müziklerim: kayıtlar, içe ve dışa aktarma |

## Ses motorunun kuralları

- `PianoEngine::render()` ses iş parçacığında çalışır: bellek ayırma, kilit, log, dosya ve JNI yok. `renderNeverAllocates` testi bunu denetler.
- Arayüz motora yalnızca `SpscQueue` ile ulaşır ve tek üretici ana iş parçacığıdır.
- Tampon, cihaz ses kesilmesi bildirdikçe bir öbek büyür; bu ayar ses iş parçacığının dışında yapılır.

## Kaynaklar ve lisanslar

Konser piyanosu: Salamander Grand Piano V3, Alexander Holm, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), kısaltılıp dönüştürüldü. Diğer enstrümanlar: FluidR3 GM (Frank Wen) ve MuseScore General (S. Christian Collins ve diğerleri), MIT. `tools/soundfonts/build.py` dosyaları kaynaklarından yeniden üretir. `concert_grand.sf3` stereo Vorbis örnekleri içerir; bu, biçimin Perde'ye özel bir uzantısıdır.

Yazı tipleri: Instrument Sans ve Bodoni Moda (SIL OFL 1.1, bkz. `licenses/`). Oboe: Apache 2.0. stb_vorbis: kamu malı.
