# Perde

Android için piyano. Kotlin + Jetpack Compose arayüz, C++ (Oboe) ses motoru. İnternet, hesap ve izin istemez.

- **Ses:** altı gerçek piyano (Yamaha C5, Steinway B, Kawai, Knight duvar piyanosu, keçe piyano, antika saloon) ve 30 enstrüman daha (Rhodes, klasik ve akustik gitar, arp, yaylılar, keman, çello, üflemeliler, kalimba, marimba, çanlar…); iki sesi birlikte çalma, 12 hazır ses, tel rezonansı, ayarlanabilir uzatma seviyesi, SF2 açma, yankı, ışıltı, bant sıcaklığı, tremolo, koro, eko, ekolayzer
- **Şarkılar:** kamu malı 121 parça (34 düzenleme, 87 tam nota), her birinin kolay sürümü; bekleyen öğrenme modu, puanlı çalma, dinleme, tek el, %25-150 hız, döngü
- **Diller:** English, Русский, Türkçe, Türkmençe; uygulama içinden veya Android 13+ sistem ayarlarından seçilir
- **Çalma yardımcıları:** gerçek davul ve darbuka kayıtlarıyla 14 ritim, katmanlı döngü kaydedici (davulun ölçüsüne uyar), tuşlarda 9 dizi, tek parmakla akor
- **Çalışma:** günlük süre, hedef ve üst üste gün sayacı; müzik hafızası, nota okuma, nota bulma, aralık ve akor tanıma alıştırmaları
- **MIDI:** başka uygulamadan veya dosya yöneticisinden tek dokunuşla açma; grup için yazılmış dosyalar iki ele düzenlenir
- **Müziklerim:** kayıt, WAV ve MIDI paylaşma, her şeyi tek dosyaya yedekleme ve geri yükleme
- **Klavye:** 88 tuş, kaydırma, yakınlaştırma, mini harita, tek/çift/karşılıklı düzen, USB MIDI (pedallar dahil)
- **Görünüm:** notalara tepki veren 12 canlı sahne (Android 13+ gölgelendirici, eskilerde aynı sahnelerin önceden çizilmiş anları), tuşlardan yükselen akışkan duman, cam notalar, temaya özel parçacıklar, şarkı kapakları, akor adları, metronom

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
| `feature-learn` | Şarkı listesi, oyun, çalışma günlüğü ve alıştırmalar |
| `feature-studio` | Müziklerim: kayıtlar, içe ve dışa aktarma |

## Ses motorunun kuralları

- `PianoEngine::render()` ses iş parçacığında çalışır: bellek ayırma, kilit, log, dosya ve JNI yok. `renderNeverAllocates` testi bunu denetler.
- Arayüz motora yalnızca `SpscQueue` ile ulaşır ve tek üretici ana iş parçacığıdır.
- Tampon, cihaz ses kesilmesi bildirdikçe bir öbek büyür; bu ayar ses iş parçacığının dışında yapılır.

## Kaynaklar ve lisanslar

Konser piyanosu: Salamander Grand Piano V3, Alexander Holm, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), kısaltılıp dönüştürüldü. Diğer piyanolar: [VCSL](https://github.com/sgossner/VCSL) ve [Old Piano FB](https://github.com/freepats/old-piano-FB), CC0; `tools/soundfonts/pianos.py` altısını da kaynaklarından yeniden üretir. Diğer enstrümanlar: FluidR3 GM (Frank Wen) ve MuseScore General (S. Christian Collins ve diğerleri), MIT; `tools/soundfonts/build.py`. Piyano dosyaları stereo Vorbis örnekleri ve biçimin boş bıraktığı birkaç üreteç kullanır; bunlar Perde'ye özel uzantılardır.

Notalar: [Mutopia Project](https://www.mutopiaproject.org) dizgileri, parça parça kaynak ve lisans için bkz. `licenses/SCORES.md`. `tools/songs/perform.py` düz notayı ses yüksekliği, pedal ve tempo ile yoruma çevirir. Telifli şarkılar bilerek eklenmemiştir.

Rhodes: jRhodes3c, Jeff Learman, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Davul: MuldjordKit, Lars Muldjord, CC BY 4.0 (Drum samples provided by DrumGizmo.org). Yaylılar ve üflemeliler: [VSCO 2 CE](https://github.com/sgossner/VSCO-2-CE), CC0. Üretim betikleri: `tools/soundfonts/{world,orchestra,drums}.py`. Sahnelerin resimleri: `tools/scenes/render.py`.

Yazı tipleri: Instrument Sans, Bodoni Moda, Kiril harfleri için Golos Text ve Playfair Display; anahtar ve diyez çizimleri Bravura (hepsi SIL OFL 1.1, bkz. `licenses/`). Oboe: Apache 2.0. stb_vorbis: kamu malı.
