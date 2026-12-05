package com.torangrayaneh.pocketflipper

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothProfile
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.view.KeyEvent
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class ToolInfo(val name:String,val description:String,val requirement:String,val available:Boolean?=null,val action:String="info")
private data class BleDeviceInfo(val name:String,val address:String,val rssi:Int,val connectable:Boolean)
private data class WifiNetworkInfo(val ssid:String,val bssid:String,val rssi:Int,val frequency:Int,val security:String)
private data class GattCharacteristicInfo(val serviceUuid:String,val uuid:String,val properties:Int,val value:String="")

class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {
    private var nfcAdapter:NfcAdapter?=null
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
    private var selectedBleDeviceName by mutableStateOf<String?>(null)
    private var hasBluetoothAudioOutput by mutableStateOf(false)
    private val gattConnectTimeout=Runnable { if(!gattConnected && activeGatt!=null) { runCatching { activeGatt?.disconnect(); activeGatt?.close() }; activeGatt=null; connectionStatus="مهلت اتصال GATT تمام شد؛ دستگاه پاسخ نداد یا اتصال را نپذیرفت." } }
    private var isBleScanning=false
    private var connectionStatus by mutableStateOf("USB-C/OTG و Bluetooth LE آماده بررسی هستند.")
    private val scanHandler=Handler(Looper.getMainLooper())
    private var bleScanCallback:ScanCallback?=null
    private val stopScanTask=Runnable { stopBleScan() }
    private val permissionRequestCode=4102

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter=NfcAdapter.getDefaultAdapter(this)
        val ir=getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        val ble=packageManager.hasSystemFeature("android.hardware.bluetooth_le")
        val usb=packageManager.hasSystemFeature("android.hardware.usb.host")
        tools=listOf(
            ToolInfo("Wi-Fi","اسکن شبکه‌های اطراف، نمایش SSID و BSSID، قدرت سیگنال، فرکانس و نوع امنیت برای عیب‌یابی شبکه‌های مجاز.","Wi-Fi داخلی گوشی و مجوزهای لازم",true,"wifi"),
            ToolInfo("NFC 13.56 MHz","خواندن شناسه و فناوری تگ‌های سازگار؛ فقط داده‌های قابل‌خواندن نمایش داده می‌شود.","گوشی دارای NFC و روشن بودن آن",nfcAdapter!=null,"nfc"),
            ToolInfo("Bluetooth LE","جست‌وجوی تجهیزات BLE، اتصال GATT، خواندن و نوشتن مشخصه‌های مجاز.","Bluetooth LE داخلی گوشی",ble,"bluetooth"),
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
            ToolInfo("آرشیو و گزارش آزمایش","نمایش وضعیت قابلیت‌ها و راهنمای ثبت نتایج تست در حافظه گوشی.","حافظه داخلی گوشی",true,"archive")
        )
        refreshUsbDevices()
        refreshMediaControls()
        refreshPairedBluetoothDevices()
        setContent {
            PocketFlipperApp(
                status, tools, connectionStatus, usbDevices, bleDevices, wifiNetworks, gattDetails, gattCharacteristics, gattConnected,
                pairedBluetoothDevices, selectedAudioDevice, audioRouteDescription, mediaVolume, maxMediaVolume, mediaMuted,
                selectedBleDeviceName, hasBluetoothAudioOutput,
                { handleTool(it) }, { refreshUsbDevices() }, { beginBleScan() }, { scanWifiNetworks() }, { connectBleDevice(it) }, { disconnectBle() }, { testGattCharacteristic(it) }, { uuid, hex -> writeGattCharacteristic(uuid,hex) },
                { refreshPairedBluetoothDevices(true) }, { selectedAudioDevice=it.substringBefore("|"); connectionStatus="دستگاه ${it.substringBefore("|")} انتخاب شد. کنترل‌های رسانه روی خروجی فعال اندروید اعمال می‌شوند." },
                { runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }, { applyMediaVolume(it) }, { toggleMediaMute() }, { sendMediaKey(it) }, { refreshMediaControls() },
                { startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://docs.flipper.net/zero"))) }
            )
        }
    }

    private fun handleTool(item:ToolInfo) {
        when(item.action) {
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
            ActivityCompat.requestPermissions(this,arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),permissionRequestCode)
            connectionStatus="برای نمایش نام شبکه‌های اطراف، مجوز مکان هنگام استفاده لازم است."
            return
        }
        val manager=applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if(!manager.isWifiEnabled) {
            connectionStatus="Wi-Fi خاموش است؛ ابتدا Wi-Fi را روشن کنید."
            runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            return
        }
        try {
            val started=manager.startScan()
            connectionStatus=if(started) "اسکن Wi-Fi شروع شد؛ نتایج در حال دریافت هستند." else "محدودیت اسکن Android فعال است؛ آخرین نتایج مجاز نمایش داده می‌شوند."
            scanHandler.postDelayed({
                try {
                    wifiNetworks=manager.scanResults.map { result ->
                        WifiNetworkInfo(result.SSID.ifBlank { "شبکه مخفی" },result.BSSID ?: "نامشخص",result.level,result.frequency,
                            when { result.capabilities.contains("WPA3") -> "WPA3"; result.capabilities.contains("WPA2") -> "WPA2"; result.capabilities.contains("WPA") -> "WPA"; result.capabilities.contains("WEP") -> "WEP"; else -> "باز / نامشخص" })
                    }.distinctBy { it.bssid }.sortedByDescending { it.rssi }.take(40)
                    connectionStatus="اسکن Wi-Fi تمام شد: ${wifiNetworks.size} شبکه قابل مشاهده."
                } catch(e:SecurityException) { connectionStatus="مجوز مکان برای خواندن نتایج Wi-Fi لازم است." }
            },1800)
        } catch(e:Exception) { connectionStatus="اسکن Wi-Fi ناموفق بود: ${e.message ?: "خطای نامشخص"}" }
    }

    private fun beginBleScan() {
        val required=if(Build.VERSION.SDK_INT>=31) arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing=required.filter { ActivityCompat.checkSelfPermission(this,it)!=PackageManager.PERMISSION_GRANTED }
        if(missing.isNotEmpty()) { ActivityCompat.requestPermissions(this,missing.toTypedArray(),permissionRequestCode); connectionStatus="برای جست‌وجوی BLE مجوز لازم درخواست شد."; return }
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
                    if(old==null) bleDevices=(bleDevices+device).take(30)
                    else if(old.connectable!=device.connectable || kotlin.math.abs(old.rssi-device.rssi)>=5 || (old.name=="بدون نام" && device.name!="بدون نام"))
                        bleDevices=bleDevices.map { if(it.address==device.address) device else it }
                }
            }
            override fun onScanFailed(errorCode:Int) { runOnUiThread { connectionStatus="اسکن BLE ناموفق بود؛ کد خطا: $errorCode" } }
        }
        try {
            bleScanCallback=callback
            activeScanner=scanner
            scanner.startScan(callback)
            isBleScanning=true
            connectionStatus="جست‌وجوی BLE به مدت ۱۰ ثانیه فعال شد. دستگاه‌های قابل‌اتصال از Beacon جدا نمایش داده می‌شوند."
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
                            val header="سرویس: ${service.uuid}"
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
                    val value=characteristic.value?.joinToString(" ") { "%02X".format(it) } ?: "(خالی)"
                    runOnUiThread { gattCharacteristics=gattCharacteristics.map { if(it.uuid==characteristic.uuid.toString()) it.copy(value=value) else it }; connectionStatus="داده جدید از ${characteristic.uuid}: $value" }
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
                val scanGranted=if(Build.VERSION.SDK_INT>=31) ActivityCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED else ActivityCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
                if(scanGranted) startBleScanNow()
            } else connectionStatus="مجوز Bluetooth رد شد؛ برای استفاده از همه امکانات، مجوزهای درخواستی را تأیید کنید."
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


@Composable
private fun PocketFlipperApp(status:String,tools:List<ToolInfo>,connectionStatus:String,usbDevices:List<String>,bleDevices:List<BleDeviceInfo>,wifiNetworks:List<WifiNetworkInfo>,gattDetails:List<String>,gattCharacteristics:List<GattCharacteristicInfo>,gattConnected:Boolean,pairedBluetoothDevices:List<String>,selectedAudioDevice:String?,audioRouteDescription:String,mediaVolume:Int,maxMediaVolume:Int,mediaMuted:Boolean,selectedBleDeviceName:String?,hasBluetoothAudioOutput:Boolean,onSelect:(ToolInfo)->Unit,onUsbScan:()->Unit,onBleScan:()->Unit,onWifiScan:()->Unit,onBleConnect:(String)->Unit,onBleDisconnect:()->Unit,onGattTest:(String)->Unit,onGattWrite:(String,String)->Unit,onRefreshPaired:()->Unit,onSelectPaired:(String)->Unit,onBluetoothSettings:()->Unit,onVolumeChange:(Int)->Unit,onMute:()->Unit,onMediaKey:(Int)->Unit,onRefreshMedia:()->Unit,onDocs:()->Unit){
    var selectedTool by remember { mutableStateOf<ToolInfo?>(null) }
    var selectedWifi by remember { mutableStateOf<WifiNetworkInfo?>(null) }
    var selectedBle by remember { mutableStateOf<BleDeviceInfo?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var writeTarget by remember { mutableStateOf<String?>(null) }
    var writeHex by remember { mutableStateOf("") }
    var doorGuide by remember { mutableStateOf("یک عملیات را انتخاب کنید تا راهنمای مرحله‌به‌مرحله نمایش داده شود.") }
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
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(bottom=12.dp)){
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
                            Row(Modifier.fillMaxWidth().padding(15.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                Box(Modifier.size(48.dp).background(Color(0xFF173642),RoundedCornerShape(14.dp)),contentAlignment=Alignment.Center){
                                    Text(when(item.action){"wifi"->"◉";"bluetooth"->"ᛒ";"door"->"⌁";"esp32"->"▦";"nfc"->"▤";"ir"->"⌁";else->"◈"},color=Mint,fontSize=25.sp,fontWeight=FontWeight.Bold)
                                }
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    Text(item.name,color=Color.White,fontWeight=FontWeight.Bold,fontSize=15.sp)
                                    Text(subtitle,color=Color.LightGray,fontSize=11.sp)
                                    Text(if(item.available==true)"قابلیت داخلی / آماده بررسی" else "نیازمند ماژول یا سخت‌افزار جانبی",color=Orange,fontSize=10.sp)
                                }
                                Text("›",color=Mint,fontSize=27.sp)
                            }
                        }
                    }
                    item{StatusCard(connectionStatus)}
                }
            }else{
                val item=selectedTool!!
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    if(selectedWifi!=null){
                        val net=selectedWifi!!
                        DetailCard("صفحه اختصاصی شبکه Wi-Fi",net.ssid,listOf("BSSID: "+net.bssid,"قدرت سیگنال: "+net.rssi+" dBm","فرکانس: "+net.frequency+" MHz","امنیت: "+net.security),"این صفحه اطلاعات همان شبکه را نشان می‌دهد. برای اتصال، تنظیمات رسمی Wi-Fi اندروید را باز کنید.")
                        Button(onClick=onWifiScan,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("به‌روزرسانی اسکن")}
                        OutlinedButton(onClick={onBluetoothSettings},modifier=Modifier.fillMaxWidth()){Text("بازگشت به فهرست شبکه‌ها");selectedWifi=null}
                    }else if(selectedBle!=null){
                        val dev=selectedBle!!
                        DetailCard("صفحه اختصاصی دستگاه Bluetooth",dev.name,listOf("نشانی: "+dev.address,"قدرت سیگنال: "+dev.rssi+" dBm","قابلیت اتصال: "+if(dev.connectable)"بله" else "خیر","وضعیت GATT: "+if(gattConnected)"متصل" else "متصل نیست"),"عملیات این صفحه به قابلیت‌هایی محدود است که دستگاه واقعاً از طریق BLE/GATT اعلام کرده است.")
                        if(!gattConnected && dev.connectable) Button(onClick={onBleConnect(dev.address)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("اتصال به دستگاه")}
                        if(gattConnected){
                            Text("سرویس‌ها و عملیات دستگاه",color=Mint,fontWeight=FontWeight.Bold)
                            gattDetails.forEach{Text(it,color=Color.LightGray,fontSize=10.sp)}
                            gattCharacteristics.forEach{ch->
                                Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(13.dp)){
                                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                        Text(ch.uuid,color=Mint,fontWeight=FontWeight.Bold,fontSize=11.sp)
                                        Text("سرویس: "+ch.serviceUuid,color=Color.LightGray,fontSize=9.sp)
                                        Text("ویژگی‌ها: "+ch.properties,color=Orange,fontSize=10.sp)
                                        Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
                                            if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0) OutlinedButton(onClick={onGattTest(ch.uuid)}){Text("خواندن")}
                                            if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0) OutlinedButton(onClick={writeTarget=ch.uuid;writeHex=""}){Text("نوشتن داده")}
                                            if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0) OutlinedButton(onClick={onGattTest(ch.uuid)}){Text("اعلان")}
                                        }
                                    }
                                }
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
                            Text("شبکه‌های پیدا شده ("+wifiNetworks.size+")",color=Mint,fontWeight=FontWeight.Bold)
                            if(wifiNetworks.isEmpty()) EmptyPanel("هنوز شبکه‌ای پیدا نشده است","اسکن را اجرا کنید؛ نتایج به مجوزهای Android و محدودیت اسکن سیستم وابسته است.")
                            wifiNetworks.forEach{net->
                                Card(Modifier.fillMaxWidth().clickable{selectedWifi=net},colors=CardDefaults.cardColors(containerColor=if(selectedWifi?.bssid==net.bssid)Color(0xFF23434A) else Panel),shape=RoundedCornerShape(14.dp)){
                                    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                            Text(net.ssid,color=Color.White,fontWeight=FontWeight.Bold)
                                            Text(net.frequency.toString()+" MHz • "+net.security,color=Color.LightGray,fontSize=11.sp)
                                            Text(net.bssid,color=Color.Gray,fontSize=10.sp)
                                        }
                                        Column(horizontalAlignment=Alignment.End){Text(net.rssi.toString()+" dBm",color=Mint,fontWeight=FontWeight.Bold);Text("جزئیات ←",color=Orange,fontSize=10.sp)}
                                    }
                                }
                            }
                            selectedWifi?.let{net->DetailCard("جزئیات شبکه انتخاب‌شده",net.ssid,listOf("BSSID: "+net.bssid,"قدرت سیگنال: "+net.rssi+" dBm","فرکانس: "+net.frequency+" MHz","امنیت: "+net.security),"اطلاعات شبکه برای بررسی و عیب‌یابی اتصال نمایش داده شده است.")}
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
                                }
                                gattCharacteristics.forEach{ch->
                                    Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(13.dp)){
                                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                            Text(ch.uuid,color=Mint,fontWeight=FontWeight.Bold,fontSize=11.sp)
                                            Text("سرویس: "+ch.serviceUuid,color=Color.LightGray,fontSize=9.sp)
                                            Text("عملیات اعلام‌شده: "+buildList{if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0)add("خواندن");if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0)add("نوشتن");if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0)add("اعلان")}.joinToString("، "),color=Orange,fontSize=10.sp)
                                            Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
                                                if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0)OutlinedButton(onClick={onGattTest(ch.uuid)}){Text("خواندن")}
                                                if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0)OutlinedButton(onClick={writeTarget=ch.uuid;writeHex=""}){Text("نوشتن داده")}
                                                if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0)OutlinedButton(onClick={onGattTest(ch.uuid)}){Text("اعلان")}
                                            }
                                        }
                                    }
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
                            DetailCard("مرکز تخصصی ریموت درب و کرکره","ESP32-S3 + CC1101",listOf("اسکن غیرفعال فرکانس‌های پشتیبانی‌شده","نمایش RSSI و فعالیت احتمالی سیگنال","تشخیص نیاز به ثبت مجاز برای Rolling Code","مدیریت کنترلر و راهنمای Learn / Pair"),"ابتدا از منوی Bluetooth یا پل ESP32 به برد PocketFlipper-S3 متصل شوید؛ سپس فرمان‌های این صفحه از طریق BLE به برد ارسال می‌شوند.")
                            Text("کنترل اسکن Sub-GHz",color=Mint,fontWeight=FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                Button(onClick={onGattWrite("6E400002-B5A3-F393-E0A9-E50E24DCCA9E","53 55 42 47 48 5A 5F 53 54 41 54 55 53 0A")},modifier=Modifier.weight(1f)){Text("وضعیت ماژول")}
                                OutlinedButton(onClick={onGattWrite("6E400002-B5A3-F393-E0A9-E50E24DCCA9E","53 55 42 47 48 5A 5F 53 43 41 4E 0A")},modifier=Modifier.weight(1f)){Text("شروع اسکن")}
                            }
                            OutlinedButton(onClick={onGattWrite("6E400002-B5A3-F393-E0A9-E50E24DCCA9E","53 55 42 47 48 5A 5F 53 54 4F 50 0A")},modifier=Modifier.fillMaxWidth()){Text("توقف اسکن")}
                            StatusCard(connectionStatus)
                            Text("نتایج اسکن",color=Orange,fontWeight=FontWeight.Bold)
                            Text("پاسخ‌های زنده SCAN_RESULT و وضعیت اتصال در کارت بالا نمایش داده می‌شوند. RSSI فقط نشانگر فعالیت احتمالی است و به‌تنهایی کد ریموت یا پروتکل را شناسایی نمی‌کند.",color=Color.LightGray,fontSize=11.sp)
                            listOf(
                                "مشخصات ریموت" to "فرکانس، مدل و نوع پروتکل را از برچسب یا دفترچه سازنده بررسی کنید؛ تشخیص قطعی از ظاهر ممکن نیست.",
                                "ثبت ریموت اصلی" to "طبق دفترچه گیرنده، حالت Learn/Pair را فعال کنید و ریموت اصلی مجاز را ثبت کنید. حسگر مانع و توقف اضطراری را نیز آزمایش کنید.",
                                "کنترلر هوشمند" to "از کنترلر دارای رله خشک و ورودی سازگار با برد درب استفاده کنید. سیم‌کشی باید توسط فرد متخصص و مطابق نقشه سازنده انجام شود.",
                                "عیب‌یابی" to "باتری، کنتاکت‌ها، آنتن گیرنده، تغذیه برد و ورودی شستی را بررسی کنید."
                            ).forEach{(label,guide)->OutlinedButton(onClick={doorGuide=guide},modifier=Modifier.fillMaxWidth().heightIn(min=46.dp)){Text(label)}}
                            StatusCard(doorGuide)
                            Text("این نسخه اسکن را فقط به‌صورت دریافت غیرفعال انجام می‌دهد؛ کپی، بازپخش کدهای امنیتی یا دورزدن Rolling Code انجام نمی‌شود. برای ریموت‌های متغیر از ثبت رسمی گیرنده استفاده کنید.",color=Orange,fontSize=11.sp)
                        }
                        else->{
                            DetailCard(item.name,item.description,listOf("وضعیت: "+if(item.available==true)"قابل بررسی روی گوشی" else "نیازمند ماژول جانبی","نیازمندی: "+item.requirement),"این صفحه ابزارها، وضعیت و راهنمای موردنیاز همین قابلیت را یکجا نمایش می‌دهد.")
                            Button(onClick={onSelect(item)},modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)){Text("بررسی / اجرای قابلیت")}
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

