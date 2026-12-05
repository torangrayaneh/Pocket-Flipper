# Pocket Flipper v0.9 – نسخه بهبودیافته

اپلیکیشن اندرویدی ابزارهای تست سخت‌افزاری با داشبورد فارسی، ظاهر حرفه‌ای و معماری تمیز.

## ویژگی‌ها

- داشبورد دسته‌بندی‌شده با فیلتر
- آزمایشگاه وای‌فای (اسکن + ارزیابی امنیت محلی + تحلیل رمز + QR)
- آزمایشگاه بلوتوث (اسکن BLE)
- NFC Reader
- تشخیص IR و USB
- تم تاریک حرفه‌ای (Mint + Orange)
- کاملاً RTL و فارسی

## ساخت APK

### پیش‌نیاز
- Android Studio Ladybug (2024.2+) یا جدیدتر
- JDK 17
- Android SDK 35

### روش سریع

```bash
# کلون یا کپی پروژه
cd PocketFlipperImproved

# ساخت نسخه Debug
./gradlew assembleDebug

# یا نسخه Release (بهینه‌شده)
./gradlew assembleRelease
```

خروجی:
- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release-unsigned.apk`

### با Android Studio
1. File → Open → پوشه `PocketFlipperImproved` را انتخاب کن
2. صبر کن تا Gradle Sync تمام شود
3. Build → Build Bundle(s) / APK(s) → Build APK(s)

### امضای Release (اختیاری)
```bash
# ساخت keystore (فقط بار اول)
keytool -genkey -v -keystore pocket-flipper.jks -keyalg RSA -keysize 2048 -validity 10000 -alias pocket

# سپس در app/build.gradle.kts بخش signingConfigs اضافه کن و assembleRelease بزن
```

## ساختار پروژه

```
app/src/main/java/com/torangrayaneh/pocketflipper/
├── MainActivity.kt              ← منطق سخت‌افزاری + entry
├── data/Models.kt               ← مدل‌ها و لیست ابزارها
├── domain/security/             ← موتور ارزیابی وای‌فای
└── ui/
    ├── theme/                   ← رنگ، تایپوگرافی، تم
    ├── components/              ← کامپوننت‌های قابل استفاده مجدد
    ├── screens/                 ← Home + Detail + WifiLab + BluetoothLab
    └── PocketFlipperApp.kt      ← ناوبری ریشه
```

## مجوزها
- Location (برای اسکن وای‌فای و BLE در نسخه‌های قدیمی)
- Nearby Wi-Fi Devices / Bluetooth Scan & Connect
- NFC
- Internet (فقط برای ML Kit در صورت نیاز)

## نسخه
- versionName: 0.9.0
- versionCode: 9
- minSdk: 26
- targetSdk: 35

---
ساخته‌شده برای عملکرد بهتر، ظاهر منطقی و قابلیت نگهداری بالاتر.
