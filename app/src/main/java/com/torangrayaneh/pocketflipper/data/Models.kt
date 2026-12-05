package com.torangrayaneh.pocketflipper.data

import androidx.compose.ui.graphics.Color
import com.torangrayaneh.pocketflipper.ui.theme.*

enum class ToolCategory(val title: String, val accent: Color) {
    NETWORK("شبکه و وای‌فای", CategoryWifi),
    BLUETOOTH("بلوتوث و امنیت", CategoryBluetooth),
    HARDWARE("سخت‌افزار جانبی", CategoryHardware),
    LOCAL("ابزارهای محلی گوشی", CategoryLocal),
    GUIDE("راهنما و توسعه", CategoryGuide)
}

enum class ToolStatus {
    READY,           // آماده استفاده روی گوشی
    NEEDS_HARDWARE,  // نیازمند سخت‌افزار جانبی
    IN_DEVELOPMENT,  // در حال توسعه
    GUIDE_ONLY       // فقط راهنما
}

data class ToolItem(
    val id: String,
    val name: String,
    val shortDescription: String,
    val fullDescription: String,
    val requirement: String,
    val category: ToolCategory,
    val status: ToolStatus,
    val icon: String,          // emoji or symbol for now
    val action: String
)

data class BleDeviceInfo(
    val name: String,
    val address: String,
    val rssi: Int,
    val connectable: Boolean
)

data class WifiNetworkInfo(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val frequency: Int,
    val security: String,
    val channel: Int,
    val band: String,
    val signalPercent: Int
)

// Predefined tools list - organized and comprehensive
object ToolsRepository {
    val allTools = listOf(
        // NETWORK
        ToolItem(
            id = "wifi_lab",
            name = "آزمایشگاه وای‌فای",
            shortDescription = "اسکن شبکه، ارزیابی امنیت و تحلیل رمز",
            fullDescription = "اسکن شبکه‌های اطراف، ارزیابی محلی امنیت WPA/WPA2/WPA3/WEP، تحلیل قدرت رمز عبور به صورت آفلاین و اشتراک‌گذاری نتایج به صورت CSV.",
            requirement = "Wi-Fi داخلی گوشی + مجوزهای لازم",
            category = ToolCategory.NETWORK,
            status = ToolStatus.READY,
            icon = "◉",
            action = "wifi"
        ),
        ToolItem(
            id = "wifi_qr",
            name = "خواندن QR وای‌فای",
            shortDescription = "استخراج اطلاعات از QR اشتراک‌گذاری شبکه",
            fullDescription = "خواندن QR کدهای اشتراک‌گذاری وای‌فای از گالری و نمایش SSID، نوع امنیت و رمز (در صورت وجود).",
            requirement = "دسترسی به گالری تصاویر",
            category = ToolCategory.NETWORK,
            status = ToolStatus.READY,
            icon = "▣",
            action = "wifi_qr"
        ),
        ToolItem(
            id = "wifi_usb",
            name = "آداپتورهای USB وای‌فای",
            shortDescription = "شناسایی دانگل‌های 802.11 و سازگاری",
            fullDescription = "راهنمای شناسایی دانگل‌های ALFA، LB-LINK و سایر آداپتورهای USB وای‌فای. بررسی VID/PID و محدودیت‌های Android.",
            requirement = "گوشی با USB-OTG",
            category = ToolCategory.NETWORK,
            status = ToolStatus.GUIDE_ONLY,
            icon = "⇄",
            action = "wifiusb"
        ),

        // BLUETOOTH
        ToolItem(
            id = "ble_lab",
            name = "آزمایشگاه بلوتوث",
            shortDescription = "اسکن BLE، GATT و تحلیل سیگنال",
            fullDescription = "اسکن دستگاه‌های BLE اطراف، اتصال GATT، مشاهده سرویس‌ها و ویژگی‌ها، تحلیل قدرت سیگنال و مدیریت جفت‌سازی.",
            requirement = "Bluetooth LE داخلی گوشی",
            category = ToolCategory.BLUETOOTH,
            status = ToolStatus.READY,
            icon = "ᛒ",
            action = "bluetooth"
        ),
        ToolItem(
            id = "ble_audio",
            name = "خروجی صوتی بلوتوث",
            shortDescription = "مدیریت مسیر صوتی و حجم",
            fullDescription = "بررسی دستگاه‌های صوتی بلوتوث متصل، کنترل حجم مدیا و مسیر خروجی صدا.",
            requirement = "بلوتوث فعال",
            category = ToolCategory.BLUETOOTH,
            status = ToolStatus.READY,
            icon = "♪",
            action = "audio"
        ),

        // HARDWARE
        ToolItem(
            id = "esp32",
            name = "پل ESP32",
            shortDescription = "اتصال و کنترل برد ESP32",
            fullDescription = "جست‌وجو و اتصال به برد ESP32 با firmware اختصاصی از طریق BLE (سرویس Nordic UART). پشتیبانی از فرمان‌های PING، INFO، HELP و RF_CHECK.",
            requirement = "ESP32 با firmware مسیر hardware/esp32-platformio",
            category = ToolCategory.HARDWARE,
            status = ToolStatus.NEEDS_HARDWARE,
            icon = "▦",
            action = "esp32"
        ),
        ToolItem(
            id = "subghz",
            name = "Sub-GHz (CC1101)",
            shortDescription = "رادیو Sub-GHz و پایش سیگنال",
            fullDescription = "راه‌اندازی ماژول CC1101 متصل به ESP32، بررسی وضعیت سخت‌افزار و پایش فعالیت حامل در فرکانس انتخابی. اسکن خودکار هنوز در حال توسعه است.",
            requirement = "ماژول CC1101 + ESP32 با firmware مناسب",
            category = ToolCategory.HARDWARE,
            status = ToolStatus.NEEDS_HARDWARE,
            icon = "電波",
            action = "subghz"
        ),
        ToolItem(
            id = "rfid",
            name = "RFID 125 kHz",
            shortDescription = "خوانشگر فرکانس پایین",
            fullDescription = "راهنمای اتصال ماژول‌های RFID 125 کیلوهرتز مانند RDM6300 به ESP32 و وضعیت پشتیبانی سخت‌افزاری.",
            requirement = "ماژول RFID 125 kHz متصل به ESP32",
            category = ToolCategory.HARDWARE,
            status = ToolStatus.NEEDS_HARDWARE,
            icon = "⊞",
            action = "rfid"
        ),
        ToolItem(
            id = "ibutton",
            name = "iButton / 1-Wire",
            shortDescription = "باس ۱-Wire و کلیدهای تماسی",
            fullDescription = "راهنمای عیب‌یابی باس ۱-Wire و تجهیزات آزمایشگاهی متعلق به شما.",
            requirement = "مبدل ۱-Wire یا رابط مناسب متصل به ESP32",
            category = ToolCategory.HARDWARE,
            status = ToolStatus.NEEDS_HARDWARE,
            icon = "⊕",
            action = "ibutton"
        ),
        ToolItem(
            id = "gpio",
            name = "GPIO / UART",
            shortDescription = "ارتباط سریال و پایه‌های عمومی",
            fullDescription = "بررسی دستگاه‌های USB متصل و راهنمای ارتباط سریال. اتصال مستقیم پایه‌های گوشی به GPIO ممنوع است.",
            requirement = "USB-OTG + مبدل USB-UART یا برد رابط ۳.۳ ولت",
            category = ToolCategory.HARDWARE,
            status = ToolStatus.READY,
            icon = "⇄",
            action = "usb"
        ),
        ToolItem(
            id = "bus",
            name = "I2C / SPI",
            shortDescription = "باس‌های ارتباطی جانبی",
            fullDescription = "راهنمای عیب‌یابی باس‌های I2C و SPI از طریق برد واسط.",
            requirement = "برد واسط USB/BLE و firmware سازگار",
            category = ToolCategory.HARDWARE,
            status = ToolStatus.NEEDS_HARDWARE,
            icon = "⇄",
            action = "bus"
        ),
        ToolItem(
            id = "badusb",
            name = "USB HID آزمایشگاهی",
            shortDescription = "آزمون ورودی صفحه‌کلید",
            fullDescription = "راهنمای آزمون ورودی صفحه‌کلید و بررسی سازگاری USB HID. اجرای خودکار اسکریپت یا فرمان مخرب وجود ندارد.",
            requirement = "ESP32-S3 یا برد USB HID سازگار",
            category = ToolCategory.HARDWARE,
            status = ToolStatus.NEEDS_HARDWARE,
            icon = "⌨",
            action = "badusb"
        ),

        // LOCAL
        ToolItem(
            id = "nfc",
            name = "NFC ۱۳.۵۶ MHz",
            shortDescription = "خواندن تگ‌های سازگار",
            fullDescription = "خواندن شناسه و فناوری تگ‌های NFC سازگار. فقط داده‌های قابل‌خواندن نمایش داده می‌شود.",
            requirement = "گوشی دارای NFC و روشن بودن آن",
            category = ToolCategory.LOCAL,
            status = ToolStatus.READY,
            icon = "▤",
            action = "nfc"
        ),
        ToolItem(
            id = "ir",
            name = "مادون‌قرمز (IR)",
            shortDescription = "فرستنده IR داخلی",
            fullDescription = "بررسی وجود فرستنده IR داخلی برای کنترل لوازم شخصی با پروتکل سازگار.",
            requirement = "گوشی دارای IR blaster یا فرستنده USB جانبی",
            category = ToolCategory.LOCAL,
            status = ToolStatus.READY,
            icon = "⌁",
            action = "ir"
        ),
        ToolItem(
            id = "door",
            name = "ریموت درب و پارکینگ",
            shortDescription = "مدیریت پروفایل ریموت‌ها",
            fullDescription = "صفحه مدیریت ریموت برای کرکره، خودرو و درب خانه. ذخیره نام و نوع به صورت محلی. کپی یا بازپخش کد امنیتی انجام نمی‌شود.",
            requirement = "ریموت اصلی و گیرنده سازگار",
            category = ToolCategory.LOCAL,
            status = ToolStatus.READY,
            icon = "⌂",
            action = "door"
        ),

        // GUIDE
        ToolItem(
            id = "flipper",
            name = "اتصال به Flipper Zero",
            shortDescription = "جست‌وجوی دستگاه واقعی",
            fullDescription = "جست‌وجوی دستگاه Flipper Zero واقعی با BLE فعال و نمایش راهنمای اتصال.",
            requirement = "دستگاه Flipper Zero واقعی با BLE یا USB فعال",
            category = ToolCategory.GUIDE,
            status = ToolStatus.NEEDS_HARDWARE,
            icon = "◈",
            action = "flipper"
        ),
        ToolItem(
            id = "u2f",
            name = "U2F / کلید امنیتی",
            shortDescription = "راهنمای احراز هویت سخت‌افزاری",
            fullDescription = "راهنمای بررسی کلید امنیتی و استانداردهای احراز هویت. گوشی به‌تنهایی جایگزین کلید سخت‌افزاری نیست.",
            requirement = "کلید امنیتی FIDO2/U2F سازگار",
            category = ToolCategory.GUIDE,
            status = ToolStatus.GUIDE_ONLY,
            icon = "🔒",
            action = "u2f"
        ),
        ToolItem(
            id = "apps",
            name = "ابزارهای توسعه",
            shortDescription = "فهرست ابزارهای آموزشی و افزونه‌ها",
            fullDescription = "فهرست ابزارهای آموزشی، ثبت نتایج و راهنمای توسعه افزونه‌ها.",
            requirement = "حافظه گوشی",
            category = ToolCategory.GUIDE,
            status = ToolStatus.GUIDE_ONLY,
            icon = "☰",
            action = "apps"
        )
    )

    fun byCategory(category: ToolCategory) = allTools.filter { it.category == category }
    fun byId(id: String) = allTools.find { it.id == id }
    fun byAction(action: String) = allTools.find { it.action == action }
}
