# Pocket Flipper

اپلیکیشن اندرویدی برای ابزارهای تست و توسعه سخت‌افزار، با داشبورد فارسی و تشخیص امکانات موجود در گوشی.

## وضعیت فعلی
- بررسی قابلیت NFC گوشی و خواندن شناسه و فناوری تگ‌های سازگار
- میانبر تنظیمات Bluetooth
- تشخیص وجود فرستنده مادون‌قرمز داخلی
- راهنمای نیازمندی سخت‌افزاری برای هر قابلیت
- آیکون اختصاصی برنامه
- پیوند به مستندات رسمی Flipper Zero

## نقشه سخت‌افزار و ماژول‌ها

| قابلیت | سخت‌افزار موردنیاز |
|---|---|
| NFC 13.56 MHz | NFC داخلی گوشی؛ محدود به API و کنترلر گوشی |
| Bluetooth LE | BLE داخلی گوشی و ماژول سازگار |
| Infrared | فرستنده IR داخلی یا فرستنده USB-C/BLE |
| Sub-GHz | ماژول رادیویی CC1101 با رابط و firmware سازگار |
| RFID 125 kHz | ماژول خواندن RFID فرکانس پایین مانند RDM6300 یا برد سازگار |
| iButton / 1-Wire | مبدل 1-Wire به USB-UART یا برد میکروکنترلری |
| GPIO / UART | USB-OTG و مبدل USB-UART؛ GPIO از طریق برد رابط 3.3V |
| I2C / SPI | برد واسط USB/BLE و firmware سازگار |
| اتصال به Flipper Zero | دستگاه Flipper Zero واقعی با BLE فعال |

## محدودیت مهم
گوشی به‌تنهایی معادل سخت‌افزار Flipper Zero نیست. Flipper Zero از تراشه‌ها و مدارهای اختصاصی برای Sub-GHz، RFID فرکانس پایین، NFC، مادون‌قرمز و GPIO استفاده می‌کند. اپلیکیشن فقط قابلیت‌هایی را فعال می‌کند که گوشی یا ماژول متصل واقعاً پشتیبانی کند.

این پروژه برای آزمایش تجهیزات شخصی یا سامانه‌هایی است که مجوز تست آن‌ها را دارید. قابلیت‌های کپی یا دور زدن کلیدها و کنترل دسترسی در محدوده این برنامه نیستند.

## منابع رسمی و مبنای سازگاری
- [Flipper Zero documentation](https://docs.flipper.net/)
- [Hardware specifications](https://docs.flipper.net/zero/development/hardware/tech-specs)
- [GPIO and modules](https://docs.flipper.net/zero/gpio-and-modules)
- [NFC](https://docs.flipper.net/zero/nfc)
- [Infrared](https://docs.flipper.net/zero/infrared)
- [Mobile app and BLE connection](https://docs.flipper.net/zero/mobile-app)
- [Firmware updates](https://docs.flipper.net/zero/basics/firmware-update)
