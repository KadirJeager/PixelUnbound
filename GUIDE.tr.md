# Pixel Unbound — Kurulum ve Kullanım Kılavuzu

**[English](GUIDE.md) | [Türkçe](GUIDE.tr.md)** | [README'ye Dön](README.tr.md)

Bu kılavuz, **Pixel Unbound** modülünü resmî **Public Compute Services (PCS)** ile birlikte sıfırdan kurma, ilk yapılandırma, tüm özellikleri adım adım kullanma ve sorun giderme süreçlerini anlatır.

---

## İçindekiler

1. [Başlamadan Önce (Gereksinimler)](#1-başlamadan-önce-gereksinimler)
2. [Adım Adım Kurulum](#2-adım-adım-kurulum)
3. [Pixel Unbound İlk Açılış ve Kontrol Listesi](#3-pixel-unbound-i̇lk-açılış-ve-kontrol-listesi)
4. [Özellik Özellik Kullanım Kılavuzu](#4-özellik-özellik-kullanım-kılavuzu)
   - [4.1 Resmî PCS Durumu ve Çift Yönlü Aynalama](#41-resmî-pcs-durumu-ve-çift-yönlü-aynalama)
   - [4.2 Telefon & Arama Asistanı](#42-telefon--arama-asistanı)
   - [4.3 Yerel Ses Paketlerini Oluşturma](#43-yerel-ses-paketlerini-oluşturma)
   - [4.4 Pixel Ses Kaydedici](#44-pixel-ses-kaydedici)
   - [4.5 Yapay Zekâ ve Sistem Uygulamaları](#45-yapay-zekâ-ve-sistem-uygulamaları)
   - [4.6 Cihaz İçi Çeviri Modeli ve Hata Ayıklama](#46-cihaz-i̇çi-çeviri-modeli-ve-hata-ayıklama)
5. [Güncelleme ve Kaldırma](#5-güncelleme-ve-kaldırma)
6. [Sorun Giderme](#6-sorun-giderme)

---

## 1. Başlamadan Önce (Gereksinimler)

Kuruluma başlamadan önce aşağıdakilerin hazır olduğundan emin olun:

- **Cihaz ve Sürüm:** **Android 14 (API 34) veya üzeri** çalışan rootlu Google Pixel (`arm64-v8a`).
- **Root Yöneticisi:** **Magisk** veya **KernelSU** (PCS aynalama, ses paketi oluşturma, Pixel Ses Kaydedici bayrakları ve tek dokunuşla uygulama yeniden başlatma için root izni gerekir).
- **Xposed Altyapısı:** **LSPosed** veya **Vector** (Xposed API >= 90).
- **Resmî PCS:** Manifest deposu yapılandırılmış resmî [Public Compute Services (PCS)](https://github.com/KieronQuinn/PublicComputeServices/releases).
- **Konuşma ve TTS Paketleri (İngilizce dışı diller için):**
  - Yerel ses paketlerinin sentezlenebilmesi için **Android Ayarları → Sistem → Diller → Metinden konuşmaya çıkışı** (Google Konuşma Hizmetleri) altında telefon dilinizin (ör. Türkçe) sesini indirin.
  - Pixel Ses Kaydedici, Dolandırıcılık Tespiti ve Hold for Me için Google Konuşma Hizmetleri'nden çevrimdışı konuşma tanıma paketinin yüklü olduğundan emin olun.

---

## 2. Adım Adım Kurulum

### Adım 1: Önce Resmî PCS'yi Kurun ve Yapılandırın

Pixel Unbound, PCS'nin yerine geçen bir çatal değil **tamamlayıcı modüldür**. Manifest indirme ve temel proxy görevlerini resmî PCS yürütür.

1. [Resmî PCS Releases](https://github.com/KieronQuinn/PublicComputeServices/releases) sayfasından güncel APK'yı indirip kurun.
2. **LSPosed / Vector** içinde **Public Compute Services** modülünü açın ve gerekli kapsamlarını (**Google Telefon**, **Konuşma Hizmetleri**, **Pixel Ekran Görüntüleri**, **AICore** vb.) işaretleyin.
3. Telefonu yeniden başlatın.
4. **Public Compute Services** uygulamasını açın, bir **Manifest Deposu** tanımlayın ([resmî PCS XDA konusuna](https://kieronquinn.co.uk/redirect/pcs/xda) bakabilirsiniz), gerekiyorsa cihaz yapılandırmanızı seçin ve manifestlerin senkronize olmasını bekleyin.

### Adım 2: Pixel Unbound'u Kurun

1. [Releases](../../releases) sayfasından `PixelUnbound-v1.0.0.apk` (veya en güncel sürüm) dosyasını indirin.
2. APK'yı cihazınıza kurun.

### Adım 3: LSPosed / Vector Kapsamını Ayarlayın

**LSPosed** veya **Vector** uygulamasını açın, **Pixel Unbound** modülünü etkinleştirin ve aşağıdaki **10 hedefin tamamının** kapsamda işaretli olduğunu doğrulayın:

| Hedef Paket | Görevi |
|---|---|
| `android` (Sistem Çerçevesi) | Bildirim Düzenleyici izin köprüsü ve kalıcı 6 GHz Wi-Fi / Hotspot ülke kodu geçersiz kılması |
| `com.google.android.dialer` | Call Screen, Hold for Me, Direct My Call, Take a Message, Dolandırıcılık Tespiti, Görüşme Notları, ekran yerelleştirme |
| `com.google.android.as` | Bildirim Düzenleyici, Gemini Günlük Özet, Canlı Çeviri dil listeleri |
| `com.google.android.aicore` | Görüşme Notları ve Pixel Ses Kaydedici yapay zekâ özet dili uyarlaması |
| `com.google.android.apps.pixel.agent` | Pixel Screenshots desteklenen dil ve OCR listeleri |
| `com.google.android.apps.weather` | Pixel Hava Durumu cihaz içi yapay zekâ özeti |
| `com.google.android.apps.pixel.aurelius` | Pixel Günlük yapay zekâ yazım araçları |
| `com.google.android.apps.safetyhub` | Kişisel Güvenlik Trafik Kazası Algılama dil ve ülke desteği |
| `com.google.android.apps.pixel.health` | Pixel Termometre Vücut Sıcaklığı (BTS) ülke kilidi açma |
| `com.google.android.tts` | Pixel Ses Kaydedici için SODA dil paketi kancaları |

> **ÖNEMLİ — Pixel Ses Kaydedici'yi kapsama EKLEMEYİN!**
> `com.google.android.apps.recorder` uygulamasını **kesinlikle** LSPosed veya Vector kapsamına eklemeyin. Pixel Ses Kaydedici içindeki `libpairipcore.so` bütünlük koruması Xposed enjeksiyonu algıladığında uygulamayı anında kapatır. Pixel Unbound, Kaydedici'yi dışarıdan root ve `com.google.android.tts` üzerinden yönetir.

### Adım 4: Cihazı Yeniden Başlatın

`android` sistem çerçevesi kancasının ve tüm uygulama kancalarının temiz şekilde yüklenmesi için cihazı bir kez yeniden başlatın.

---

## 3. Pixel Unbound İlk Açılış ve Kontrol Listesi

Yeniden başlatma sonrasında **Pixel Unbound** uygulamasını açın ve yukarıdan aşağıya şu kontrolleri yapın:

1. **Root İzni Verin:** Açılışta gelen Magisk / KernelSU süper kullanıcı isteğini onaylayın.
2. **Modül Durumu** kartını kontrol edin:
   - **Xposed Altyapısı:** **Etkin** görünmelidir.
   - **Root Erişimi:** **Verildi** görünmelidir.
3. **Resmî PCS Durumu** kartını kontrol edin:
   - Kurulu PCS sürümü (ör. `v1.0.6`) görünmelidir.
   - **Manifest Deposu:** Yapılandırılmış depo adresinizi göstermelidir (*Yapılandırılmamış* olmamalıdır).
   - **Arka Plan Proxy Durumu:** **Telefon**, **Konuşma** ve **Ekran Görüntüsü** proxy'lerinin ihtiyacınıza göre **Açık** olduğunu doğrulayın.
   - **Senkronlu Telefon Manifestleri:** 5 Telefon manifestinden (`Call Screen URL`, `Call Screen Sesleri`, `Hold for Me`, `Direct My Call`, `Take a Message`) kaçının eşitlendiğini gösterir.
   - Gerekirse doğrudan PCS'ye geçmek için **Resmî PCS'yi Aç** düğmesini kullanabilirsiniz.
4. **ML Kit Çeviri Modelini İndirin (İngilizce dışındaki diller için):**
   - En alttaki **Cihaz İçi Çeviri Modeli ve Hata Ayıklama → ML Kit Çeviri Modeli** bölümüne inin.
   - **Modeli İndir** düğmesine dokunun. Çeviri tamamen cihaz içinde çalışır; **Görüşme Notları → Önerilen Görevleri Çevir** ve **Bildirim Düzenleyici** için gereklidir.
   - *(Cihaz dili İngilizce ise ek model indirilmesi gerekmez.)*
5. **İstediğiniz Özellikleri Açın ve Google Telefon'u Yeniden Başlatın:**
   - **Telefon & Arama Asistanı** altında bir ayar değiştirdiğinizde üstte uyarı çubuğu çıkar. Yeni kuralların hemen devreye girmesi için **Telefon Uygulamasını Yeniden Başlat** düğmesine dokunun.

---

## 4. Özellik Özellik Kullanım Kılavuzu

### 4.1 Resmî PCS Durumu ve Çift Yönlü Aynalama

Her Telefon özelliği kartının başında **Resmî PCS: \<Özellik\>** anahtarı bulunur:

- Bu anahtarı **Pixel Unbound** içinden açıp kapattığınızda değişiklik doğrudan resmî PCS'ye yazılır (tersi de geçerlidir).
- Arka plan proxy'leri (**Telefon**, **Konuşma**, **Ekran Görüntüsü**) doğrudan **Resmî PCS Durumu** kartından açılıp kapatılabilir.
- Resmî PCS içinde değişiklik yaptıktan sonra sağ üstteki **Durumu yenile** simgesine dokunarak ekranı güncelleyebilirsiniz.

### 4.2 Telefon & Arama Asistanı

#### Call Screen
1. **Resmî PCS: Call Screen** anahtarını açın.
2. **Call Screen Modu** seçimini yapın:
   - **Klasik Duplex** — klasik sabit yanıtlı Call Screen.
   - **Google Telefon Varsayılanı** — Google Telefon'un kendi seçimine dokunmaz.
   - **AICore Destekli Yapay Zekâlı** — desteklenen Pixel cihazlarda Gemini/AICore bağlamsal Call Screen kipini açar.
3. **Telefon Dilinde Call Screen** anahtarını açın.
4. **Call Screen Ses Paketi** satırından yerel ses paketini oluşturun ([Bölüm 4.3](#43-yerel-ses-paketlerini-oluşturma)).
5. **Telefon Uygulamasını Yeniden Başlat**'a dokunun ve **Google Telefon → Ayarlar → Call Screen** bölümünden etkin olduğunu doğrulayın.

#### Hold for Me
1. **Resmî PCS: Hold for Me** anahtarını açın.
2. **Hold for Me Telefon Dilinde** seçeneğini etkinleştirin.
3. **Hold for Me Sesi** satırından ses paketini oluşturun/kaydedin ([Bölüm 4.3](#43-yerel-ses-paketlerini-oluşturma)).
4. İsteğe bağlı: **Hold for Me Her Numarada** seçeneğini açarak yalnızca kayıtlı kurumsal hatlarda değil, SIM ülkenizdeki tüm numaralarda Hold for Me kullanabilirsiniz.

#### Direct My Call
1. **Resmî PCS: Direct My Call** anahtarını açın.
2. **Direct My Call Telefon Dilinde** seçeneğini etkinleştirin (sesli yanıt menülerini telefon dilinde dinleyip tuşları ekranda gösterir).
3. İsteğe bağlı: **Direct My Call Her Numarada** ile SIM ülkenizdeki tüm numaralarda menü ayrıştırmasını açın.
4. İsteğe bağlı: **Mobil Veri ile İndirme** ile model dosyalarının Wi-Fi beklemeden mobil veri üzerinden inmesine izin verin.

#### Take a Message
1. **Resmî PCS: Take a Message** anahtarını açın.
2. **Take a Message Telefon Dilinde** anahtarını açın.
3. **Take a Message Ses Paketi** satırından yerel ses paketini oluşturun ([Bölüm 4.3](#43-yerel-ses-paketlerini-oluşturma)).

#### Dolandırıcılık Tespiti (Scam Detection)
1. **Resmî PCS: Dolandırıcılık Tespiti** anahtarını açın.
2. **Ülke Politikası** seçimini yapın:
   - **Tüm ülkelere izin ver** — SIM/şebeke ülkesine bakılmaksızın tüm ülkelerde açar.
   - **Google Telefon Varsayılanı** — varsayılan ülke denetimini korur.
   - **Yalnızca seçili ülkeye izin ver** — yalnızca seçtiğiniz iki harfli ISO ülke kodu için etkinleştirir (**Ülke Seç** düğmesiyle veya `TR`, `US` yazarak seçebilirsiniz).
3. **Telefon Dilinde Dinleme** anahtarını açarak cihaz içi konuşma tanımanın telefon dilinde çalışmasını sağlayın.

#### Görüşme Notları (Call Notes)
1. **Resmî PCS: Görüşme Notları** anahtarını açın.
2. **Görüşme Notları Mod Onarımı** anahtarını açık tutun (Dialer 242 ve üzeri sürümlerde yapay zekâ özetlerinin kaybolmaması için önerilir).
3. **Görüşme Dilinde Özet** anahtarını açarak AICore'un İngilizce yerine konuşulan dilde özet üretmesini sağlayın.
4. **Önerilen Görevleri Çevir** anahtarını açarak İngilizce önerilen hatırlatma ve takvim görevlerinin cihaz içi ML Kit modeliyle telefon diline çevrilmesini sağlayın.

#### Genel Ayarlar ve Ek Kapılar
- **Arama Kaydı Bip Sesi:** **Google Telefon → Ayarlar → Arama Kaydı** içinde sesli yasal uyarı yerine kısa bip tonu çalma seçeneğini her ülkede görünür kılar.
- **Desteklenmeyen Ülke Yasal Uyarısı:** Görüşme Notları, Arama Kaydı ve Take a Message özelliklerinin desteklenmeyen ülkelerde de başlaması için yedek uyarı dilleri sağlar.
- **Telefon İngilizce Metinlerini Çevir:** Google Telefon'da yalnızca İngilizce gelen Call Screen, Direct My Call, Hold for Me ve spam ekranlarını telefon dilinde gösterir (Türkçe `tr` dahildir).
- **Ek Özellik Kapıları:** Canlı Çeviri, Arama Nedeni ve Arama Kartı için resmî PCS dışında kalan ek Dialer kapılarını açar.

> **Telefon & Arama Asistanı** altında ayar değiştirdikten sonra her zaman **Telefon Uygulamasını Yeniden Başlat** düğmesine dokunun.

---

### 4.3 Yerel Ses Paketlerini Oluşturma

**Call Screen**, **Hold for Me** ve **Take a Message** ses paketleri Android'in yerel Metinden Konuşmaya (TTS) motoruyla **tamamen cihaz içinde** üretilir — dışarıdan ses dosyası indirilmez.

1. Önce özelliği **Google Telefon** içinde açık tutup cihazı **Wi-Fi** bağlantısında biraz bekletin ki Google Telefon temel İngilizce ses dosyalarını indirsin.
2. Pixel Unbound içinde ilgili ses paketi satırındaki duruma bakın:
   - **"Google Telefon henüz temel İngilizce ses dosyalarını indirmemiş"**: Özelliği Wi-Fi'da açık tutup biraz bekledikten sonra **Tekrar Kontrol Et**'e dokunun.
   - **"Android metinden konuşmaya ayarlarından bir \<dil\> sesi yükleyin"**: Android TTS ayarlarından dilinizin sesini kurup **Tekrar Kontrol Et**'e dokunun.
   - **Oluşturulmaya hazır:** **Ses Paketini Oluştur** (Hold for Me için **Sesi Kaydet**) düğmesine dokunun ve işlemin bitmesini bekleyin.
   - **Güncel değil:** Google Telefon temel paketi güncellediyse **Yeniden Oluştur**'a dokunun.
3. Durum **Hazır** göründüğünde **Telefon Uygulamasını Yeniden Başlat**'a dokunun.

*(Not: Yerleşik cümle/ses çevirileri şu an **Türkçe (`tr`)** için dahildir.)*

---

### 4.4 Pixel Ses Kaydedici

Pixel Unbound, `com.google.android.apps.recorder` uygulamasına **Xposed enjekte etmeden** çalışır:

- **Canlı Döküm:** Cihazda uyumlu konuşma paketi varsa canlı metne dökümü telefon dilinde açar (Türkçe `tr-TR` ile canlı doğrulandı).
- **Yapay Zekâ Özeti:** Kaydedici ve AICore tarafını birlikte yapılandırarak kayıt özetlerinin telefon dilinde üretilmesini sağlar.
- **Temiz Ses:** Desteklenen Pixel donanımlarında arka plan gürültü azaltma bayraklarını açar.
- **Konuşmacı Etiketleme *(Deneysel)*:** Diarization bayraklarını ve SODA kancalarını etkinleştirir. Yerel SODA motorundaki `en-us` filtresi nedeniyle İngilizce dışı dillerde geliştirme süreci devam etmektedir.

Bu bölümde değişiklik yaptıktan sonra **Pixel Ses Kaydedici** (ve canlı döküm değişikliğinde **Google Konuşma Hizmetleri**) uygulamasını durdurmaya zorlayıp yeniden açın.

---

### 4.5 Yapay Zekâ ve Sistem Uygulamaları

- **Bildirim Düzenleyici:** Android System Intelligence (`com.google.android.as`) içinde Bildirim Düzenleyici'yi açar ve İngilizce dışındaki bildirimleri sınıflandırma öncesinde cihaz içi ML Kit ile çevirir.
  - *Gereksinim:* `android` ve `com.google.android.as` hedefleri LSPosed/Vector kapsamında olmalı, **ML Kit Çeviri Modeli** indirilmeli ve ilk etkinleştirme sonrası cihaz **yeniden başlatılmalıdır**.
- **Gemini Günlük Özet:** Bir Bakışta alanında Gemini Günlük Özet kartını açar.
- **Canlı Çeviri:** Android System Intelligence çağrı çevirmeni kaynak/hedef dil listelerine telefon dilini ekler.
  - *Sınır:* Pixel 10'un gerçek zamanlı ses klonlamalı Nautilus özelliği her dil çifti için Google'ın ~710 MB'lık kapalı modellerini gerektirir; Google'ın modeli olmayan dillerde (Türkçe gibi) yerelde üretilemez.
- **Pixel Screenshots:** Desteklenen dil ve metin tanıma (OCR) listelerine telefon dilini ekler.
- **Pixel Hava Durumu Yapay Zekâ Özeti:** Hava durumu uygulamasındaki cihaz içi yapay zekâ özetini telefon dilinde açar.
- **Pixel Günlük Yapay Zekâ Özellikleri:** Yazım önerileri, geri bildirim ve değerlendirme özelliklerini telefon dilinde etkinleştirir.
- **Trafik Kazası Algılama:** Kişisel Güvenlik trafik kazası algılama listelerine telefon dilini ve SIM/şebeke ülkesini ekler.
- **Pixel Termometre Vücut Sıcaklığı:** Pixel Termometre (`com.google.android.apps.pixel.health`) uygulamasında vücut sıcaklığı ölçümünü tüm ülkelerde açar. Root üzerinden `thermometer.xml` ve `BTSActivity` bileşenini anında etkinleştirirken, `ThermometerHooks` uygulama güncellemeleri ve SIM değişikliklerinde özelliğin açık kalmasını sağlar.
- **6 GHz Wi-Fi ve Hotspot:** Donanım yazılımının 6 GHz kanallarını kapattığı ülkelerde (`TR` gibi) 6 GHz Wi-Fi ve 6 GHz Hotspot kanallarını açmak için Wi-Fi sürücü ülke kodunu (varsayılan **`DE`**, uygulama içinden değiştirilebilir) geçersiz kılar. `cmd wifi force-country-code` ile anında uygulanır ve `android` (`system_server`) içindeki `WifiSixGhzHooks` kancasıyla yeniden başlatmalarda kalıcı olur.

Bu bölümde ayar değiştirdikten sonra ilgili Google uygulamasını durdurmaya zorlayıp yeniden açın (**Bildirim Düzenleyici** için cihazı yeniden başlatın).

---

### 4.6 Cihaz İçi Çeviri Modeli ve Hata Ayıklama

- **ML Kit Çeviri Modeli:** Mevcut sistem diliniz için cihaz içi çeviri modelinin durumunu gösterir. İndirmek için **Modeli İndir** düğmesine dokunun.
- **Ayrıntılı Xposed Hata Ayıklama Günlüğü:** Yalnızca bir sorunu incelerken veya hata raporu hazırlarken açın. Ayrıntılı kayıtlar LSPosed/Vector modül günlüğüne (`XposedBridge.log`) yazılır; günlük kullanımda **Kapalı** tutmanız önerilir.

---

## 5. Güncelleme ve Kaldırma

### Güncelleme
1. Yeni `PixelUnbound` APK dosyasını mevcut kurulumun üzerine doğrudan kurun (tüm ayarlarınız korunur).
2. Güncel kancaların yüklenmesi için cihazı yeniden başlatın (veya hedef uygulamaları durdurup tekrar açın).
3. Google Telefon temel ses dosyalarını güncellediyse, eski görünen ses paketlerinde **Yeniden Oluştur**'a dokunun.

### Kaldırma
1. **LSPosed / Vector** içinde **Pixel Unbound** modülünü kapatın (isteğe bağlı: varsayılan Phenotype değerlerine dönmek için önce Ses Kaydedici anahtarlarını kapatabilirsiniz).
2. **Pixel Unbound** uygulamasını normal Android uygulaması gibi kaldırın.
3. Cihazı yeniden başlatın. Resmî PCS ve Google uygulamaları etkilenmeden çalışmaya devam eder.

---

## 6. Sorun Giderme

| Belirti | Olası Neden | Çözüm |
|---|---|---|
| **Xposed Altyapısı `Etkin değil` görünüyor** | Modül kapalı veya kapsam eksik | LSPosed/Vector içinde Pixel Unbound'u açın, **10 hedefin** tamamının seçili olduğunu doğrulayıp yeniden başlatın. |
| **Root Erişimi `Eksik` görünüyor** | Süper kullanıcı izni verilmemiş | Magisk / KernelSU içinden Pixel Unbound'a root izni verip sağ üstten **Durumu yenile**'ye dokunun. |
| **Pixel Ses Kaydedici açılırken çöküyor** | `com.google.android.apps.recorder` LSPosed/Vector kapsamına eklenmiş | `com.google.android.apps.recorder` paketini LSPosed/Vector kapsamından **derhal çıkarın** ve Kaydedici'yi yeniden açın. |
| **`Manifest Deposu: Yapılandırılmamış`** veya **`0 / 5 senkronlu`** | Resmî PCS henüz yapılandırılmamış | **Resmî PCS'yi Aç** düğmesine dokunun, manifest deposunu ekleyin, PCS kapsamlarını açıp senkronize edin. |
| **`PCS Telefon proxy'si kapalı`** | Telefon proxy'si kapalı veya Telefon PCS kapsamında değil | **Resmî PCS Durumu** kartında **Telefon** proxy'sini açın, Google Telefon'un resmî PCS kapsamında olduğunu doğrulayıp Telefon uygulamasını yeniden başlatın. |
| **Ses paketi "temel İngilizce ses dosyaları indirilmemiş" diyor** | Google Telefon temel dosyaları henüz indirmemiş | Özelliği Google Telefon içinde açık bırakıp **Wi-Fi** bağlantısında birkaç dakika bekleyin, ardından **Tekrar Kontrol Et**'e dokunun. |
| **Call Screen / Take a Message hâlâ İngilizce konuşuyor** | Ses paketi oluşturulmamış veya Telefon yeniden başlatılmamış | **Telefon Dilinde** anahtarının **Açık** ve ses paketinin **Hazır** olduğunu doğrulayın, ardından **Telefon Uygulamasını Yeniden Başlat**'a dokunun. |
| **Bildirim Düzenleyici Türkçe bildirimleri düzenlemiyor** | ML Kit modeli indirilmemiş veya `android` kancası etkin değil | **ML Kit Çeviri Modeli**'ni indirin, `android` ve `com.google.android.as` hedeflerinin kapsamda olduğunu doğrulayıp cihazı **yeniden başlatın**. |
| **Telefon ayarlarını değiştirdim ama etki etmedi** | Google Telefon eski kanca durumuyla çalışıyor | Pixel Unbound içinde **Telefon Uygulamasını Yeniden Başlat** düğmesine dokunun. |
| **Hata raporu açmak istiyorum** | — | **Ayrıntılı Xposed Hata Ayıklama Günlüğü**'nü açın, sorunu tekrarlayıp LSPosed/Vector günlüklerini dışa aktarın; Pixel modeliniz, Android sürümünüz, PCS sürümünüz ve hedef uygulama sürümüyle [GitHub Issues](../../issues) üzerinden paylaşın. |
