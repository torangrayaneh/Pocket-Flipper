# Pocket Flipper

اپلیکیشن اندرویدی فارسی برای ابزارهای تست و توسعه سخت‌افزار، با معماری ماژولار و پل سخت‌افزاری ESP32-S3.

## معماری انتخاب‌شده

- **کنترلر:** ESP32-S3
- **رادیوی Sub-GHz:** CC1101 از طریق SPI
- **ارتباط گوشی:** BLE UART (Nordic UART Service) و USB CDC
- **اپلیکیشن:** Android / Kotlin / Jetpack Compose
- **پروتکل پایه:** الهام از معماری و فرمت‌های مستند Flipper Zero؛ نه اجرای مستقیم firmware آن روی Android

## وضعیت پیاده‌سازی این شاخه

- داشبورد و ابزارهای Android موجود در مخزن حفظ شده‌اند.
- صفحه ریموت درب به فرمان‌های وضعیت و اسکن Sub-GHz متصل شده است.
- firmware برای ESP32-S3 و CC1101 اضافه شده است.
- اسکن فعلی دریافت غیرفعال RSSI در فرکانس‌های توسعه‌ای تنظیم‌شده است؛ نتیجه RSSI به‌تنهایی پروتکل یا کد ریموت را تشخیص نمی‌دهد.
- پاسخ‌های متنی BLE در برنامه به‌صورت UTF-8 نمایش داده می‌شوند.
- CI برای ساخت APK و firmware ESP32-S3 در همین شاخه فعال شده است.

## سخت‌افزار و سیم‌کشی

| CC1101 | ESP32-S3 GPIO |
|---|---:|
| VCC | 3V3 |
| GND | GND |
| SCK | 12 |
| SI / MOSI | 11 |
| SO / MISO | 13 |
| CSN | 10 |
| GDO0 | 9 |
| GDO2 | بدون اتصال |

پایه‌ها در firmware با ماکروهای `PF_CC1101_*` قابل تغییر هستند. پیش از اتصال، پین‌آوت دقیق برد را بررسی کنید. به پایه‌های GPIO ولتاژ 5V ندهید.

## فرمان‌های Firmware

- `PING`
- `INFO`
- `HELP`
- `SUBGHZ_STATUS`
- `SUBGHZ_SCAN`
- `SUBGHZ_STOP`

برای جزئیات ساخت و پروتکل به [راهنمای سخت‌افزار](hardware/esp32-platformio/README.md) مراجعه کنید.

## محدوده عملکرد و ایمنی

این پیاده‌سازی Sub-GHz در این مرحله فقط دریافت و پایش غیرفعال را انجام می‌دهد؛ ارسال، کپی، بازپخش کد یا دورزدن سامانه‌های Rolling Code پیاده‌سازی نشده است. برای ریموت‌های متغیر باید از فرایند رسمی Learn/Pair گیرنده و تجهیزات مجاز استفاده شود. فهرست فرکانس‌ها باید با مقررات کشور محل استفاده تطبیق داده شود.

## منابع

- [Flipper Zero documentation](https://docs.flipper.net/)
- [Flipper Zero firmware](https://github.com/flipperdevices/flipperzero-firmware)
- [ESP32-S3 USB Device Stack](https://docs.espressif.com/projects/esp-idf/en/latest/esp32s3/api-reference/peripherals/usb_device.html)
- [RadioLib](https://github.com/jgromes/RadioLib)
