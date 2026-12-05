package com.torangrayaneh.pocketflipper

import com.torangrayaneh.pocketflipper.security.WifiSecurityAudit
import com.torangrayaneh.pocketflipper.security.WifiAuditInput
import com.torangrayaneh.pocketflipper.security.WifiAuditReport
import com.torangrayaneh.pocketflipper.security.WifiSecurityType

import android.Manifest
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothProfile
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.location.LocationManager
import android.view.KeyEvent
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.ConsumerIrManager
import android.hardware.usb.UsbManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloat
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class ToolInfo(val name:String,val description:String,val requirement:String,val available:Boolean?=null,val action:String="info")
private data class BleDeviceInfo(val name:String,val address:String,val rssi:Int,val connectable:Boolean)
private data class WifiNetworkInfo(val ssid:String,val bssid:String,val rssi:Int,val frequency:Int,val security:String,val channel:Int,val band:String,val signalPercent:Int)
private data class GattCharacteristicInfo(val serviceUuid:String,val uuid:String,val properties:Int,val value:String="")

class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {
    private var nfcAdapter:NfcAdapter?=null
    private lateinit var wifiQrPicker:ActivityResultLauncher<String>
    private var readerActive=false
    private var status by mutableStateOf("یک ابزار را انتخاب کنید.")
    private var tools by mutableStateOf(listOf<ToolInfo>())
    private var usbDevices by mutableStateOf(listOf<String>())
    private var bleDevices by mutableStateOf(listOf<BleDeviceInfo>())
    private var wifiNetworks by mutableStateOf(listOf<WifiNetworkInfo>())
    private var pairedBluetoothDevices by mutableStateOf(listOf<String>())
    private var selectedAudioDevice by mutableStateOf<String?>(null)
    private var audioRouteDescription by mutableStateOf("وضعیت خروجی صوتی هنوز بررسی نشده است.")
    private var mediaVolume by mutableStateOf(0)
    private var maxMediaVolume by mutableStateOf(15)
    private var mediaMuted by mutableStateOf(false)
    private var lastNonZeroMediaVolume=5
    private var activeScanner:android.bluetooth.le.BluetoothLeScanner?=null
    private var activeGatt:BluetoothGatt?=null
    private var gattDetails by mutableStateOf(listOf<String>())
    private var gattCharacteristics by mutableStateOf(listOf<GattCharacteristicInfo>())
    private var gattConnected by mutableStateOf(false)
    private var cc1101Ready by mutableStateOf(false)
    private var selectedBleDeviceName by mutableStateOf<String?>(null)
    private var hasBluetoothAudioOutput by mutableStateOf(false)
    private val gattConnectTimeout=Runnable { if(!gattConnected && activeGatt!=null) { runCatching { activeGatt?.disconnect(); activeGatt?.close() }; activeGatt=null; connectionStatus="مهلت اتصال GATT تمام شد؛ دستگاه پاسخ نداد یا اتصال را نپذیرفت." } }
    private var isBleScanning=false
    private var pendingWifiScan=false
    private var pendingBleScan=false
    private var connectionStatus by mutableStateOf("USB-C/OTG و Bluetooth LE آماده بررسی هستند.")
    private val scanHandler=Handler(Looper.getMainLooper())
    private var bleScanCallback:ScanCallback?=null
    private val stopScanTask=Runnable { stopBleScan() }
    private val permissionRequestCode=4102

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter=NfcAdapter.getDefaultAdapter(this)
        wifiQrPicker=registerForActivityResult(ActivityResultContracts.GetContent()) { uri:Uri? ->
            if(uri==null) {
                connectionStatus="انتخاب تصویر QR لغو شد."
            } else {
                connectionStatus="در حال خواندن QR تصویر..."
                try {
                    val image=InputImage.fromFilePath(this,uri)
                    val scanner=BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
                    scanner.process(image)
                        .addOnSuccessListener { codes ->
                            val raw=codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                            if(raw==null) connectionStatus="QR معتبر Wi-Fi در تصویر پیدا نشد."
                            else {
                                val fields=raw.removePrefix("WIFI:").split(";").mapNotNull { part ->
                                    val i=part.indexOf(':')
                                    if(i>0) part.substring(0,i) to part.substring(i+1).replace("\\;", ";") else null
                                }.toMap()
                                val ssid=fields["S"]
                                val password=fields["P"]
                                val security=fields["T"] ?: "نامشخص"
                                if(raw.startsWith("WIFI:") && !ssid.isNullOrBlank() && !password.isNullOrBlank()) {
                                    connectionStatus="QR وای‌فای خوانده شد\nنام شبکه: $ssid\nنوع امنیت: $security\nرمز عبور: $password"
                                } else if(raw.startsWith("WIFI:") && !ssid.isNullOrBlank()) {
                                    connectionStatus="QR وای‌فای خوانده شد\nنام شبکه: $ssid\nاین QR رمز عبور ندارد یا شبکه بدون رمز است."
                                } else connectionStatus="این QR از نوع اشتراک‌گذاری Wi-Fi نیست."
                            }
                        }
                        .addOnFailureListener { e -> connectionStatus="خواندن QR ناموفق بود: ${e.localizedMessage ?: "خطای نامشخص"}" }
                        .addOnCompleteListener { scanner.close() }
                } catch(e:Exception) {
                    connectionStatus="بازکردن تصویر QR ناموفق بود: ${e.localizedMessage ?: "خطای نامشخص"}"
                }
            }
        }
        val ir=getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        val ble=packageManager.hasSystemFeature("android.hardware.bluetooth_le")
        val usb=packageManager.hasSystemFeature("android.hardware.usb.host")
        tools=listOf(
            ToolInfo("Wi-Fi & Password Lab","اسکن شبکه‌های اطراف، تحلیل امنیت و دسترسی به اشتراک‌گذاری QR شبکه متصل از مسیر رسمی Android؛ بدون استخراج رمز شبکه‌های دیگران.","Wi-Fi داخلی گوشی و مجوزهای لازم",true,"wifi"),
            ToolInfo("NFC 13.56 MHz","خواندن شناسه و فناوری تگ‌های سازگار؛ فقط داده‌های قابل‌خواندن نمایش داده می‌شود.","گوشی دارای NFC و روشن بودن آن",nfcAdapter!=null,"nfc"),
            ToolInfo("Bluetooth Security Lab","اسکن BLE، بررسی سرویس‌ها و ویژگی‌های GATT، تحلیل قدرت سیگنال و مدیریت جفت‌سازی از تنظیمات Android.","Bluetooth LE داخلی گوشی",ble,"bluetooth"),
            ToolInfo("ریموت درب و پارکینگ","بررسی سازگاری ریموت و گیرنده، راهنمای ثبت ریموت اصلی و کنترل از طریق کنترلر هوشمند مجاز.","ریموت اصلی و گیرنده سازگار یا کنترلر هوشمند دارای مجوز",true,"door"),
            ToolInfo("پل سخت‌افزاری ESP32","جست‌وجو و اتصال به برد ESP32 از طریق BLE؛ سرویس UART پروژه برای ارتباط داده استفاده می‌شود.","ESP32 با firmware مسیر hardware/esp32-platformio",false,"esp32"),
            ToolInfo("Infrared (IR)","بررسی فرستنده IR داخلی برای کنترل لوازم شخصی با پروتکل سازگار.","گوشی دارای IR blaster یا فرستنده USB جانبی",ir?.hasIrEmitter()==true,"ir"),
            ToolInfo("Sub-GHz","صفحه راه‌اندازی ماژول رادیویی و بررسی وضعیت اتصال؛ فقط تحلیل تجهیزات و سیگنال‌های مجاز.","ماژول CC1101 متصل به ESP32 و firmware اختصاصی",false,"subghz"),
            ToolInfo("RFID 125 kHz","راهنمای اتصال خوانشگر فرکانس پایین و وضعیت پشتیبانی سخت‌افزار.","ماژول خوانش RFID 125 kHz مانند RDM6300 متصل به ESP32",false,"rfid"),
            ToolInfo("iButton / 1-Wire","راهنمای عیب‌یابی باس 1-Wire و تجهیزات آزمایشگاهی متعلق به شما.","مبدل 1-Wire یا رابط مناسب متصل به ESP32",false,"ibutton"),
            ToolInfo("GPIO / UART","بررسی دستگاه USB و راهنمای ارتباط سریال؛ اتصال مستقیم پایه‌های گوشی به GPIO ممنوع است.","USB-OTG + مبدل USB-UART یا برد رابط محافظت‌شده 3.3V",usb,"usb"),
            ToolInfo("I2C / SPI","راهنمای عیب‌یابی باس‌های I2C و SPI از طریق برد واسط.","برد واسط USB/BLE و firmware سازگار",false,"bus"),
            ToolInfo("USB HID / BadUSB آزمایشگاهی","نمایش راهنمای آزمون ورودی صفحه‌کلید و بررسی سازگاری USB HID؛ اجرای خودکار اسکریپت یا فرمان مخرب وجود ندارد.","ESP32-S3 یا برد USB HID سازگار؛ فقط روی دستگاه آزمایشی خودتان",false,"badusb"),
            ToolInfo("U2F / امنیت کلید","راهنمای بررسی کلید امنیتی و استانداردهای احراز هویت؛ گوشی به‌تنهایی جایگزین کلید سخت‌افزاری نیست.","کلید امنیتی FIDO2/U2F سازگار",false,"u2f"),
            ToolInfo("Wi-Fi Devboard","نمایش وضعیت اتصال برد توسعه Wi-Fi و راهنمای تست شبکه آزمایشگاهی مجاز.","برد توسعه Wi-Fi سازگار و firmware مستند",false,"wifidev"),
            ToolInfo("برنامه‌ها و ابزارهای توسعه","فهرست ابزارهای آموزشی، ثبت نتایج و راهنمای توسعه افزونه‌ها.","حافظه گوشی؛ قابلیت‌های رادیویی نیازمند ماژول واقعی",true,"apps"),
            ToolInfo("اتصال به Flipper Zero واقعی","جست‌وجوی دستگاه و نمایش راهنمای اتصال؛ فرمان‌های اختصاصی فقط با پروتکل سازگار فعال می‌شوند.","دستگاه Flipper Zero واقعی با BLE یا USB فعال",false,"flipper"),
            ToolInfo("آداپتورهای Wi-Fi USB","راهنمای شناسایی دانگل‌های 802.11n، ALFA و LB-LINK؛ بررسی VID/PID و سازگاری درایور، بدون فرض پشتیبانی خودکار.","گوشی Android با USB-OTG و درایور کرنل سازگار؛ برای ESP32-S3 درایور اختصاصی لازم است",usb,"wifiusb"),
            ToolInfo("SDR و تحلیل طیف","نمایش راهنمای گیرنده SDR برای مشاهده طیف و پایش سیگنال‌های مجاز؛ ارسال رادیویی ندارد.","گیرنده RTL-SDR سازگار با USB-OTG و درایور مناسب",false,"sdr"),
            ToolInfo("Zigbee / Thread","آموزش شناسایی و عیب‌یابی تجهیزات خانه هوشمند و شبکه آزمایشگاهی.","دانگل هماهنگ‌کننده Zigbee/Thread یا برد رادیویی سازگار",false,"zigbee"),
            ToolInfo("CAN Bus خودرو","آموزش شنود تشخیصی و عیب‌یابی شبکه CAN روی میز آزمایش یا خودروی مجاز.","رابط USB-CAN ایزوله و سازگار؛ اتصال طبق نقشه خودرو",false,"can"),
            ToolInfo("Logic Analyzer","آموزش تحلیل سیگنال‌های دیجیتال و گذرگاه‌های UART، I2C و SPI.","Logic Analyzer USB و نرم‌افزار/درایور سازگار",false,"logic"),
            ToolInfo("GPS / GNSS","آموزش دریافت موقعیت و ثبت مسیر آزمایش‌های میدانی.","گیرنده GNSS USB/BLE یا ماژول GPS متصل به ESP32",false,"gps"),
            ToolInfo("جمر / پایش تداخل رادیویی","بخش آموزشی تشخیص و ثبت تداخل RF و افت کیفیت ارتباط؛ فاقد قابلیت تولید پارازیت یا قطع ارتباط دیگران.","گیرنده SDR یا CC1101 در حالت دریافت، آنتن مناسب و مجوزهای لازم",false,"jammer"),
            ToolInfo("آرشیو و گزارش آزمایش","نمایش وضعیت قابلیت‌ها و راهنمای ثبت نتایج تست در حافظه گوشی.","حافظه داخلی گوشی",true,"archive")
        )
        refreshUsbDevices()
        refreshMediaControls()
        refreshPairedBluetoothDevices()
        setContent {
            PocketFlipperApp(
                status, tools, connectionStatus, usbDevices, bleDevices, wifiNetworks, gattDetails, gattCharacteristics, gattConnected, cc1101Ready,
                pairedBluetoothDevices, selectedAudioDevice, audioRouteDescription, mediaVolume, maxMediaVolume, mediaMuted,
                selectedBleDeviceName, hasBluetoothAudioOutput,
                { handleTool(it) }, { refreshUsbDevices() }, { beginBleScan() }, { scanWifiNetworks() }, { connectBleDevice(it) }, { disconnectBle() }, { testGattCharacteristic(it) }, { uuid, hex -> writeGattCharacteristic(uuid,hex) },
                { refreshPairedBluetoothDevices(true) }, { selectedAudioDevice=it.substringBefore("|"); connectionStatus="دستگاه ${it.substringBefore("|")} انتخاب شد. کنترل‌های رسانه روی خروجی فعال اندروید اعمال می‌شوند." },
                { runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }, { applyMediaVolume(it) }, { toggleMediaMute() }, { sendMediaKey(it) }, { refreshMediaControls() },
                { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
                { wifiQrPicker.launch("image/*") },
                { startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://docs.flipper.net/zero"))) }
            )
        }
    }

    private fun handleTool(item:ToolInfo) {
        when(item.action) {
            "jammer" -> status="بخش جمر در حالت ایمن: این برنامه فقط می‌تواند تداخل رادیویی را با گیرنده سازگار پایش و ثبت کند؛ تولید پارازیت، مسدودسازی Wi-Fi/Bluetooth/GPS یا مختل‌کردن ارتباطات در برنامه پیاده‌سازی نمی‌شود. برای پایش از SDR یا CC1101 در حالت دریافت استفاده کنید."
            "wifiusb" -> { refreshUsbDevices(); status="دانگل‌های Wi-Fi USB: ابتدا از طریق OTG متصل کنید و اسکن USB را اجرا کنید. شناسایی USB به معنی پشتیبانی Wi-Fi نیست؛ مدل چیپ‌ست، VID/PID، درایور Android و پشتیبانی Monitor Mode باید جداگانه تأیید شوند. ESP32-S3 نیز به‌تنهایی درایور عمومی همه دانگل‌ها را ندارد." }
            "sdr","zigbee","can","logic","gps" -> status="${item.name}\nنیازمندی: ${item.requirement}\nاین بخش فعلاً راهنمای سخت‌افزار و سازگاری است؛ عملیات زنده تا اتصال ماژول و پیاده‌سازی درایور فعال نمی‌شود."
            "door" -> status="بخش ریموت درب: فقط راه‌اندازی و عیب‌یابی مجاز. برای ثبت ریموت از روش رسمی Learn/Pair گیرنده و دفترچه سازنده استفاده کنید؛ کپی یا بازپخش کد امنیتی انجام نمی‌شود."
            "nfc" -> startNfc()
            "bluetooth" -> beginBleScan()
            "ir" -> { val m=getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager; status=if(m?.hasIrEmitter()==true) "فرستنده IR داخلی شناسایی شد؛ برای ارسال فرمان به بانک کد و کنترل‌گر سازگار نیاز است." else "این گوشی فرستنده IR داخلی ندارد؛ از فرستنده IR USB-C/BLE سازگار استفاده کنید." }
            "usb" -> { refreshUsbDevices(); status="فهرست USB به‌روزرسانی شد: ${usbDevices.size} دستگاه. ارتباط سریال نیازمند مجوز USB و درایور مناسب است." }
            "esp32" -> { status="در حال جست‌وجوی پل ESP32؛ پس از اتصال BLE، سرویس UART بررسی می‌شود."; beginBleScan() }
            "subghz","rfid","ibutton","bus" -> status="${item.name}: راهنمای ابزار باز شد. سخت‌افزار لازم: ${item.requirement}. درایور اختصاصی این ماژول هنوز در این نسخه موجود نیست."
            "flipper" -> { status="برای اتصال Flipper Zero دستگاه را روشن و BLE را فعال کنید؛ جست‌وجوی دستگاه‌ها آغاز شد."; beginBleScan() }
            "archive" -> status="آرشیو آزمایش‌ها: نتایج زنده NFC و BLE در همین صفحه نمایش داده می‌شوند؛ خروجی فایل گزارش هنوز آماده نیست."
            else -> status="${item.name}\nنیازمندی: ${item.requirement}\nوضعیت: ${if(item.available==true) "قابل بررسی روی گوشی" else "نیازمند سخت‌افزار جانبی"}."
        }
    }

    private fun audioManager():AudioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun refreshMediaControls() {
        try {
            val audio=audioManager()
            maxMediaVolume=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            mediaVolume=audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0,maxMediaVolume)
            mediaMuted=mediaVolume==0
            if(mediaVolume>0) lastNonZeroMediaVolume=mediaVolume
            val bluetoothOutputs=audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
                it.type==android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type==android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
            hasBluetoothAudioOutput=bluetoothOutputs.isNotEmpty()
            audioRouteDescription=if(bluetoothOutputs.isEmpty()) {
                "خروجی Bluetooth صوتی متصل شناسایی نشد؛ اسپیکر را از تنظیمات Android وصل کنید."
            } else {
                "خروجی(های) Bluetooth متصل: "+bluetoothOutputs.joinToString("، ") { it.productName?.toString()?.ifBlank { "دستگاه صوتی Bluetooth" } ?: "دستگاه صوتی Bluetooth" }
            }
        } catch(e:Exception) {
            audioRouteDescription="خواندن وضعیت خروجی صوتی ممکن نشد: ${e.message ?: "خطای نامشخص"}"
        }
    }

    private fun refreshPairedBluetoothDevices(requestPermission:Boolean=false) {
        if(Build.VERSION.SDK_INT>=31 && ActivityCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) {
            pairedBluetoothDevices=emptyList()
            if(requestPermission) ActivityCompat.requestPermissions(this,arrayOf(Manifest.permission.BLUETOOTH_CONNECT),permissionRequestCode)
            return
        }
        try {
            val adapter=BluetoothAdapter.getDefaultAdapter()
            pairedBluetoothDevices=adapter?.bondedDevices?.map {
                "${it.name ?: "دستگاه بدون نام"}|${it.address}"
            }?.sortedBy { it.substringBefore("|").lowercase() } ?: emptyList()
        } catch(_:SecurityException) {
            pairedBluetoothDevices=emptyList()
            connectionStatus="برای مشاهده دستگاه‌های جفت‌شده، مجوز Bluetooth لازم است."
        }
        refreshMediaControls()
    }

    private fun applyMediaVolume(value:Int) {
        try {
            val level=value.coerceIn(0,maxMediaVolume)
            audioManager().setStreamVolume(AudioManager.STREAM_MUSIC,level,0)
            mediaVolume=level
            mediaMuted=level==0
            if(level>0) lastNonZeroMediaVolume=level
        } catch(e:Exception) {
            connectionStatus="تغییر صدای رسانه ممکن نشد: ${e.message ?: "خطای نامشخص"}"
        }
    }

    private fun toggleMediaMute() {
        if(mediaMuted || mediaVolume==0) applyMediaVolume(lastNonZeroMediaVolume.coerceIn(1,maxMediaVolume))
        else {
            lastNonZeroMediaVolume=mediaVolume
            applyMediaVolume(0)
        }
        connectionStatus=if(mediaMuted) "صدای رسانه قطع شد؛ این عمل صدای خروجی فعال گوشی را صفر می‌کند." else "صدای رسانه دوباره فعال شد."
    }

    private fun sendMediaKey(keyCode:Int) {
        try {
            val now=android.os.SystemClock.uptimeMillis()
            val audio=audioManager()
            audio.dispatchMediaKeyEvent(KeyEvent(now,now,KeyEvent.ACTION_DOWN,keyCode,0))
            audio.dispatchMediaKeyEvent(KeyEvent(now,now,KeyEvent.ACTION_UP,keyCode,0))
            connectionStatus="فرمان رسانه ارسال شد؛ اجرای آن به پشتیبانی برنامه پخش‌کننده فعال بستگی دارد."
        } catch(e:Exception) {
            connectionStatus="ارسال فرمان رسانه ممکن نشد: ${e.message ?: "خطای نامشخص"}"
        }
    }

    private fun refreshUsbDevices() {
        val manager=getSystemService(Context.USB_SERVICE) as UsbManager
        usbDevices=manager.deviceList.values.map {
            "USB device • VID %04X / PID %04X • %s".format(it.vendorId,it.productId,it.productName ?: it.deviceName)
        }
        connectionStatus=if(usbDevices.isEmpty()) "هیچ دستگاه USB شناسایی نشد؛ ماژول را با کابل OTG وصل و دوباره جست‌وجو کنید." else "دستگاه USB شناسایی شد؛ برای ارتباط سریال، درایور مناسب ماژول لازم است."
    }

    private fun scanWifiNetworks() {
        if(ActivityCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
            pendingWifiScan=true
            ActivityCompat.requestPermissions(this,arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),permissionRequestCode)
            connectionStatus="برای مشاهده شبکه‌های اطراف، مجوز مکان هنگام استفاده را تأیید کنید."
            return
        }
        pendingWifiScan=false
        val manager=applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if(!manager.isWifiEnabled) {
            connectionStatus="Wi-Fi خاموش است؛ آن را از تنظیمات Android روشن کنید."
            runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            return
        }
        val locationManager=getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val locationEnabled=if(Build.VERSION.SDK_INT>=28) locationManager.isLocationEnabled else {
            runCatching { locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) || locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
        }
        if(!locationEnabled) {
            connectionStatus="برای اسکن شبکه‌های اطراف، سرویس مکان Android باید روشن باشد. پس از روشن‌کردن، دوباره اسکن کنید."
            runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            return
        }
        try {
            val scanStarted=manager.startScan()
            connectionStatus=if(scanStarted) "اسکن Wi-Fi آغاز شد؛ در حال دریافت نتایج..." else "Android اسکن تازه را به‌دلیل محدودیت دفعات نپذیرفت؛ نتایج ذخیره‌شده سیستم بررسی می‌شوند."
            scanHandler.postDelayed({
                try {
                    wifiNetworks=manager.scanResults.map { result ->
                        val frequency=result.frequency
                        val band=when {
                            frequency in 2400..2500 -> "2.4 GHz"
                            frequency in 4900..5900 -> "5 GHz"
                            frequency in 5925..7125 -> "6 GHz"
                            else -> "باند نامشخص"
                        }
                        val channel=when {
                            frequency==2484 -> 14
                            frequency in 2412..2472 -> (frequency-2407)/5
                            frequency in 5000..5900 -> (frequency-5000)/5
                            frequency in 5925..7125 -> (frequency-5950)/5
                            else -> 0
                        }
                        val caps=result.capabilities.uppercase()
                        val security=when {
                            caps.contains("WPA3") || caps.contains("SAE") -> "WPA3"
                            caps.contains("WPA2") -> "WPA2"
                            caps.contains("WPA") -> "WPA"
                            caps.contains("WEP") -> "WEP"
                            caps.contains("ESS") || caps.isBlank() -> "باز / بدون رمز"
                            else -> "امنیت نامشخص"
                        }
                        val signalPercent=((result.level+100)*2).coerceIn(0,100)
                        WifiNetworkInfo(result.SSID.ifBlank { "شبکه مخفی" },result.BSSID ?: "نامشخص",result.level,frequency,security,channel,band,signalPercent)
                    }.distinctBy { it.bssid }.sortedByDescending { it.rssi }.take(50)
                    connectionStatus=if(wifiNetworks.isEmpty()) {
                        if(scanStarted) "اسکن تمام شد اما شبکه‌ای گزارش نشد؛ مجوز مکان، روشن‌بودن مکان و فاصله از روتر را بررسی کنید."
                        else "نتیجه تازه‌ای در دسترس نیست؛ Android اسکن Wi-Fi را محدود کرده است. کمی بعد دوباره تلاش کنید."
                    } else {
                        "اسکن Wi-Fi تمام شد: ${wifiNetworks.size} شبکه • مرتب‌شده بر اساس قدرت سیگنال${if(scanStarted) "" else " • ممکن است نتایج ذخیره‌شده باشند"}."
                    }
                } catch(e:SecurityException) {
                    connectionStatus="دسترسی به نتایج Wi-Fi رد شد؛ مجوز مکان را بررسی کنید."
                } catch(e:Exception) {
                    connectionStatus="خواندن نتایج Wi-Fi ناموفق بود: ${e.message ?: "خطای نامشخص"}"
                }
            },2200)
        } catch(e:Exception) {
            connectionStatus="اسکن Wi-Fi ناموفق بود: ${e.message ?: "خطای نامشخص"}"
        }
    }

    private fun beginBleScan() {
        val required=if(Build.VERSION.SDK_INT>=31) arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing=required.filter { ActivityCompat.checkSelfPermission(this,it)!=PackageManager.PERMISSION_GRANTED }
        if(missing.isNotEmpty()) {
            pendingBleScan=true
            ActivityCompat.requestPermissions(this,missing.toTypedArray(),permissionRequestCode)
            connectionStatus="برای جست‌وجوی BLE مجوز لازم درخواست شد."
            return
        }
        pendingBleScan=false
        startBleScanNow()
    }

    private fun startBleScanNow() {
        val adapter=BluetoothAdapter.getDefaultAdapter()
        if(adapter==null) { connectionStatus="این گوشی Bluetooth ندارد."; return }
        if(!adapter.isEnabled) { connectionStatus="ابتدا Bluetooth را روشن کنید."; runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }; return }
        val scanner=adapter.bluetoothLeScanner
        if(scanner==null) { connectionStatus="اسکنر BLE در دسترس نیست."; return }
        bleDevices=emptyList()
        val callback=object:ScanCallback() {
            override fun onScanResult(callbackType:Int,result:ScanResult) {
                val name=runCatching { result.device.name }.getOrNull() ?: result.scanRecord?.deviceName ?: "بدون نام"
                val device=BleDeviceInfo(name,result.device.address,result.rssi,result.isConnectable)
                runOnUiThread {
                    val old=bleDevices.firstOrNull { it.address==device.address }
                    if(old==null) bleDevices=(bleDevices+device).sortedByDescending { it.rssi }.take(50)
                    else if(old.connectable!=device.connectable || kotlin.math.abs(old.rssi-device.rssi)>=3 || (old.name=="بدون نام" && device.name!="بدون نام"))
                        bleDevices=bleDevices.map { if(it.address==device.address) device else it }.sortedByDescending { it.rssi }
                }
            }
            override fun onScanFailed(errorCode:Int) { runOnUiThread { connectionStatus="اسکن BLE ناموفق بود؛ کد خطا: $errorCode" } }
        }
        try {
            bleScanCallback=callback
            activeScanner=scanner
            scanner.startScan(null,ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),callback)
            isBleScanning=true
            connectionStatus="جست‌وجوی BLE با حساسیت بالا به مدت ۱۰ ثانیه فعال شد. دستگاه‌های قابل‌اتصال از Beacon جدا نمایش داده می‌شوند."
            scanHandler.removeCallbacks(stopScanTask)
            scanHandler.postDelayed(stopScanTask,10_000)
        } catch (_:SecurityException) { connectionStatus="مجوز Bluetooth داده نشده است." }
    }

    private fun connectBleDevice(address:String) {
        val selected=bleDevices.firstOrNull { it.address==address }
        if(selected?.connectable==false) { connectionStatus="این دستگاه Beacon و غیرقابل‌اتصال است؛ اتصال GATT برای آن امکان‌پذیر نیست."; return }
        stopBleScan()
        if(Build.VERSION.SDK_INT>=31 && ActivityCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,arrayOf(Manifest.permission.BLUETOOTH_CONNECT),permissionRequestCode)
            connectionStatus="برای اتصال به دستگاه، مجوز Bluetooth لازم است. پس از تأیید دوباره دستگاه را انتخاب کنید."
            return
        }
        try {
            activeGatt?.disconnect()
            activeGatt?.close()
            activeGatt=null
            gattDetails=emptyList()
            gattCharacteristics=emptyList()
            gattConnected=false
            cc1101Ready=false
            selectedBleDeviceName=selected?.name ?: "دستگاه BLE"
            val adapter=BluetoothAdapter.getDefaultAdapter() ?: run { connectionStatus="Bluetooth در دسترس نیست."; return }
            val device=adapter.getRemoteDevice(address)
            connectionStatus="در حال اتصال GATT به $address ..."
            scanHandler.removeCallbacks(gattConnectTimeout)
            scanHandler.postDelayed(gattConnectTimeout,15_000)
            activeGatt=device.connectGatt(this,false,object:BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt:BluetoothGatt,statusCode:Int,newState:Int) {
                    runOnUiThread {
                        if(statusCode==BluetoothGatt.GATT_SUCCESS && newState==BluetoothProfile.STATE_CONNECTED) {
                            scanHandler.removeCallbacks(gattConnectTimeout)
                            gattConnected=true
                            connectionStatus="اتصال GATT برقرار شد؛ در حال کشف سرویس‌ها..."
                            if(Build.VERSION.SDK_INT>=31 && ActivityCompat.checkSelfPermission(this@MainActivity,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) {
                                connectionStatus="مجوز Bluetooth برای کشف سرویس‌ها لازم است."
                            } else if(!gatt.discoverServices()) connectionStatus="اتصال برقرار شد، اما شروع کشف سرویس‌ها ناموفق بود."
                        } else if(newState==BluetoothProfile.STATE_DISCONNECTED) {
                            connectionStatus=if(statusCode==8) "مهلت اتصال تمام شد (GATT timeout). دستگاه ممکن است از محدوده خارج شده، اتصال را نپذیرد یا تبلیغات BLE آن قابل‌اتصال نباشد." else "اتصال قطع شد (کد وضعیت: $statusCode). دستگاه ممکن است اتصال را نپذیرد."
                            gattDetails=emptyList()
                            gattCharacteristics=emptyList()
                            gattConnected=false
                            scanHandler.removeCallbacks(gattConnectTimeout)
                            if(activeGatt===gatt) { activeGatt?.close(); activeGatt=null }
                        } else if(statusCode!=BluetoothGatt.GATT_SUCCESS) {
                            connectionStatus="اتصال GATT ناموفق بود؛ کد خطا: $statusCode"
                        }
                    }
                }
                override fun onServicesDiscovered(gatt:BluetoothGatt,statusCode:Int) {
                    val rows=if(statusCode==BluetoothGatt.GATT_SUCCESS) {
                        gatt.services.flatMap { service ->
                            val header="سرویس: ${gattUuidName(service.uuid.toString())} • ${service.uuid}"
                            listOf(header)+service.characteristics.map { ch ->
                                val flags=buildList {
                                    if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0) add("خواندن")
                                    if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE!=0 || ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE!=0) add("نوشتن")
                                    if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY!=0) add("Notify")
                                    if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE!=0) add("Indicate")
                                }.joinToString("، ").ifEmpty { "بدون عملیات عمومی" }
                                "  • ${ch.uuid} — $flags"
                            }
                        }
                    } else listOf("کشف سرویس‌ها ناموفق بود؛ کد: $statusCode")
                    val characteristics=if(statusCode==BluetoothGatt.GATT_SUCCESS) gatt.services.flatMap { service -> service.characteristics.map { ch -> GattCharacteristicInfo(service.uuid.toString(),ch.uuid.toString(),ch.properties) } } else emptyList()
                    // Automatically subscribe to the ESP32 Nordic-UART TX characteristic so command replies appear in the app.
                    if(statusCode==BluetoothGatt.GATT_SUCCESS) {
                        val tx= gatt.services.asSequence().flatMap { it.characteristics.asSequence() }.firstOrNull { it.uuid.toString().equals("6e400003-b5a3-f393-e0a9-e50e24dcca9e",true) }
                        if(tx!=null && tx.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY!=0) {
                            runCatching {
                                gatt.setCharacteristicNotification(tx,true)
                                val cccd=tx.getDescriptor(java.util.UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                                if(cccd!=null) {
                                    val value=android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                    if(Build.VERSION.SDK_INT>=33) gatt.writeDescriptor(cccd,value) else { cccd.value=value; gatt.writeDescriptor(cccd) }
                                }
                            }
                        }
                    }
                    runOnUiThread {
                        gattDetails=rows
                        gattCharacteristics=characteristics
                        connectionStatus=if(statusCode==BluetoothGatt.GATT_SUCCESS) {
                            if(rows.isEmpty()) "متصل شد، اما سرویس GATT قابل‌نمایشی اعلام نشد."
                            else "اتصال برقرار است؛ ${gatt.services.size} سرویس کشف شد. فهرست مشخصه‌ها پایین صفحه است."
                        } else "اتصال برقرار شد اما کشف سرویس‌ها خطا داشت."
                    }
                }
                override fun onCharacteristicRead(gatt:BluetoothGatt,characteristic:android.bluetooth.BluetoothGattCharacteristic,status:Int) {
                    val value=if(status==BluetoothGatt.GATT_SUCCESS) characteristic.value?.joinToString(" ") { "%02X".format(it) } ?: "(خالی)" else "خطای خواندن: $status"
                    runOnUiThread { gattCharacteristics=gattCharacteristics.map { if(it.uuid==characteristic.uuid.toString()) it.copy(value=value) else it }; connectionStatus="نتیجه خواندن ${characteristic.uuid}: $value" }
                }
                override fun onCharacteristicChanged(gatt:BluetoothGatt,characteristic:android.bluetooth.BluetoothGattCharacteristic) {
                    val bytes=characteristic.value ?: byteArrayOf()
                    val value=bytes.joinToString(" ") { "%02X".format(it) }
                    val message=runCatching { String(bytes, Charsets.UTF_8).trim() }.getOrDefault("")
                    runOnUiThread {
                        gattCharacteristics=gattCharacteristics.map { if(it.uuid==characteristic.uuid.toString()) it.copy(value=message.ifBlank { value }) else it }
                        if(message.startsWith("CC1101_OK")) { cc1101Ready=true; connectionStatus="CC1101_OK • ماژول CC1101 پاسخ داد. $message" }
                        else if(message.startsWith("ERR: CC1101")) { cc1101Ready=false; connectionStatus="ماژول CC1101 شناسایی نشد: $message" }
                        else if(message.startsWith("RF_ACTIVITY")) { connectionStatus="فعالیت سیگنال مشاهده شد؛ محتوای ریموت دریافت نمی‌شود. $message" }
                        else { connectionStatus="پاسخ برد: ${message.ifBlank { value }}" }
                    }
                }
            },BluetoothDevice.TRANSPORT_LE)
        } catch(_:SecurityException) {
            connectionStatus="مجوز اتصال Bluetooth داده نشده است."
        } catch(e:Exception) {
            connectionStatus="اتصال ممکن نشد: ${e.message ?: "خطای ناشناخته"}"
        }
    }

    private fun testGattCharacteristic(uuid:String) {
        val gatt=activeGatt ?: run { connectionStatus="ابتدا به دستگاه BLE متصل شوید."; return }
        if(Build.VERSION.SDK_INT>=31 && ActivityCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) { connectionStatus="مجوز Bluetooth برای آزمایش مشخصه لازم است."; return }
        try {
            val characteristic=gatt.services.asSequence().flatMap { it.characteristics.asSequence() }.firstOrNull { it.uuid.toString()==uuid } ?: run { connectionStatus="مشخصه پیدا نشد؛ دوباره سرویس‌ها را اسکن کنید."; return }
            val p=characteristic.properties
            if(p and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0) {
                connectionStatus="در حال خواندن مشخصه $uuid ..."
                if(!gatt.readCharacteristic(characteristic)) connectionStatus="درخواست خواندن توسط دستگاه پذیرفته نشد."
            } else if(p and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0) {
                val enabled=gatt.setCharacteristicNotification(characteristic,true)
                val descriptor=characteristic.getDescriptor(java.util.UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                if(enabled && descriptor!=null) {
                    descriptor.value=if(p and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE!=0) android.bluetooth.BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    if(gatt.writeDescriptor(descriptor)) connectionStatus="دریافت اعلان برای $uuid فعال شد؛ منتظر داده دستگاه هستیم."
                    else connectionStatus="فعال‌سازی اعلان توسط دستگاه پذیرفته نشد."
                } else connectionStatus="این مشخصه اعلان دارد، اما descriptor استاندارد CCCD در دسترس نیست."
            } else connectionStatus="این مشخصه عملیات خواندن یا اعلان ندارد؛ برای نوشتن باید مقدار و قالب مورد انتظار ماژول مشخص باشد."
        } catch(_:SecurityException) { connectionStatus="مجوز Bluetooth داده نشده است." } catch(e:Exception) { connectionStatus="آزمایش مشخصه ناموفق بود: ${e.message}" }
    }

    private fun writeGattCharacteristic(uuid:String,hex:String) {
        val gatt=activeGatt ?: run { connectionStatus="ابتدا به دستگاه BLE متصل شوید."; return }
        if(Build.VERSION.SDK_INT>=31 && ActivityCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) { connectionStatus="مجوز Bluetooth برای نوشتن لازم است."; return }
        val clean=hex.replace(" ","").replace(":","")
        if(clean.isEmpty() || clean.length%2!=0 || !clean.matches(Regex("[0-9A-Fa-f]+"))) { connectionStatus="مقدار باید به‌صورت بایت‌های هگز معتبر باشد؛ نمونه: 01 A0 FF"; return }
        try {
            val ch=gatt.services.asSequence().flatMap { it.characteristics.asSequence() }.firstOrNull { it.uuid.toString()==uuid } ?: run { connectionStatus="مشخصه پیدا نشد."; return }
            if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)==0) { connectionStatus="این مشخصه اجازه نوشتن نمی‌دهد."; return }
            val bytes=clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val writeType=if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE!=0) android.bluetooth.BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else android.bluetooth.BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            val accepted=if(Build.VERSION.SDK_INT>=33) gatt.writeCharacteristic(ch,bytes,writeType)==BluetoothGatt.GATT_SUCCESS else { ch.writeType=writeType; ch.value=bytes; gatt.writeCharacteristic(ch) }
            connectionStatus=if(accepted) "درخواست نوشتن ${bytes.size} بایت برای $uuid ارسال شد." else "دستگاه درخواست نوشتن را نپذیرفت."
        } catch(_:SecurityException) { connectionStatus="مجوز Bluetooth داده نشده است." } catch(e:Exception) { connectionStatus="نوشتن ناموفق بود: ${e.message}" }
    }

    private fun disconnectBle() {
        scanHandler.removeCallbacks(gattConnectTimeout)
        try { activeGatt?.disconnect(); activeGatt?.close() } catch(_:Exception) {}
        activeGatt=null
        gattConnected=false
        selectedBleDeviceName=null
        gattDetails=emptyList()
        gattCharacteristics=emptyList()
        connectionStatus="اتصال BLE بسته شد."
    }

    private fun stopBleScan() {
        scanHandler.removeCallbacks(stopScanTask)
        val callback=bleScanCallback
        val scanner=activeScanner
        if(callback!=null && scanner!=null) try { scanner.stopScan(callback) } catch (_:SecurityException) {}
        bleScanCallback=null
        activeScanner=null
        if(isBleScanning) {
            isBleScanning=false
            if(activeGatt==null) connectionStatus=if(bleDevices.isEmpty()) "اسکن پایان یافت؛ دستگاه BLE پیدا نشد." else "اسکن پایان یافت؛ ${bleDevices.size} دستگاه یکتا پیدا شد."
        }
    }

    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==permissionRequestCode) {
            if(grantResults.isNotEmpty() && grantResults.all { it==PackageManager.PERMISSION_GRANTED }) {
                refreshPairedBluetoothDevices()
                when {
                    pendingWifiScan -> { pendingWifiScan=false; scanWifiNetworks() }
                    pendingBleScan -> { pendingBleScan=false; startBleScanNow() }
                }
            } else {
                pendingWifiScan=false
                pendingBleScan=false
                connectionStatus="مجوز لازم رد شد؛ از تنظیمات برنامه می‌توانید دسترسی مربوط را فعال کنید."
            }
        }
    }

    private fun startNfc() {
        val a=nfcAdapter
        if(a==null){status="این گوشی NFC ندارد.";return}
        if(!a.isEnabled){status="NFC خاموش است؛ ابتدا آن را روشن کنید.";runCatching{startActivity(Intent(Settings.ACTION_NFC_SETTINGS))};return}
        if(readerActive){a.disableReaderMode(this);readerActive=false;status="خواندن NFC متوقف شد."}
        else {a.enableReaderMode(this,this,NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V,null);readerActive=true;status="اسکن فعال شد؛ تگ آزمایشی خودتان را نزدیک گوشی بگیرید."}
    }
    override fun onTagDiscovered(tag:Tag){val id=tag.id.joinToString(""){"%02X".format(it)};val tech=tag.techList.joinToString();runOnUiThread{status="تگ شناسایی شد\nشناسه: $id\nفناوری: $tech"}}
    override fun onResume(){super.onResume();refreshMediaControls();refreshPairedBluetoothDevices()}
    override fun onPause(){if(readerActive){nfcAdapter?.disableReaderMode(this);readerActive=false};stopBleScan();super.onPause()}
    override fun onDestroy(){disconnectBle();super.onDestroy()}
}

private val Ink=Color(0xFF0B1010)
private val Panel=Color(0xFF182321)
private val Mint=Color(0xFFB8F36B)
private val Orange=Color(0xFFFF8A24)

private fun auditWifiPassword(password:String):String {
    if(password.isBlank()) return "رمزی وارد نشده است."
    val result = WifiSecurityAudit.assessPassword(password)
    return buildString {
        append("امتیاز امنیت: ${result.score} از ۱۰۰ • وضعیت: ${result.estimatedStrength}\n")
        result.recommendations.forEach { append("• ").append(it).append('\n') }
        append("\nاین ارزیابی فقط محلی و تقریبی است؛ رمز به شبکه ارسال نمی‌شود و هیچ تلاش ورود یا حدس‌زدن روی روتر انجام نمی‌شود.")
    }
}


@Composable
private fun PocketFlipperApp(status:String,tools:List<ToolInfo>,connectionStatus:String,usbDevices:List<String>,bleDevices:List<BleDeviceInfo>,wifiNetworks:List<WifiNetworkInfo>,gattDetails:List<String>,gattCharacteristics:List<GattCharacteristicInfo>,gattConnected:Boolean,cc1101Ready:Boolean,pairedBluetoothDevices:List<String>,selectedAudioDevice:String?,audioRouteDescription:String,mediaVolume:Int,maxMediaVolume:Int,mediaMuted:Boolean,selectedBleDeviceName:String?,hasBluetoothAudioOutput:Boolean,onSelect:(ToolInfo)->Unit,onUsbScan:()->Unit,onBleScan:()->Unit,onWifiScan:()->Unit,onBleConnect:(String)->Unit,onBleDisconnect:()->Unit,onGattTest:(String)->Unit,onGattWrite:(String,String)->Unit,onRefreshPaired:()->Unit,onSelectPaired:(String)->Unit,onBluetoothSettings:()->Unit,onVolumeChange:(Int)->Unit,onMute:()->Unit,onMediaKey:(Int)->Unit,onRefreshMedia:()->Unit,onWifiSettings:()->Unit,onWifiQrScan:()->Unit,onDocs:()->Unit){
    var selectedTool by remember { mutableStateOf<ToolInfo?>(null) }
    var selectedWifi by remember { mutableStateOf<WifiNetworkInfo?>(null) }
    var selectedBle by remember { mutableStateOf<BleDeviceInfo?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var writeTarget by remember { mutableStateOf<String?>(null) }
    var writeHex by remember { mutableStateOf("") }
    var doorGuide by remember { mutableStateOf("یک عملیات را انتخاب کنید تا راهنمای مرحله‌به‌مرحله نمایش داده شود.") }
    var wifiAuditPassword by remember { mutableStateOf("") }
    var wifiAuditReport by remember { mutableStateOf<String?>(null) }
    var wifiNetworkAudit by remember { mutableStateOf<WifiAuditReport?>(null) }
    val localContext = androidx.compose.ui.platform.LocalContext.current
    fun back(){ if(selectedWifi!=null) selectedWifi=null else if(selectedBle!=null) selectedBle=null else selectedTool=null }
    BackHandler(enabled=selectedTool!=null || selectedWifi!=null || selectedBle!=null){back()}
    MaterialTheme(colorScheme=darkColorScheme(primary=Mint,secondary=Orange,background=Ink,surface=Panel)){
        Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding()
            .pointerInput(selectedTool,selectedWifi,selectedBle){var dx=0f;detectHorizontalDragGestures(onHorizontalDrag={_,v->dx+=v},onDragEnd={if(dx>85f)back();dx=0f},onDragCancel={dx=0f})}
            .padding(horizontal=14.dp,vertical=8.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Column{
                    Text("POCKET FLIPPER",color=Orange,fontSize=12.sp,fontWeight=FontWeight.Black,letterSpacing=2.sp)
                    Text(if(selectedWifi!=null)"جزئیات شبکه Wi-Fi" else if(selectedBle!=null)"جزئیات دستگاه Bluetooth" else selectedTool?.name ?: "مرکز کنترل",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    if(selectedTool!=null) TextButton(onClick={back()}){Text("بازگشت",color=Orange)}
                    TextButton(onClick={showAbout=true}){Text("درباره",color=Mint)}
                }
            }
            Spacer(Modifier.height(10.dp))
            if(selectedTool==null){
                Text("یک بخش را انتخاب کنید",color=Color.LightGray,fontSize=12.sp)
                Spacer(Modifier.height(8.dp))
                LazyVerticalGrid(columns=GridCells.Fixed(2),modifier=Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp),verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(bottom=12.dp)){
                    items(tools,key={it.action}){
                        val item=it
                        val subtitle=when(item.action){
                            "wifi"->"رادار شبکه، جزئیات و بررسی وضعیت اتصال"
                            "bluetooth"->"رادار BLE، دستگاه‌ها، اتصال و عملیات"
                            "door"->"ریموت درب و کرکره، کنترلر و عیب‌یابی"
                            "esp32"->"اتصال BLE و USB به برد و فرمان‌های آن"
                            "nfc"->"خواندن اطلاعات قابل‌دسترسی تگ‌های NFC"
                            "ir"->"کنترل مادون قرمز با فرستنده سازگار"
                            "subghz"->"ابزار رادیویی با ماژول جانبی سازگار"
                            "rfid"->"بررسی RFID با ماژول خوانشگر"
                            "usb"->"USB، OTG و ارتباط سریال"
                            else->item.description
                        }
                        Card(Modifier.fillMaxWidth().clickable{
                            selectedTool=item;selectedWifi=null;selectedBle=null
                            when(item.action){
                                "wifi"->onWifiScan()
                                "bluetooth","esp32","flipper"->onBleScan()
                                "usb"->onUsbScan()
                                else->onSelect(item)
                            }
                        },colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(18.dp)){
                            Column(Modifier.fillMaxWidth().heightIn(min=176.dp).padding(horizontal=10.dp, vertical=13.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)){
                                Box(Modifier.size(44.dp).background(Color(0xFF173642),RoundedCornerShape(14.dp)),contentAlignment=Alignment.Center){
                                    Text(when(item.action){"wifi"->"◉";"bluetooth"->"ᛒ";"door"->"⌁";"esp32"->"▦";"nfc"->"▤";"ir"->"⌁";else->"◈"},color=Mint,fontSize=24.sp,fontWeight=FontWeight.Bold)
                                }
                                Text(item.name,color=Color.White,fontWeight=FontWeight.Bold,fontSize=13.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center,maxLines=2,minLines=2)
                                Text(subtitle,color=Color.LightGray,fontSize=10.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center,maxLines=3,minLines=2,lineHeight=14.sp)
                                Text(if(item.available==true)"آماده بررسی" else "نیازمند سخت‌افزار",color=Orange,fontSize=9.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    item{StatusCard(connectionStatus)}
                }
            }else{
                val item=selectedTool!!
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    val tutorialSteps = when {
                        selectedWifi != null -> listOf(
                            "Wi-Fi و سرویس مکان Android را روشن کنید و مجوز مکان هنگام استفاده را تأیید کنید؛ Android برای نمایش شبکه‌های اطراف به این دسترسی نیاز دارد.",
                            "روی شروع اسکن بزنید و چند ثانیه صبر کنید. اسکن به محدودیت‌های سیستم‌عامل وابسته است.",
                            "شبکه موردنظر خودتان را لمس کنید تا SSID، BSSID، فرکانس، نوع امنیت و قدرت سیگنال را ببینید.",
                            "قدرت سیگنال برحسب dBm است؛ عدد نزدیک‌تر به صفر معمولاً سیگنال قوی‌تری است.",
                            "اتصال یا تغییر تنظیمات شبکه را از صفحه رسمی Wi-Fi اندروید انجام دهید."
                        )
                        selectedBle != null -> listOf(
                            "دستگاه باید روشن و در حالت Pairing/Advertising باشد. اگر به گوشی دیگری وصل است، اتصال قبلی را طبق دفترچه سازنده آزاد کنید.",
                            "Beaconها فقط تبلیغات BLE می‌فرستند و لزوماً امکان اتصال GATT ندارند.",
                            "روی اتصال بزنید و تا پایان کشف سرویس‌ها صبر کنید. اگر اتصال برقرار نشد، فاصله را کم کنید و دوباره تلاش کنید.",
                            "نام قابل‌فهم کنار UUID نوع سرویس یا مشخصه را نشان می‌دهد؛ UUID ناشناخته معمولاً اختصاصی سازنده است.",
                            "خواندن فقط برای مشخصه دارای Read است. نوشتن فقط با قالب داده مستندشده سازنده انجام شود؛ مقدار دلخواه نفرستید.",
                            "اعلان دریافت داده زنده را فعال می‌کند. نتیجه در کارت همان مشخصه نمایش داده می‌شود.",
                            "برای پایان، قطع اتصال را بزنید. در صورت مشکل، قطع کنید، دوباره اسکن و سپس متصل شوید."
                        )
                        else -> when(item.action) {
                            "wifi" -> listOf("Wi-Fi را روشن و مجوزهای Android را تأیید کنید.","اسکن را شروع و منتظر تکمیل فهرست بمانید.","هر شبکه را لمس کنید تا جزئیات سیگنال و امنیت آن باز شود.","اتصال را از تنظیمات رسمی Android انجام دهید.")
                            "bluetooth","esp32","flipper" -> listOf("Bluetooth گوشی و دستگاه هدف را روشن کنید؛ دستگاه باید قابل‌کشف و قابل‌اتصال باشد.","اسکن BLE را اجرا کنید؛ رادار جست‌وجو را نشان می‌دهد و فهرست پایین صفحه نتایج واقعی را.","دستگاه قابل‌اتصال را لمس کنید تا اتصال GATT و کشف سرویس‌ها آغاز شود؛ Beaconها قابل اتصال نیستند.","هر سرویس و مشخصه را بررسی کنید؛ فقط عملیات اعلام‌شده توسط دستگاه فعال است.","برای ESP32 از PING و INFO سلامت برد را بررسی کنید. اگر CC1101 با سیم‌کشی درست وصل است، «شروع پایش 433.92» فقط حضور سیگنال و قدرت RSSI را گزارش می‌کند؛ این ابزار محتوای ریموت را ضبط نمی‌کند.","در پایان اتصال را قطع کنید. اگر ناموفق بود، دستگاه را نزدیک‌تر کرده و دوباره اسکن کنید.")
                            "door" -> listOf("مدل، فرکانس و نوع گیرنده را از برچسب یا دفترچه سازنده پیدا کنید.","برای افزودن ریموت فقط روش رسمی Learn/Pair گیرنده و ریموت اصلی مجاز را به‌کار ببرید.","برای کنترل با گوشی، کنترلر هوشمند سازگار با ورودی برد درب لازم است؛ گوشی به‌تنهایی فرستنده Sub-GHz نیست.","باتری، آنتن، تغذیه برد، ورودی شستی و حسگرهای ایمنی را بررسی کنید.","پس از تغییر، توقف اضطراری و حسگر مانع را آزمایش کنید. کپی یا بازپخش کد امنیتی پشتیبانی نمی‌شود.")
                            "nfc" -> listOf("NFC گوشی را از تنظیمات Android روشن کنید.","خواندن را شروع کنید و تگ آزمایشی خودتان را پشت گوشی نزدیک آنتن NFC نگه دارید.","تا نمایش شناسه و فناوری تگ صبر کنید؛ محل آنتن در گوشی‌ها متفاوت است.","فقط اطلاعاتی نمایش داده می‌شود که Android و خود تگ اجازه خواندن آن را می‌دهند.")
                            "ir" -> listOf("بررسی کنید گوشی فرستنده IR داخلی دارد؛ بیشتر گوشی‌ها ندارند.","در نبود IR داخلی، فرستنده USB-C یا BLE سازگار لازم است.","مدل وسیله و پروتکل ریموت را از دفترچه سازنده مشخص کنید.","فرمان‌ها را فقط روی وسیله شخصی و با کدهای سازگار آزمایش کنید.")
                            "subghz" -> listOf("گوشی به‌تنهایی کافی نیست؛ ماژول CC1101 باید به برد ESP32-S3 متصل باشد.","تغذیه، سیم‌کشی SPI، آنتن و firmware را طبق نقشه بررسی کنید.","ابتدا ارتباط گوشی با ESP32 و سلامت پل ارتباطی را آزمایش کنید.","از این بخش برای تحلیل سیگنال‌های مجاز استفاده کنید؛ کپی یا بازپخش Rolling Code ارائه نمی‌شود.")
                            "rfid" -> listOf("برای RFID فرکانس 125 کیلوهرتز به خوانشگر سازگار مانند RDM6300 و اتصال به ESP32 نیاز است.","ماژول را طبق نقشه سازنده به UART و تغذیه صحیح وصل کنید.","تگ آزمایشی خودتان را نزدیک آنتن بگیرید و خروجی سریال را بررسی کنید.","این بخش برای خواندن شناسه‌های قابل‌دسترسی و عیب‌یابی تجهیزات مجاز است.")
                            "ibutton" -> listOf("مبدل 1-Wire سازگار را به ESP32 یا رابط USB وصل کنید.","زمین، تغذیه و خط داده را طبق مستندات بررسی کنید.","کلید آزمایشی متعلق به خودتان را به تماس‌گر متصل کنید.","نتیجه خواندن و خطاهای ارتباطی را بررسی کنید.")
                            "usb" -> listOf("کابل OTG مناسب را به گوشی وصل کنید.","اسکن USB را بزنید و VID/PID دستگاه را بررسی کنید.","برای UART به مبدل USB-UART و سطح منطقی 3.3V نیاز است؛ پایه‌های گوشی را مستقیم به GPIO وصل نکنید.","مجوز USB را فقط برای دستگاه مورداعتماد تأیید کنید.")
                            "bus" -> listOf("برای I2C یا SPI از برد واسط محافظت‌شده و سازگار با ESP32 استفاده کنید.","ولتاژ منطقی، زمین مشترک و پایه‌ها را مطابق دیتاشیت تنظیم کنید.","ابتدا شناسایی و خواندن تجهیزات آزمایشگاهی خودتان را انجام دهید.","نوشتن رجیسترها فقط با مقادیر مستندشده سازنده انجام شود.")
                            "badusb" -> listOf("این بخش برای آموزش USB HID روی دستگاه آزمایشگاهی متعلق به خودتان است.","برد ESP32-S3 باید USB-OTG/USB HID سازگار و firmware آزمایشی داشته باشد.","ابتدا شناسایی صفحه‌کلید را بدون اجرای فرمان بررسی کنید.","اجرای خودکار اسکریپت یا فرمان مخرب در برنامه وجود ندارد.")
                            "u2f" -> listOf("کلید امنیتی FIDO2/U2F سازگار را به USB یا NFC گوشی وصل کنید.","ثبت کلید را از مسیر رسمی امنیت حساب در سرویس مورداعتماد انجام دهید.","درخواست احراز هویت را فقط روی صفحه رسمی سرویس تأیید کنید.","گوشی به‌تنهایی جایگزین کلید سخت‌افزاری نیست.")
                            "wifidev" -> listOf("برد توسعه Wi-Fi را روشن و firmware مستند پروژه را اجرا کنید.","تغذیه و ارتباط BLE/USB را بررسی کنید.","فقط شبکه آزمایشگاهی خودتان را انتخاب و وضعیت ارتباط را بررسی کنید.","نتایج را با نام شبکه و زمان آزمایش ثبت کنید.")
                            "apps" -> listOf("ابزار موردنظر را انتخاب و توضیحات نیازمندی آن را بخوانید.","قابلیت داخلی گوشی را از قابلیت نیازمند ماژول جدا کنید.","برای توسعه افزونه، رابط ارتباطی و قالب پیام را مستند کنید.","نتیجه آزمایش را همراه مدل سخت‌افزار و نسخه firmware ثبت کنید.")
                            "archive" -> listOf("ابتدا یکی از بخش‌های NFC، BLE، Wi-Fi یا USB را اجرا کنید.","نتیجه‌های نمایش‌داده‌شده را بررسی کنید.","مدل دستگاه، زمان آزمایش و نسخه firmware را یادداشت کنید.","آرشیو فایل و خروجی گزارش در این نسخه هنوز فعال نشده است.")
                            else -> listOf("نیازمندی سخت‌افزاری این بخش را بخوانید.","ماژول سازگار را طبق نقشه و ولتاژ توصیه‌شده سازنده متصل کنید.","اسکن یا بررسی را اجرا و پیام وضعیت را بخوانید.","فقط روی تجهیزات شخصی یا سامانه‌های دارای مجوز آزمایش کنید.")
                        }
                    }
                    GuideCard("آموزش گام‌به‌گام این بخش", tutorialSteps)
                    if(selectedWifi!=null){
                        val net=selectedWifi!!
                        DetailCard("صفحه اختصاصی شبکه Wi-Fi",net.ssid,listOf("BSSID: "+net.bssid,"قدرت سیگنال: "+net.rssi+" dBm • "+net.signalPercent+"٪","فرکانس: "+net.frequency+" MHz","باند: "+net.band,"کانال: "+(if(net.channel>0) net.channel.toString() else "نامشخص"),"امنیت: "+net.security),"این صفحه اطلاعات همان شبکه را نشان می‌دهد. برای اتصال، تنظیمات رسمی Wi-Fi اندروید را باز کنید.")
                        Button(onClick=onWifiScan,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("به‌روزرسانی اسکن")}
                        OutlinedButton(onClick={selectedWifi=null},modifier=Modifier.fillMaxWidth()){Text("بازگشت به فهرست شبکه‌ها")}
                    }else if(selectedBle!=null){
                        val dev=selectedBle!!
                        DetailCard("صفحه اختصاصی دستگاه Bluetooth",dev.name,listOf("نشانی: "+dev.address,"قدرت سیگنال: "+dev.rssi+" dBm","قابلیت اتصال: "+if(dev.connectable)"بله" else "خیر","وضعیت GATT: "+if(gattConnected)"متصل" else "متصل نیست"),"عملیات این صفحه به قابلیت‌هایی محدود است که دستگاه واقعاً از طریق BLE/GATT اعلام کرده است.")
                        if(!gattConnected && dev.connectable) Button(onClick={onBleConnect(dev.address)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("اتصال به دستگاه")}
                        if(gattConnected){
                            Text("سرویس‌ها و عملیات دستگاه",color=Mint,fontWeight=FontWeight.Bold)
                            Text("هر سرویس یک گروه مستقل است. فقط دکمه‌هایی فعال‌اند که خود دستگاه پشتیبانی آن‌ها را اعلام کرده باشد.",color=Color.LightGray,fontSize=11.sp)
                            gattCharacteristics.groupBy { it.serviceUuid }.forEach { (serviceUuid, chars) ->
                                GattServiceCard(serviceUuid,chars,
                                    onRead={onGattTest(it)},
                                    onWrite={uuid->writeTarget=uuid;writeHex=""},
                                    onNotify={onGattTest(it)}
                                )
                            }
                            OutlinedButton(onClick=onBleDisconnect,modifier=Modifier.fillMaxWidth()){Text("قطع اتصال")}
                        }
                    }else{
                    when(item.action){
                        "wifi"->{
                            RadarPanel("رادار Wi-Fi • اسکن زنده",wifiNetworks.size,wifiNetworks.map{it.rssi},"برای شناسایی شبکه‌های اطراف، اسکن را اجرا کنید.",wifiNetworks.map{it.ssid})
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                Button(onClick=onWifiScan,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("شروع اسکن")}
                                OutlinedButton(onClick={selectedWifi=null},modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("پاک‌کردن انتخاب")}
                            }
                            StatusCard(connectionStatus)
                            OutlinedButton(onClick=onWifiQrScan,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("خواندن رمز از تصویر QR وای‌فای")}
                            Text("تصویر QR اشتراک‌گذاری شبکه خودتان را از گالری انتخاب کنید؛ رمز فقط از همان QR استخراج می‌شود.",color=Color.LightGray,fontSize=10.sp)
                            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(15.dp)){
                                Column(Modifier.fillMaxWidth().padding(13.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                                    Text("Wi-Fi PenTest Lab • ارزیابی رمز",color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp)
                                    Text("رمز شبکه خودتان را به‌صورت محلی ارزیابی کنید. تحلیل شامل طول، تنوع نویسه‌ها، الگوهای قابل‌حدس و تطبیق با فهرست آفلاین رمزهای رایج است؛ هیچ تلاشی برای ورود به روتر انجام نمی‌شود.",color=Color.LightGray,fontSize=11.sp,lineHeight=16.sp)
                                    OutlinedTextField(
                                        value=wifiAuditPassword,
                                        onValueChange={wifiAuditPassword=it;wifiAuditReport=null},
                                        modifier=Modifier.fillMaxWidth(),
                                        label={Text("رمز شبکه تحت مالکیت یا مجوز شما")},
                                        singleLine=true,
                                        visualTransformation=PasswordVisualTransformation()
                                    )
                                    Button(onClick={wifiAuditReport=auditWifiPassword(wifiAuditPassword)},modifier=Modifier.fillMaxWidth().heightIn(min=46.dp),enabled=wifiAuditPassword.isNotBlank()){
                                        Text("تحلیل آفلاین رمز")
                                    }
                                    Text("رمز فقط در حافظه و روی همین گوشی بررسی می‌شود؛ ذخیره، ارسال یا ثبت در گزارش انجام نمی‌شود. برای پاک‌کردن، متن ورودی را حذف کنید.",color=Color.Gray,fontSize=10.sp)
                                    wifiAuditReport?.let{report->StatusCard(report)}
                                }
                            }
                            Text("شبکه‌های پیدا شده ("+wifiNetworks.size+")",color=Mint,fontWeight=FontWeight.Bold)
                            if(wifiNetworks.isEmpty()) EmptyPanel("هنوز شبکه‌ای پیدا نشده است","اسکن را اجرا کنید؛ نتایج به مجوزهای Android و محدودیت اسکن سیستم وابسته است.")
                            wifiNetworks.forEach{net->
                                Card(Modifier.fillMaxWidth().clickable{selectedWifi=net;wifiNetworkAudit=null},colors=CardDefaults.cardColors(containerColor=if(selectedWifi?.bssid==net.bssid)Color(0xFF23434A) else Panel),shape=RoundedCornerShape(14.dp)){
                                    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                            Text(net.ssid,color=Color.White,fontWeight=FontWeight.Bold)
                                            Text(net.band+" • کانال "+(if(net.channel>0) net.channel else "؟")+" • "+net.security,color=Color.LightGray,fontSize=11.sp)
                                            Text(net.bssid,color=Color.Gray,fontSize=10.sp)
                                            Text("قدرت سیگنال: "+net.rssi+" dBm • "+net.signalPercent+"٪",color=Mint,fontSize=10.sp)
                                        }
                                        Column(horizontalAlignment=Alignment.End){Text(net.rssi.toString()+" dBm",color=Mint,fontWeight=FontWeight.Bold);Text("جزئیات ←",color=Orange,fontSize=10.sp)}
                                    }
                                }
                            }
                            selectedWifi?.let{net->
                                DetailCard("جزئیات شبکه انتخاب‌شده",net.ssid,listOf("BSSID: "+net.bssid,"قدرت سیگنال: "+net.rssi+" dBm","فرکانس: "+net.frequency+" MHz","امنیت: "+net.security),"رمز عبور شبکه‌های اطراف از طریق اسکن قابل استخراج نیست. برای شبکه‌ای که مالک آن هستید و گوشی به آن متصل است، صفحه رسمی Android امکان نمایش QR اشتراک‌گذاری را در صورت پشتیبانی سازنده فراهم می‌کند.")
                                Button(onClick={
                                    val type=when(net.security.uppercase()){
                                        "WPA3"->WifiSecurityType.WPA3
                                        "WPA2"->WifiSecurityType.WPA2
                                        "WPA"->WifiSecurityType.WPA
                                        "WEP"->WifiSecurityType.WEP
                                        "باز / بدون رمز"->WifiSecurityType.OPEN
                                        else->WifiSecurityType.UNKNOWN
                                    }
                                    wifiNetworkAudit=WifiSecurityAudit.assessNetwork(WifiAuditInput(ssid=net.ssid,security=type))
                                },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("اجرای ارزیابی امنیت شبکه")}
                                wifiNetworkAudit?.let{report->
                                    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp)){
                                        Column(Modifier.fillMaxWidth().padding(13.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                                            Text("گزارش ارزیابی امنیت",color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp)
                                            Text("امتیاز اولیه: ${report.score}/100 • ریسک: ${report.overallRisk}",color=Orange,fontWeight=FontWeight.Bold)
                                            Text("این گزارش بر اساس اطلاعات قابل مشاهده اسکن است. موارد WPS، PMF، جداسازی مهمان و نسخه Firmware تا زمان بررسی پنل روتر نامشخص باقی می‌مانند.",color=Color.LightGray,fontSize=10.sp,lineHeight=15.sp)
                                            report.findings.forEach{finding->
                                                Text("${finding.severity} • ${finding.title}",color=Color.White,fontWeight=FontWeight.Bold,fontSize=11.sp)
                                                Text("شواهد: ${finding.evidence}",color=Color.LightGray,fontSize=10.sp)
                                                Text("راهکار: ${finding.remediation}",color=Mint,fontSize=10.sp)
                                            }
                                            OutlinedButton(onClick={
                                                val csv=WifiSecurityAudit.toCsv(report)
                                                val send=Intent(Intent.ACTION_SEND).apply{type="text/csv";putExtra(Intent.EXTRA_SUBJECT,"گزارش ارزیابی Wi-Fi - ${report.ssid}");putExtra(Intent.EXTRA_TEXT,csv)}
                                                localContext.startActivity(Intent.createChooser(send,"ارسال گزارش ارزیابی"))
                                            },modifier=Modifier.fillMaxWidth()){Text("اشتراک‌گذاری گزارش CSV")}
                                        }
                                    }
                                }
                                Button(onClick=onWifiSettings,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("مدیریت شبکه و نمایش QR رمز در Android")}
                                Text("پس از بازشدن تنظیمات، شبکه متصل را انتخاب کنید و گزینه Share / اشتراک‌گذاری را بزنید؛ احراز هویت دستگاه ممکن است لازم باشد. این برنامه رمز شبکه‌های دیگران یا رمزهای ذخیره‌شده محافظت‌شده را دور نمی‌زند.",color=Color.LightGray,fontSize=11.sp)
                            }
                        }
                        "bluetooth","esp32","flipper"->{
                            RadarPanel("رادار Bluetooth LE • اسکن زنده",bleDevices.size,bleDevices.map{it.rssi},"برای یافتن تجهیزات BLE، اسکن را اجرا کنید.",bleDevices.map{it.name})
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                Button(onClick=onBleScan,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("شروع اسکن")}
                                OutlinedButton(onClick=onBluetoothSettings,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("تنظیمات Bluetooth")}
                            }
                            StatusCard(connectionStatus)
                            Text("دستگاه‌های شناسایی‌شده ("+bleDevices.size+")",color=Mint,fontWeight=FontWeight.Bold)
                            if(bleDevices.isEmpty()) EmptyPanel("دستگاهی پیدا نشده است","Bluetooth گوشی را روشن کنید و دوباره اسکن را بزنید.")
                            bleDevices.forEach{d->
                                Card(Modifier.fillMaxWidth().clickable{selectedBle=d;if(d.connectable)onBleConnect(d.address)},colors=CardDefaults.cardColors(containerColor=if(selectedBle?.address==d.address)Color(0xFF23434A) else Panel),shape=RoundedCornerShape(14.dp)){
                                    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                            Text(d.name,color=if(d.connectable)Mint else Orange,fontWeight=FontWeight.Bold)
                                            Text(d.address,color=Color.LightGray,fontSize=10.sp)
                                            Text(if(d.connectable)"قابل اتصال • لمس برای بررسی GATT" else "Beacon • فقط دریافت",color=Color.Gray,fontSize=10.sp)
                                        }
                                        Text(d.rssi.toString()+" dBm",color=Color.White,fontWeight=FontWeight.Bold)
                                    }
                                }
                            }
                            if(gattConnected && selectedBleDeviceName!=null){
                                DetailCard("پنل عملیات دستگاه متصل",selectedBleDeviceName,listOf("وضعیت: متصل از طریق GATT","سرویس‌های شناسایی‌شده: "+gattDetails.size,"مشخصه‌های قابل بررسی: "+gattCharacteristics.size),"عملیات فقط بر اساس قابلیت‌هایی فعال می‌شوند که خود دستگاه در GATT اعلام کرده است.")
                                val service="6e400001-b5a3-f393-e0a9-e50e24dcca9e"
                                val rx=gattCharacteristics.firstOrNull{it.serviceUuid.equals(service,true)&&it.uuid.equals("6e400002-b5a3-f393-e0a9-e50e24dcca9e",true)&&it.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0}
                                if(rx!=null){
                                    Text("فرمان‌های اختصاصی ESP32",color=Orange,fontWeight=FontWeight.Bold)
                                    Text("این دکمه‌ها فقط برای Firmware رسمی Pocket Flipper ارسال می‌شوند.",color=Color.LightGray,fontSize=11.sp)
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                        Button(onClick={onGattWrite(rx.uuid,"50 49 4E 47 0A")},modifier=Modifier.weight(1f)){Text("تست اتصال")}
                                        OutlinedButton(onClick={onGattWrite(rx.uuid,"49 4E 46 4F 0A")},modifier=Modifier.weight(1f)){Text("اطلاعات برد")}
                                        OutlinedButton(onClick={onGattWrite(rx.uuid,"48 45 4C 50 0A")},modifier=Modifier.weight(1f)){Text("راهنما")}
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text("آزمایش ماژول CC1101 • فقط تشخیص حضور سیگنال",color=Mint,fontWeight=FontWeight.Bold)
                                    Text("ماژول CC1101 را به ESP32 وصل کنید. این آزمایش فقط قدرت سیگنال را گزارش می‌کند و محتوای ریموت یا کدهای امنیتی را نمی‌خواند و ذخیره نمی‌کند.",color=Color.LightGray,fontSize=11.sp)
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                        Button(onClick={onGattWrite(rx.uuid,"52 46 5F 41 52 4D 20 34 33 33 2E 39 32 0A")},modifier=Modifier.weight(1f)){Text("شروع پایش 433.92")}
                                        OutlinedButton(onClick={onGattWrite(rx.uuid,"52 46 5F 53 54 4F 50 0A")},modifier=Modifier.weight(1f)){Text("توقف")}
                                    }
                                    OutlinedButton(onClick={onGattWrite(rx.uuid,"52 46 5F 53 54 41 54 55 53 0A")},modifier=Modifier.fillMaxWidth()){Text("وضعیت ماژول CC1101")}
                                    Text("برای مشاهده اعلان RF_ACTIVITY، مشخصه TX سرویس UART را از فهرست مشخصه‌ها باز کنید و دریافت اعلان را فعال کنید.",color=Color.Gray,fontSize=10.sp)
                                }
                                gattCharacteristics.groupBy { it.serviceUuid }.forEach { (serviceUuid, chars) ->
                                    GattServiceCard(serviceUuid,chars,
                                        onRead={onGattTest(it)},
                                        onWrite={uuid->writeTarget=uuid;writeHex=""},
                                        onNotify={onGattTest(it)}
                                    )
                                }
                                OutlinedButton(onClick=onBleDisconnect,modifier=Modifier.fillMaxWidth()){Text("قطع اتصال")}
                            }else if(selectedBle!=null){
                                DetailCard("دستگاه انتخاب‌شده",selectedBle!!.name,listOf("نشانی: "+selectedBle!!.address,"قدرت سیگنال: "+selectedBle!!.rssi+" dBm","وضعیت: "+if(selectedBle!!.connectable)"قابل اتصال" else "Beacon غیرقابل اتصال"),"اتصال GATT فقط برای دستگاه‌هایی ممکن است که سرویس قابل اتصال ارائه می‌کنند.")
                            }
                            Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp)){
                                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                                    Text("کنترل صدای اسپیکر Bluetooth",color=Mint,fontWeight=FontWeight.Bold)
                                    Text(audioRouteDescription,color=Color.LightGray,fontSize=11.sp)
                                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                        Button(onClick=onMute,modifier=Modifier.weight(1f)){Text(if(mediaMuted)"فعال‌کردن صدا" else "قطع صدا")}
                                        OutlinedButton(onClick={onVolumeChange((mediaVolume-1).coerceAtLeast(0))},modifier=Modifier.weight(1f)){Text("کمتر")}
                                        OutlinedButton(onClick={onVolumeChange((mediaVolume+1).coerceAtMost(maxMediaVolume))},modifier=Modifier.weight(1f)){Text("بیشتر")}
                                    }
                                    Text("شدت صدا: "+mediaVolume+" از "+maxMediaVolume,color=Color.White,fontSize=11.sp)
                                    Slider(value=mediaVolume.toFloat(),onValueChange={onVolumeChange(it.toInt())},valueRange=0f..maxMediaVolume.toFloat())
                                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                                        OutlinedButton(onClick={onMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)},modifier=Modifier.weight(1f)){Text("قبلی")}
                                        Button(onClick={onMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)},modifier=Modifier.weight(1f)){Text("پخش / توقف")}
                                        OutlinedButton(onClick={onMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)},modifier=Modifier.weight(1f)){Text("بعدی")}
                                    }
                                    OutlinedButton(onClick=onRefreshMedia,modifier=Modifier.fillMaxWidth()){Text("به‌روزرسانی وضعیت صدا")}
                                }
                            }
                            Text("دستگاه‌های جفت‌شده",color=Orange,fontWeight=FontWeight.Bold)
                            pairedBluetoothDevices.forEach{paired->
                                val name=paired.substringBefore("|")
                                Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(12.dp)){
                                    Row(Modifier.fillMaxWidth().padding(9.dp),verticalAlignment=Alignment.CenterVertically){
                                        Text(name,color=Color.White,modifier=Modifier.weight(1f),fontSize=12.sp)
                                        TextButton(onClick={onSelectPaired(paired)}){Text("انتخاب")}
                                        TextButton(onClick=onBluetoothSettings){Text("اتصال")}
                                    }
                                }
                            }
                        }
                        "door"->{
                            val espRx=gattCharacteristics.firstOrNull { it.uuid.equals("6e400002-b5a3-f393-e0a9-e50e24dcca9e",true) && it.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0 }
                            RemoteLearningScreen(
                                hardwareConnected = gattConnected && espRx!=null,
                                cc1101Ready = cc1101Ready,
                                connectionStatus = connectionStatus,
                                onCheckHardware = { if(espRx!=null) onGattWrite(espRx.uuid,"52 46 5F 43 48 45 43 4B 0A") },
                                onStartSignalCheck = { frequency -> if(espRx!=null) onGattWrite(espRx.uuid,("RF_ARM " + frequency + "\n").toByteArray(Charsets.UTF_8).joinToString(" ") { "%02X".format(it) }) },
                                onStopSignalCheck = { if(espRx!=null) onGattWrite(espRx.uuid,"52 46 5F 53 54 4F 50 0A") },
                                onFindHardware = onBleScan,
                                devices = bleDevices.map { it.name to it.address },
                                onConnectHardware = onBleConnect
                            )
                            RemoteCodeCompatibilityPanel(
                                hardwareConnected = gattConnected && espRx != null,
                                cc1101Ready = cc1101Ready,
                                onCheckHardware = { if(espRx != null) onGattWrite(espRx.uuid,"52 46 5F 43 48 45 43 4B 0A") },
                                onStartSignalCheck = { frequency -> if(espRx != null) onGattWrite(espRx.uuid,("RF_ARM " + frequency + "\\n").toByteArray(Charsets.UTF_8).joinToString(" ") { "%02X".format(it) }) },
                                onStopSignalCheck = { if(espRx != null) onGattWrite(espRx.uuid,"52 46 5F 53 54 4F 50 0A") }
                            )
                            DetailCard("مرکز تخصصی ریموت درب و کرکره","ثبت و مدیریت ریموت مجاز",listOf("تشخیص وضعیت اتصال ESP32 و CC1101","بررسی فرکانس و مدل از روی برچسب سازنده","راهنمای ثبت ریموت از مسیر Learn / Pair گیرنده","کنترل از گوشی فقط با کنترلر هوشمند سازگار"),"گوشی به‌تنهایی فرستنده Sub-GHz نیست. برای کنترل از گوشی به کنترلر یا ماژول سازگار نیاز دارید.")
                            listOf(
                                "مشخصات ریموت" to "فرکانس، مدل و نوع پروتکل را از برچسب یا دفترچه سازنده بررسی کنید؛ تشخیص قطعی از ظاهر ممکن نیست.",
                                "ثبت ریموت اصلی" to "طبق دفترچه گیرنده، حالت Learn/Pair را فعال کنید و ریموت اصلی مجاز را ثبت کنید. حسگر مانع و توقف اضطراری را نیز آزمایش کنید.",
                                "کنترلر هوشمند" to "از کنترلر دارای رله خشک و ورودی سازگار با برد درب استفاده کنید. سیم‌کشی باید توسط فرد متخصص و مطابق نقشه سازنده انجام شود.",
                                "عیب‌یابی" to "باتری، کنتاکت‌ها، آنتن گیرنده، تغذیه برد و ورودی شستی را بررسی کنید."
                            ).forEach{(label,guide)->OutlinedButton(onClick={doorGuide=guide},modifier=Modifier.fillMaxWidth().heightIn(min=46.dp)){Text(label)}}
                            StatusCard(doorGuide)
                            Text("کپی یا بازپخش کد امنیتی و دورزدن Rolling Code ارائه نمی‌شود؛ ثبت ریموت باید از روش رسمی گیرنده انجام شود.",color=Orange,fontSize=11.sp)
                        }
                        else->{
                            DetailCard(item.name,item.description,listOf("وضعیت: "+if(item.available==true)"قابل بررسی روی گوشی" else "نیازمند ماژول جانبی","نیازمندی: "+item.requirement),"این صفحه ابزارها، وضعیت و راهنمای موردنیاز همین قابلیت را یکجا نمایش می‌دهد.")
                            if(item.action=="jammer"){
                                val channelCounts=wifiNetworks.filter{it.channel>0}.groupingBy{it.channel}.eachCount().toList().sortedByDescending{it.second}
                                val strongWifi=wifiNetworks.count{it.rssi>=-60}
                                val weakWifi=wifiNetworks.count{it.rssi<=-80}
                                val strongBle=bleDevices.count{it.rssi>=-65}
                                val weakBle=bleDevices.count{it.rssi<=-85}
                                val busiest=channelCounts.firstOrNull()
                                val wifiAssessment=when{
                                    wifiNetworks.isEmpty()->"داده‌ای برای ارزیابی Wi-Fi وجود ندارد؛ اسکن را اجرا کنید."
                                    busiest!=null && busiest.second>=4->"تراکم قابل‌توجه در کانال ${busiest.first} دیده می‌شود؛ در روتر خود کانال خلوت‌تری را بررسی کنید."
                                    weakWifi>0->"برخی شبکه‌ها سیگنال ضعیف دارند؛ فاصله، موانع و محل روتر را بررسی کنید."
                                    else->"از روی اسکن فعلی، ازدحام شدید مشخص نیست؛ نتیجه قطعی نیازمند اندازه‌گیری مکرر است."
                                }
                                val bleAssessment=when{
                                    bleDevices.isEmpty()->"دستگاه BLE شناسایی نشده؛ اسکن را اجرا و دستگاه‌های خودتان را در حالت Advertising قرار دهید."
                                    weakBle>0->"چند دستگاه BLE با سیگنال ضعیف دیده شده‌اند؛ فاصله و موانع را بررسی کنید."
                                    else->"دستگاه‌های BLE قابل مشاهده‌اند؛ افت ارتباط را با اندازه‌گیری‌های تکراری مقایسه کنید."
                                }
                                Text("Radio Interference Lab • پایش زنده Android",color=Mint,fontWeight=FontWeight.Bold)
                                Text("این صفحه فقط داده‌های قابل‌دسترسی Android را تحلیل می‌کند؛ هیچ پارازیت یا فرمان قطع ارتباطی ارسال نمی‌شود.",color=Color.LightGray,fontSize=11.sp,lineHeight=16.sp)
                                Text("وضعیت لحظه‌ای Wi-Fi",color=Orange,fontWeight=FontWeight.Bold)
                                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                    listOf(
                                        listOf("شبکه‌ها" to wifiNetworks.size.toString(),"سیگنال قوی" to strongWifi.toString()),
                                        listOf("سیگنال ضعیف" to weakWifi.toString(),"کانال‌های دیده‌شده" to channelCounts.size.toString())
                                    ).forEach{rowItems->
                                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                            rowItems.forEach{(label,value)->
                                                Card(Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(12.dp)){
                                                    Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally){
                                                        Text(value,color=Mint,fontWeight=FontWeight.Bold,fontSize=20.sp)
                                                        Text(label,color=Color.LightGray,fontSize=10.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                DetailCard("تحلیل کانال Wi-Fi",busiest?.let{"کانال پرتراکم فعلی: ${it.first} • ${it.second} شبکه"}?:"اطلاعات کانال در دسترس نیست",channelCounts.take(5).map{"کانال ${it.first}: ${it.second} شبکه"}.ifEmpty{listOf("هنوز داده کانالی ثبت نشده است.")},wifiAssessment)
                                Text("وضعیت لحظه‌ای Bluetooth LE",color=Orange,fontWeight=FontWeight.Bold)
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    listOf("دستگاه‌های دیده‌شده" to bleDevices.size.toString(),"سیگنال قوی" to strongBle.toString(),"سیگنال ضعیف" to weakBle.toString()).forEach{(label,value)->
                                        Card(Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(12.dp)){
                                            Column(Modifier.fillMaxWidth().padding(9.dp),horizontalAlignment=Alignment.CenterHorizontally){
                                                Text(value,color=Mint,fontWeight=FontWeight.Bold,fontSize=19.sp)
                                                Text(label,color=Color.LightGray,fontSize=9.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                                            }
                                        }
                                    }
                                }
                                DetailCard("تحلیل Bluetooth",bleAssessment,listOf("دستگاه‌های با RSSI برابر یا بالاتر از ‎-65 dBm: $strongBle","دستگاه‌های با RSSI برابر یا پایین‌تر از ‎-85 dBm: $weakBle"),"RSSI فقط قدرت دریافتی تقریبی است و به‌تنهایی وجود جمر یا علت اختلال را اثبات نمی‌کند.")
                                Text("پایش Sub-GHz و شبکه موبایل",color=Orange,fontWeight=FontWeight.Bold)
                                DetailCard("محدودیت سخت‌افزار گوشی","گیرنده عمومی Sub-GHz در Android وجود ندارد",listOf("Sub-GHz: برای مشاهده طیف به گیرنده خارجی سازگار نیاز است؛ در این حالت فقط راهنمای نیازمندی نمایش داده می‌شود.","شبکه موبایل: Android اجازه پایش خام طیف یا ارسال اختلال را نمی‌دهد.","تشخیص جمر: از روی RSSI یا فهرست شبکه‌ها به‌تنهایی قابل اثبات نیست."),"برای تحلیل واقعی طیف در آینده می‌توان گیرنده مجاز SDR را از طریق USB-OTG اضافه کرد؛ نسخه فعلی فقط از حسگرها و APIهای عادی گوشی استفاده می‌کند.")
                                DetailCard("راهنمای کاهش تداخل","اقدامات پیشنهادی برای شبکه خودتان",listOf("روتر Wi-Fi را در محل باز و دور از موانع فلزی قرار دهید.","در تنظیمات روتر، کانال خلوت‌تر را با توجه به محیط انتخاب کنید.","برای دستگاه‌های BLE فاصله را کم و موانع را حذف کنید.","روتر و دستگاه‌ها را به‌روز نگه دارید و تکرارپذیری افت ارتباط را ثبت کنید."),wifiAssessment+"\\n"+bleAssessment)
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    Button(onClick=onWifiScan,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("اسکن Wi-Fi")}
                                    OutlinedButton(onClick=onBleScan,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("اسکن Bluetooth")}
                                }
                            }else{
                                Button(onClick={onSelect(item)},modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)){Text("بررسی / اجرای قابلیت")}
                            }
                            if(item.action=="usb"){
                                OutlinedButton(onClick=onUsbScan,modifier=Modifier.fillMaxWidth()){Text("اسکن دوباره USB")}
                                usbDevices.forEach{Text(it,color=Color.LightGray,fontSize=11.sp)}
                            }
                        }
                    }
                    }
                }
            }
        }
    }
    if(writeTarget!=null)AlertDialog(onDismissRequest={writeTarget=null},title={Text("نوشتن مقدار روی مشخصه",color=Mint)},text={Column{Text("UUID: "+writeTarget,color=Color.LightGray,fontSize=11.sp);OutlinedTextField(value=writeHex,onValueChange={writeHex=it},label={Text("داده هگز")},singleLine=true)}},confirmButton={TextButton(onClick={onGattWrite(writeTarget!!,writeHex);writeTarget=null}){Text("ارسال")}},dismissButton={TextButton(onClick={writeTarget=null}){Text("لغو")}},containerColor=Panel,titleContentColor=Mint,textContentColor=Color.White)
    if(showAbout)AlertDialog(onDismissRequest={showAbout=false},title={Text("درباره توسعه‌دهنده",color=Mint)},text={Column{Text("Kasra Yarahmadi");Text("ترنج رایانه اسپادانا");Text("torangrayaneh@gmail.com");Text("09202209190")}},confirmButton={TextButton(onClick={showAbout=false}){Text("بستن")}},containerColor=Panel,titleContentColor=Mint,textContentColor=Color.White)
}

@Composable
private fun GattServiceCard(
    serviceUuid:String,
    characteristics:List<GattCharacteristicInfo>,
    onRead:(String)->Unit,
    onWrite:(String)->Unit,
    onNotify:(String)->Unit
){
    var showTechnical by remember(serviceUuid) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF1B2A27)),shape=RoundedCornerShape(15.dp)){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
            Text(gattUuidName(serviceUuid),color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp)
            Text(gattServiceDescription(serviceUuid),color=Color.LightGray,fontSize=11.sp,lineHeight=16.sp)
            Text("${characteristics.size} مشخصه شناسایی‌شده",color=Orange,fontSize=10.sp)
            characteristics.forEach { ch ->
                GattCharacteristicCard(ch,onRead,onWrite,onNotify)
            }
            TextButton(onClick={showTechnical=!showTechnical}){
                Text(if(showTechnical)"پنهان‌کردن شناسه فنی" else "نمایش UUID فنی سرویس",color=Color.Gray,fontSize=10.sp)
            }
            if(showTechnical) Text(serviceUuid,color=Color.Gray,fontSize=9.sp)
        }
    }
}

@Composable
private fun GattCharacteristicCard(
    ch:GattCharacteristicInfo,
    onRead:(String)->Unit,
    onWrite:(String)->Unit,
    onNotify:(String)->Unit
){
    var showHelp by remember(ch.uuid) { mutableStateOf(false) }
    var showUuid by remember(ch.uuid) { mutableStateOf(false) }
    val canRead=ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0
    val canWrite=ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0
    val canNotify=ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0
    Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(12.dp)){
        Column(Modifier.fillMaxWidth().padding(11.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(gattUuidName(ch.uuid),color=Color.White,fontWeight=FontWeight.Bold,fontSize=12.sp)
            Text(gattCharacteristicDescription(ch.uuid),color=Color.LightGray,fontSize=10.sp,lineHeight=15.sp)
            val operations=buildList {
                if(canRead)add("خواندن")
                if(canWrite)add("نوشتن")
                if(canNotify)add("اعلان زنده")
            }
            Text(if(operations.isEmpty())"عملیات عمومی قابل اجرا اعلام نشده" else "قابلیت‌ها: "+operations.joinToString(" • "),color=Orange,fontSize=10.sp)
            if(ch.value.isNotBlank()) {
                Text("آخرین داده دریافتی",color=Mint,fontSize=10.sp,fontWeight=FontWeight.Bold)
                Text(ch.value,color=Color.White,fontSize=11.sp)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                if(canRead) OutlinedButton(onClick={onRead(ch.uuid)},modifier=Modifier.weight(1f)){Text("خواندن")}
                if(canWrite) OutlinedButton(onClick={onWrite(ch.uuid)},modifier=Modifier.weight(1f)){Text("نوشتن")}
                if(canNotify) OutlinedButton(onClick={onNotify(ch.uuid)},modifier=Modifier.weight(1f)){Text("اعلان")}
            }
            TextButton(onClick={showHelp=!showHelp}){
                Text(if(showHelp)"بستن راهنما" else "این دکمه‌ها چه کاری می‌کنند؟",color=Mint,fontSize=10.sp)
            }
            if(showHelp){
                if(canRead) Text("• خواندن: مقدار فعلی این مشخصه را از دستگاه می‌گیرد.",color=Color.LightGray,fontSize=10.sp)
                if(canWrite) Text("• نوشتن: داده مستندشده سازنده را ارسال می‌کند؛ مقدار تصادفی نفرستید.",color=Color.LightGray,fontSize=10.sp)
                if(canNotify) Text("• اعلان: دریافت تغییرات بعدی دستگاه را فعال می‌کند؛ برای توقف اعلان دوباره همین دکمه را بزنید.",color=Color.LightGray,fontSize=10.sp)
                if(operations.isEmpty()) Text("این مشخصه فقط توسط دستگاه معرفی شده و عملیات عمومی استانداردی برای آن در دسترس نیست.",color=Color.LightGray,fontSize=10.sp)
            }
            TextButton(onClick={showUuid=!showUuid}){
                Text(if(showUuid)"پنهان‌کردن UUID" else "شناسه فنی",color=Color.Gray,fontSize=9.sp)
            }
            if(showUuid) Text("Characteristic: ${ch.uuid}\nService: ${ch.serviceUuid}",color=Color.Gray,fontSize=9.sp)
        }
    }
}

private fun gattServiceDescription(uuid:String):String = when(uuid.lowercase()){
    "6e400001-b5a3-f393-e0a9-e50e24dcca9e" -> "کانال ارتباط سریال برای تبادل فرمان و پاسخ با بردهایی که از Nordic UART استفاده می‌کنند."
    "00001800-0000-1000-8000-00805f9b34fb" -> "اطلاعات پایه دستگاه و ویژگی‌های عمومی ارتباط Bluetooth."
    "00001801-0000-1000-8000-00805f9b34fb" -> "مدیریت تغییرات ساختار سرویس‌ها و مشخصه‌های GATT."
    "0000180a-0000-1000-8000-00805f9b34fb" -> "اطلاعات شناسایی مانند سازنده، مدل و نسخه سخت‌افزار یا نرم‌افزار."
    "0000180f-0000-1000-8000-00805f9b34fb" -> "وضعیت باتری دستگاه، در صورت پشتیبانی."
    "0000180d-0000-1000-8000-00805f9b34fb" -> "داده‌های ضربان قلب در تجهیزات سازگار."
    else -> "مجموعه‌ای از مشخصه‌ها و عملیات اعلام‌شده توسط همین دستگاه؛ قابلیت واقعی هر مورد در کارت زیر مشخص شده است."
}

private fun gattCharacteristicDescription(uuid:String):String = when(uuid.lowercase()){
    "6e400002-b5a3-f393-e0a9-e50e24dcca9e" -> "دریافت فرمان یا داده از برنامه روی برد سازگار (کانال RX)."
    "6e400003-b5a3-f393-e0a9-e50e24dcca9e" -> "دریافت پاسخ و داده‌های ارسالی برد در برنامه (کانال TX)."
    "00002a00-0000-1000-8000-00805f9b34fb" -> "نام عمومی دستگاه Bluetooth."
    "00002a01-0000-1000-8000-00805f9b34fb" -> "شناسه ظاهر یا نوع دستگاه."
    "00002a05-0000-1000-8000-00805f9b34fb" -> "اعلان تغییرات ساختار سرویس‌های GATT."
    "00002a19-0000-1000-8000-00805f9b34fb" -> "درصد تقریبی شارژ باتری دستگاه."
    "00002a29-0000-1000-8000-00805f9b34fb" -> "نام سازنده دستگاه."
    "00002a24-0000-1000-8000-00805f9b34fb" -> "شماره مدل دستگاه."
    else -> "کاربرد این مشخصه توسط سازنده تعیین می‌شود؛ پیش از نوشتن، قالب داده را از مستندات دستگاه بررسی کنید."
}

private fun gattUuidName(uuid:String):String = when(uuid.lowercase()) {
    "6e400001-b5a3-f393-e0a9-e50e24dcca9e" -> "سرویس ارتباط سریال Nordic UART"
    "6e400002-b5a3-f393-e0a9-e50e24dcca9e" -> "دریافت فرمان از گوشی (RX)"
    "6e400003-b5a3-f393-e0a9-e50e24dcca9e" -> "ارسال پاسخ به گوشی (TX)"
    "00001800-0000-1000-8000-00805f9b34fb" -> "سرویس اطلاعات عمومی دستگاه"
    "00001801-0000-1000-8000-00805f9b34fb" -> "سرویس مدیریت GATT"
    "0000180a-0000-1000-8000-00805f9b34fb" -> "سرویس اطلاعات سازنده و مدل"
    "0000180f-0000-1000-8000-00805f9b34fb" -> "سرویس باتری"
    "0000180d-0000-1000-8000-00805f9b34fb" -> "سرویس ضربان قلب"
    "00002a19-0000-1000-8000-00805f9b34fb" -> "سطح باتری"
    "00002a29-0000-1000-8000-00805f9b34fb" -> "نام سازنده"
    "00002a24-0000-1000-8000-00805f9b34fb" -> "شماره مدل"
    else -> "شناسه اختصاصی یا ناشناخته"
}

@Composable
private fun GuideCard(title:String,steps:List<String>){
    var expanded by remember(title,steps) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF20352F)),shape=RoundedCornerShape(15.dp)){
        Column(Modifier.fillMaxWidth().padding(13.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth().clickable { expanded=!expanded },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Text("آموزش و راهنمای استفاده",color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp)
                    Text(title,color=Color.White,fontSize=11.sp)
                }
                Text(if(expanded)"بستن −" else "مشاهده آموزش +",color=Orange,fontWeight=FontWeight.Bold,fontSize=11.sp)
            }
            if(expanded){
                steps.forEachIndexed { index,step ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.Top){
                        Text("${index+1}.",color=Mint,fontWeight=FontWeight.Bold,fontSize=12.sp)
                        Text(step,color=Color(0xFFE0E8E4),fontSize=11.sp,lineHeight=17.sp,modifier=Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(message:String){
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF1B3038)),shape=RoundedCornerShape(13.dp)){Text(message,color=Color.LightGray,fontSize=11.sp,modifier=Modifier.padding(12.dp))}
}
@Composable
private fun EmptyPanel(title:String,description:String){
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp)){
        Column(Modifier.fillMaxWidth().padding(18.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)){
            Text(title,color=Color.White,fontWeight=FontWeight.Bold);Text(description,color=Color.LightGray,fontSize=11.sp)
        }
    }
}
@Composable
private fun DetailCard(title:String,name:String,details:List<String>,description:String){
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)){
        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
            Text(title,color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp);Text(name,color=Color.White,fontWeight=FontWeight.Bold,fontSize=16.sp)
            details.forEach{Text(it,color=Color.LightGray,fontSize=11.sp)}
            Text(description,color=Orange,fontSize=11.sp)
        }
    }
}

@Composable
private fun RadarPanel(title:String,count:Int,levels:List<Int>,emptyText:String,labels:List<String> = emptyList()) {
    val sweepTransition=androidx.compose.animation.core.rememberInfiniteTransition(label="radar-sweep")
    val sweepAngle by sweepTransition.animateFloat(
        initialValue=0f,
        targetValue=360f,
        animationSpec=androidx.compose.animation.core.infiniteRepeatable(
            animation=androidx.compose.animation.core.tween(durationMillis=2600),
            repeatMode=androidx.compose.animation.core.RepeatMode.Restart
        ),
        label="radar-angle"
    )
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(title,color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp)
                Text("$count مورد",color=Orange,fontSize=11.sp)
            }
            Canvas(Modifier.fillMaxWidth().height(190.dp)) {
                val center=Offset(size.width/2f,size.height/2f)
                val radius=(size.minDimension/2f)-12.dp.toPx()
                for(i in 1..3) drawCircle(color=Mint.copy(alpha=0.20f),radius=radius*i/3f,center=center,style=Stroke(width=1.dp.toPx()))
                drawLine(Mint.copy(alpha=0.25f),Offset(center.x-radius,center.y),Offset(center.x+radius,center.y),1.dp.toPx())
                drawLine(Mint.copy(alpha=0.25f),Offset(center.x,center.y-radius),Offset(center.x,center.y+radius),1.dp.toPx())
                val sweepRadians=(sweepAngle*kotlin.math.PI/180.0).toFloat()
                drawLine(
                    color=Mint.copy(alpha=0.72f),
                    start=center,
                    end=Offset(center.x+kotlin.math.cos(sweepRadians)*radius,center.y+kotlin.math.sin(sweepRadians)*radius),
                    strokeWidth=2.dp.toPx()
                )
                levels.take(24).forEachIndexed { index,rssi ->
                    val strength=((rssi+100).coerceIn(0,70)/70f)
                    val distance=radius*(1f-strength*0.72f)
                    val angle=(index*2.39996f)-1.2f
                    val point=Offset(center.x+kotlin.math.cos(angle)*distance,center.y+kotlin.math.sin(angle)*distance)
                    drawCircle(color=Orange.copy(alpha=0.20f),radius=8.dp.toPx(),center=point)
                    drawCircle(color=Mint,radius=3.5.dp.toPx(),center=point)
                    if(index<labels.size && index<12){
                        val paint=android.graphics.Paint().apply{color=android.graphics.Color.WHITE;textSize=10.dp.toPx();isAntiAlias=true;setShadowLayer(2f,1f,1f,android.graphics.Color.BLACK)}
                        val label=labels[index].take(11)
                        val x=(point.x+9.dp.toPx()).coerceAtMost(size.width-78.dp.toPx())
                        drawContext.canvas.nativeCanvas.drawText(label,x,point.y-5.dp.toPx(),paint)
                    }
                }
                drawCircle(color=Orange,radius=4.dp.toPx(),center=center)
            }
            Text(if(count==0) emptyText else "نقاط رادار بر اساس قدرت سیگنال مرتب شده‌اند؛ برای جزئیات، فهرست نتایج را ببینید.",color=Color.LightGray,fontSize=10.sp)
        }
    }
}

