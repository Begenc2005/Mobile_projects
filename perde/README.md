# Perde

Android için piyano. Kotlin + Jetpack Compose arayüz, C++ (Oboe) ses motoru. İnternet, hesap ve izin istemez.

**Durum:** Aşama 1 / 6: proje iskeleti, ses motoru ve çalan klavye.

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
| `core-midi` | Perde ve nota adları (Aşama 4'te MIDI) |
| `core-ui` | Tema, yazı tipleri, tercihler |
| `feature-piano` | Klavye ve Çalma ekranı |
| `feature-settings` | Ayarlar ve gecikme raporu |
| `feature-learn` | Aşama 5 |
| `feature-studio` | Aşama 4 |

## Ses motorunun kuralları

- `PianoEngine::render()` ses iş parçacığında çalışır: bellek ayırma, kilit, log, dosya ve JNI yok. `renderNeverAllocates` testi bunu denetler.
- Arayüz motora yalnızca `SpscQueue` ile ulaşır ve tek üretici ana iş parçacığıdır.
- Tampon, cihaz ses kesilmesi bildirdikçe bir öbek büyür; bu ayar ses iş parçacığının dışında yapılır.

Yazı tipleri: Instrument Sans ve Bodoni Moda (SIL OFL 1.1, bkz. `licenses/`). Oboe: Apache 2.0.
