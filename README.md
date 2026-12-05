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


## ESP32 bridge (BLE + USB)

نسخه سخت‌افزاری انتخاب‌شده برای توسعه، **ESP32 با BLE و USB** است. پروژه firmware آماده ساخت در مسیر `hardware/esp32-platformio` قرار دارد.

- نام BLE: `PocketFlipper-ESP32`
- پروفایل BLE UART: Nordic UART Service (NUS)
- سرویس: `6E400001-B5A3-F393-E0A9-E50E24DCCA9E`
- دریافت فرمان از گوشی (RX): `6E400002-B5A3-F393-E0A9-E50E24DCCA9E`
- اعلان پاسخ به گوشی (TX): `6E400003-B5A3-F393-E0A9-E50E24DCCA9E`
- فرمان‌های تشخیصی فعلی: `PING`، `INFO` و `HELP`
- USB: سریال 115200؛ در ESP32 معمولی از مبدل USB-UART روی برد و در ESP32-S3 از USB CDC بومی استفاده می‌شود.

برای راه‌اندازی، راهنمای `hardware/esp32-platformio/README.md` را ببینید. این firmware فقط اتصال و سلامت برد را آزمایش می‌کند؛ به‌منزله پیاده‌سازی همه قابلیت‌های Flipper Zero نیست.


## مدیریت ساده ریموت‌ها

- صفحه فارسی مدیریت ریموت برای کرکره فروشگاه، خودرو و درب خانه اضافه شده است.
- نام و نوع هر ریموت به‌صورت محلی روی گوشی ذخیره می‌شود.
- ذخیره پروفایل به معنی خواندن یا کپی سیگنال نیست. firmware فعلی فقط پل BLE/USB را آزمایش می‌کند و دریافت RF با CC1101 هنوز پیاده‌سازی/آزمایش نشده است.
- کدهای Rolling Code یا کلیدهای امنیتی از یک ارسال استخراج یا بازپخش نمی‌شوند؛ ثبت ریموت جایگزین باید از روش رسمی سازنده انجام شود.


## راهنمای سیم‌کشی پیش‌فرض CC1101
- VCC ماژول: فقط 3.3V؛ اتصال 5V می‌تواند ماژول را خراب کند.
- GND به GND مشترک ESP32-S3
- SCK=GPIO18، MISO=GPIO19، MOSI=GPIO23، CSN=GPIO5
- GDO0=GPIO4، GDO2=GPIO2
- این پین‌ها مقدار پیش‌فرض firmware هستند؛ پیش از سیم‌کشی با pinout دقیق برد ESP32-S3 خود تطبیق دهید.
- اپلیکیشن فقط پس از پاسخ فرمان RF_CHECK وضعیت CC1101 را «آماده» نشان می‌دهد. اتصال BLE به‌تنهایی به معنی شناسایی CC1101 نیست.
- برای ثبت ریموت جدید، از روش رسمی Learn/Pair گیرنده استفاده کنید. قبل از Learn دفترچه همان مدل را بخوانید؛ برخی گیرنده‌ها با نگه‌داشتن طولانی دکمه حافظه ریموت‌های قبلی را پاک می‌کنند.
