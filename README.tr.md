# Pixel Unbound

**[English](README.md) | [Türkçe](README.tr.md)** · **[Installation & Usage Guide (EN)](GUIDE.md) | [Kurulum ve Kullanım Kılavuzu (TR)](GUIDE.tr.md)**

Resmî [Public Compute Services (PCS)](https://github.com/KieronQuinn/PublicComputeServices) ile **yan yana** çalışarak Pixel yapay zekâ, Arama Asistanı (Call Assist) ve Pixel Ses Kaydedici özelliklerini telefonun dilinde ve her ülkede açan bağımsız Xposed/LSPosed modülü.

> **Çatal (fork) değil, tamamlayıcı modül:** Resmî PCS manifest indirici ve temel proxy sağlayıcı olarak hiç dokunulmadan kalır. Pixel Unbound; dil/ülke üst katmanını, cihaz içi yerel TTS ses paketlerini, Pixel Ses Kaydedici desteğini ve diğer Pixel yapay zekâ uygulamalarını tek bir Material 3 APK içinde (tam **Türkçe** ve **İngilizce** arayüzle) sunar.

---

## Özellikler

### Resmî PCS Entegrasyonu
- **Durum Panosu:** Xposed etkinliği, root erişimi, kurulu PCS sürümü, manifest deposu ve senkronize Telefon manifest sayısını tek ekranda gösterir.
- **Çift Yönlü Özellik ve Proxy Aynalama:** Resmî PCS'deki Telefon özelliklerini ve arka plan proxy'lerini (`Telefon`, `Konuşma Hizmetleri`, `Ekran Görüntüsü`) ister Pixel Unbound içinden ister Resmî PCS'den açıp kapatabilirsiniz; iki uygulama otomatik senkronize kalır.

### Google Telefon & Arama Asistanı (`com.google.android.dialer`)
- **Call Screen:** Klasik Duplex, Google Telefon Varsayılanı ve Agentic (AICore) kipleri arasında seçim; telefon dilinde cihaz içi TTS ses paketi oluşturucu.
- **Hold for Me:** Telefon dilinde sesli yanıt paketleri ve SIM ülkesindeki tüm numaralarda kullanım seçeneği.
- **Direct My Call:** Telefon dilinde sesli menü ayrıştırma, tüm numaralarda kullanım ve mobil veri üzerinden model indirme.
- **Take a Message:** Telefon dilinde yerel olarak sentezlenen karşılama ve mesaj ses paketleri.
- **Dolandırıcılık Tespiti (Scam Detection):** Ülke politikası (`Tüm ülkelere izin ver`, `Yalnızca seçili ülke` veya varsayılan) ve telefon dilinde cihaz içi konuşma tanıma.
- **Görüşme Notları (Call Notes):** Dialer 242+ kip düzeltmesi, konuşulan dilde AICore temel modeliyle özetleme ve Önerilen Görevler için cihaz içi ML Kit çevirisi.
- **Genel & Yerelleştirme:** Her ülkede Arama Kaydı bip sesi seçeneği, desteklenmeyen ülke yasal uyarı yedeği, Google Telefon'daki İngilizce ekranların yerelleştirilmesi, ek özellik kapıları ve hızlı soğuk açılış için kalıcı DexKit disk önbelleği.

### Pixel Ses Kaydedici (`com.google.android.apps.recorder` + `com.google.android.tts`)
- **Kaydedici'ye sıfır Xposed enjeksiyonu:** `libpairipcore.so` bütünlük çökmesini tetiklemeden GMS Phenotype v2 bayraklarını ve Google Konuşma Hizmetleri (`com.google.android.tts`) içindeki SODA dil paketi tanımlayıcılarını yönetir.
- **Canlı Döküm (Transkripsiyon):** Telefon dilinde cihaz içi canlı metne dökümü açar (Türkçe `tr-TR` ile canlı doğrulandı).
- **Yapay Zekâ Özeti:** Kaydedici bayraklarını ve AICore özetleme kancalarını telefon diline göre birlikte yapılandırır.
- **Temiz Ses (Clear Voice):** Donanım destekli ses netleştirme bayraklarını etkinleştirir.
- **Konuşmacı Etiketleri *(Deneysel)*:** Diarization bayrakları ve gölge dil paketi kancaları yazıldı ancak yerel SODA motorundaki `en-us` filtresi nedeniyle İngilizce dışı dillerde geliştirme/hata ayıklama süreci devam etmektedir.

### Yapay Zekâ ve Sistem Uygulamaları
- **Bildirim Düzenleyici (`com.google.android.as` + `android`):** Android System Intelligence içinde Bildirim Düzenleyici'yi açar ve gelen bildirimleri yerleşik `system_server` izin kancasıyla (ayrı Magisk modülü gerektirmeden) ML Kit üzerinden cihaz içinde çevirir.
- **Gemini Günlük Özeti:** Android System Intelligence üzerinden Bir Bakışta ekranında Gemini Günlük Özeti'ni etkinleştirir.
- **Pixel Ekran Görüntüleri (`com.google.android.apps.pixel.agent`):** Telefon dilini desteklenen dil ve OCR listelerine ekler.
- **Pixel Hava Durumu Yapay Zekâ Özeti (`com.google.android.apps.weather`):** Cihaz içi yapay zekâ hava durumu özetini telefon dilinde gösterir.
- **Pixel Günlük Yapay Zekâ (`com.google.android.apps.pixel.aurelius`):** Pixel Günlük'te yazma önerileri, yansımalar ve geri bildirimleri telefon dilinde açar.
- **Trafik Kazası Algılama (`com.google.android.apps.safetyhub`):** Telefon dilini ve SIM/şebeke ülkesini Kişisel Güvenlik trafik kazası algılama listelerine ekler.
- **Pixel Termometre Vücut Sıcaklığı (`com.google.android.apps.pixel.health`):** Çerçeve kancaları ve otomatik `BTSActivity` etkinleştirmesiyle vücut sıcaklığı ölçümünü tüm ülkelerde açar.
- **6 GHz Wi-Fi ve Hotspot (`android`):** `system_server` içindeki `WifiCountryCode` ülke kodunu geçersiz kılar (varsayılan `DE`, uygulama içinden seçilebilir) ve root ile anında uygular; yeniden başlatma, SIM güncellemeleri ve Wi-Fi aç/kapa sonrası 6 GHz Wi-Fi ve Hotspot kanalları açık kalır.

---

## Bilinen Sınırlar ve Güncel Durum

- **Cihaz Doğrulaması:** Ağırlıklı olarak **Pixel 10 Pro (Android 16)**, Vector/LSPosed ve Resmî PCS `v1.0.6` üzerinde geliştirilip test edilmiştir. Ana arayüz, PCS çift yönlü aynalama, Google Telefon açılış hızlandırması ve Ses Kaydedici Türkçe Canlı Döküm gerçek cihazda doğrulandı; diğer birçok modül birim testlerinden geçti ve daha geniş canlı kullanım testlerine açıktır.
- **Ses Kaydedici Konuşmacı Etiketleri (İngilizce Dışı):** Yerel SODA filtresi nedeniyle Türkçe (`tr-TR`) için şu an deneysel durumdadır ve üzerinde çalışılmaktadır.
- **Desteklenmeyen Dillerde Sesli Çeviri (Nautilus):** Pixel 10'daki gerçek zamanlı ses klonlamalı Sesli Çeviri özelliği her dil çifti için Google'ın ~710 MB'lık kapalı VoiceLM/SoundStream modellerini gerektirir; Google'ın resmî modeli olmayan diller (Türkçe gibi) yerelde üretilemez.
- **Yerleşik Ses Paketi ve Çeviri Varlıkları:** Dinamik dil kancaları telefonun aktif sistem diline (`Locale.getDefault()`) otomatik uyar; yerleşik metin/ses paketi çevirileri şu an **Türkçe (`tr`)** için dahildir. `app/src/main/assets/` ve `app/src/main/res/values-*/` altına yeni dil ekleyen katkılar (PR) memnuniyetle kabul edilir.

---

## Gereksinimler

- **Android 14 (API 34) veya üzeri** rootlu Google Pixel cihazı (`arm64-v8a`)
- Pixel Unbound'a root izni verilmiş **Magisk** veya **KernelSU**
- **LSPosed** veya **Vector** (Xposed API >= 90)
- Manifest deposu yapılandırılmış resmî **[Public Compute Services (PCS)](https://github.com/KieronQuinn/PublicComputeServices)**

---

## Kurulum

> Adım adım kurulum, her özelliğin ayrıntılı kullanımı, yerel ses paketi oluşturma ve sorun giderme için **[Kurulum ve Kullanım Kılavuzu](GUIDE.tr.md)** ([English Guide](GUIDE.md)) sayfasına bakın.

1. Resmî **Public Compute Services (PCS)** uygulamasını kurun ve manifest deposunu yapılandırın.
2. **[Releases](../../releases)** sayfasından en güncel `PixelUnbound` APK dosyasını indirip kurun.
3. **LSPosed / Vector** içinde **Pixel Unbound** modülünü etkinleştirin ve kapsama şu **10 hedefin** eklendiğini doğrulayın:
   - `android` (Sistem Çerçevesi)
   - `com.google.android.dialer`
   - `com.google.android.as`
   - `com.google.android.aicore`
   - `com.google.android.apps.pixel.agent`
   - `com.google.android.apps.weather`
   - `com.google.android.apps.pixel.aurelius`
   - `com.google.android.apps.safetyhub`
   - `com.google.android.apps.pixel.health`
   - `com.google.android.tts`
   > **Önemli:** `com.google.android.apps.recorder` uygulamasını LSPosed/Vector kapsamına **eklemeyin** — Pixel Ses Kaydedici'deki `libpairipcore.so` Xposed enjeksiyonunda uygulamayı kapatır. Pixel Unbound, Kaydedici'yi dışarıdan root + `com.google.android.tts` ile yönetir.
4. `android` sistem çerçevesi kancasının devreye girmesi için cihazı yeniden başlatın.
5. **Pixel Unbound** uygulamasını açın, root izni verin, PCS durumunu kontrol edin; gerekirse ML Kit çeviri modelini indirin ve Call Screen / Hold for Me / Take a Message ses paketlerini oluşturun.

---

## Kaynaktan Derleme

### Ön Koşullar
- **JDK 21**
- `compileSdk = 36` kurulu **Android SDK** (`platforms;android-36`, `build-tools;36.0.0`)

### Komutlar
```bash
# Birim testlerini çalıştır
./gradlew testDebugUnitTest

# Debug APK derle
./gradlew assembleDebug

# Küçültülmüş (R8) release APK derle
./gradlew assembleRelease
```

Release derlemesini kendi anahtarınızla imzalamak için `local.properties` dosyasına (git dışında tutulur) şu alanları ekleyin:
```properties
storeFile=/anahtar/yolu/release.jks
storePassword=depo_parolasi
keyAlias=anahtar_adi
keyPassword=anahtar_parolasi
```

---

## Teşekkür ve Sorumluluk Reddi

- Pixel Unbound'un değiştirmeden tamamlayıcı olarak birlikte çalıştığı **[Public Compute Services (PCS)](https://github.com/KieronQuinn/PublicComputeServices)** projesi için [Kieron Quinn](https://github.com/KieronQuinn)'e teşekkürler.
- [DexKit](https://github.com/LuckyPray/DexKit), [libsu](https://github.com/topjohnwu/libsu), [Koin](https://insert-koin.io/), Jetpack Compose Material 3 ve Google ML Kit kullanılarak geliştirilmiştir.
- Bu projenin Google LLC ile herhangi bir bağı, ortaklığı veya resmî desteği yoktur. Pixel, Android ve Google Play, Google LLC'nin ticari markalarıdır.

## Lisans

**GNU General Public License v3.0** ile lisanslanmıştır — ayrıntılar için [LICENSE](LICENSE) dosyasına bakın.
