# Kala

<p><img src="docs/badges.svg" alt="Android 8.0 ve üzeri, çevrimdışı, AGPL-3.0-only"></p>

*[English](README.md)*

<img src="docs/logo.svg" width="112" align="right" alt="Kala uygulama simgesi">

Yaklaşık **200 KB**. İnternet izni istemeyen, reklamsız ve çevrimdışı çalışan sade bir namaz vakti uygulaması. Verileriniz cihazınızda kalır.

Bir fotoğraftan küçük. Ama Türkiye'nin **869 ilçesini** (+130 birleşik ilçe), **114 dünya şehrini**, küresel GPS/saat dilimi hesabını, astronomik Hicri takvimi, kıble pusulasını, 21 uyarlanır widget düzenini ve **79 dili** tek bir pakette taşıyor.

**Türkiye’de yayımlanan namaz takvimleriyle uyumlu.**

<p align="center">
  <img src="docs/screenshots/Kala-1.0-01-istanbul.png" width="31%" alt="Beyoğlu, İstanbul için namaz vakitleri">
  <img src="docs/screenshots/Kala-1.0-02-new-york.png" width="31%" alt="New York için kıble pusulası">
  <img src="docs/screenshots/Kala-1.0-03-rome.png" width="31%" alt="Roma için ayarlar">
</p>

## Namaz vakti motoru

Kala, Güneş’in konumunu günde bir kez hesaplayarak beş namaz vaktini ve güneşin doğuş saatini bulur. Çevrimdışı katalog **1.113 konumu** kapsar. Motor yerel saat dilimlerini, yaz saati geçişlerini ve yüksek enlemleri hesaba katar. Hicri ay başları, Ay kavuşumu ve hilal görünürlüğüyle hesaplanır.

## Özellikler

- Sağdan sola yazılan diller için uyarlanmış arayüz ve **79 dil** desteği.
- Kıble pusulası, aylık takvim ve Ramazan imsakiyesi.
- Her namaz için ayrı bildirim sesi, vakit uyarısı ve ön hatırlatma.
- Vakitler ve geri sayım için yeniden boyutlandırılabilir ana ekran bileşenleri.

## Kurulum

Kala, Android 8.0 ve üzerini destekler. [Sürümler](../../releases) sayfasında yayımlanan `Kala-1.0.apk` dosyasını cihazınızda açarak kurabilirsiniz.

### Kaynak Koddan Derleme

JDK 17, Android SDK Platform 36, Python 3 ve Node.js gerekir. `ANDROID_HOME` değişkenini Android SDK dizinine ayarlayın.

```bash
./gradlew coreTest assembleDebug lintDebug
./gradlew assembleRelease
```

### APK Doğrulama

GitHub Actions, imzalı APK’yı etiketlenen kaynak koddan üretir. [Sürümler sayfasında](../../releases) kaynak commit’i ve derleme kaydı yer alır. İndirdiğiniz APK’nın SHA-256 özetini `SHA256SUMS` ile karşılaştırarak yayımlanan dosyayla eşleştiğini kontrol edebilirsiniz.

## Bilinen Sınırlamalar

- Yerel takvimler farklı hesaplama kuralları kullanabilir. Hicri tarihler yerel gözlemlere göre değişebilir.
- Katalog dışındaki GPS konumlarında cihazın saat dilimi kullanılır. Kıble pusulasının doğruluğu cihaz sensörlerine ve çevredeki manyetik parazite bağlıdır.

## Sorumluluk Reddi ve Lisans

- **Bağımsız yazılım.** Kala bağımsız ve açık kaynaklı bir projedir. Herhangi bir dinî kurum, kamu otoritesi veya platform sağlayıcısıyla kurumsal bağı, sponsorluğu ya da onay ilişkisi yoktur.
- **Olduğu gibi sunulur.** Kala [GNU AGPL-3.0-only](LICENSE) kapsamında açık veya örtülü garanti olmaksızın sunulur. Lisansın 15. ve 16. bölümlerine bakın.
