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
    var page by remember { mutableStateOf("نتایج") }
    var category by remember { mutableStateOf("همه") }
    var showAbout by remember { mutableStateOf(false) }
    var selectedTool by remember { mutableStateOf<ToolInfo?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var writeTarget by remember { mutableStateOf<String?>(null) }
    var writeHex by remember { mutableStateOf("") }
    var doorGuide by remember { mutableStateOf("یک عملیات را انتخاب کنید تا راهنمای مرحله‌به‌مرحله نمایش داده شود.")}
    val categories=listOf("همه","امکانات گوشی","ارتباطات","ماژول‌های جانبی","توسعه و عیب‌یابی","دستگاه Flipper")
    fun group(item:ToolInfo):String = when {
        item.name.contains("NFC") || item.name.contains("IR") -> "امکانات گوشی"
        item.name.contains("Bluetooth") || item.name.contains("USB") || item.name.contains("ESP32") -> "ارتباطات"
        item.name.contains("Sub-GHz") || item.name.contains("RFID") || item.name.contains("iButton") -> "ماژول‌های جانبی"
        item.name.contains("GPIO") || item.name.contains("I2C") -> "توسعه و عیب‌یابی"
        else -> "دستگاه Flipper"
    }
    val visible=tools.filter { (category=="همه" || group(it)==category) && (searchQuery.isBlank() || it.name.contains(searchQuery,true) || it.description.contains(searchQuery,true) || it.requirement.contains(searchQuery,true)) }
    fun goBack(){ when { selectedTool!=null -> selectedTool=null; page=="ابزارها" -> page="نتایج"; category!="همه" -> category="همه"; searchQuery.isNotBlank() -> searchQuery=""; else -> page="نتایج" } }
    BackHandler(enabled=selectedTool!=null || page!="نتایج" || category!="همه" || searchQuery.isNotBlank()){goBack()}
    MaterialTheme(colorScheme=darkColorScheme(primary=Mint,secondary=Orange,background=Ink,surface=Panel)){
        Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding().padding(horizontal=14.dp,vertical=7.dp)
            .pointerInput(selectedTool,page,category,searchQuery){
                var distance=0f
                detectHorizontalDragGestures(onHorizontalDrag={_,amount->distance+=amount},onDragEnd={if(distance>90f)goBack();distance=0f},onDragCancel={distance=0f})
            }){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Column {
                    Text("POCKET FLIPPER",color=Orange,fontSize=12.sp,fontWeight=FontWeight.Black,letterSpacing=2.sp)
                    Text(if(selectedTool!=null) selectedTool!!.name else if(page=="نتایج") "مرکز نتایج و اتصال" else "مرکز ابزارهای سخت‌افزاری",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    if(selectedTool!=null || page!="نتایج") TextButton(onClick={goBack()}){Text("بازگشت",color=Orange)}
                    TextButton(onClick={showAbout=true}){Text("درباره",color=Mint)}
                }
            }
            if(selectedTool==null){
                Spacer(Modifier.height(7.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Button(onClick=onWifiScan,modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(24.dp)){Text("رادار Wi-Fi")}
                    OutlinedButton(onClick=onBleScan,modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(24.dp)){Text("رادار Bluetooth")}
                }
                Card(Modifier.fillMaxWidth().padding(top=7.dp),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp)){
                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                        Text(connectionStatus,color=Color.LightGray,fontSize=11.sp,maxLines=2,modifier=Modifier.weight(1f))
                        if(gattConnected) TextButton(onClick=onBleDisconnect){Text("قطع",color=Orange)}
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if(selectedTool!=null){
                val item=selectedTool!!
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=8.dp)){
                    if(item.action=="door") {
                        Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth().padding(bottom=10.dp)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                Text("مرکز تخصصی ریموت کرکره‌ای",color=Mint,fontWeight=FontWeight.Bold,fontSize=17.sp)
                                Text("این بخش برای ریموت و گیرنده‌ای است که مالک آن هستید یا مجوز کار روی آن را دارید. گوشی به‌تنهایی فرستنده Sub-GHz نیست.",color=Color.LightGray,fontSize=12.sp)
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick={doorGuide="۱) فرکانس درج‌شده روی ریموت یا دفترچه گیرنده را بررسی کنید؛ معمولاً مقدار روی برچسب یا مشخصات سازنده آمده است. ۲) مدل و نوع مدولاسیون را از دفترچه گیرنده تطبیق دهید. تشخیص قطعی فرکانس از روی ظاهر ریموت ممکن نیست."},modifier=Modifier.weight(1f)) { Text("مشخصات ریموت") }
                                    OutlinedButton(onClick={doorGuide="۱) برق و ایمنی درب را طبق دفترچه سازنده بررسی کنید. ۲) دکمه Learn/Pair روی گیرنده را طبق دستور سازنده فعال کنید. ۳) دکمه ریموت اصلی مجاز را فشار دهید. ۴) عملکرد توقف اضطراری و حسگر مانع را آزمایش کنید."},modifier=Modifier.weight(1f)) { Text("ثبت ریموت اصلی") }
                                }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick={doorGuide="برای کنترل با گوشی از کنترلر هوشمند دارای رله خشک و ورودی سازگار با برد درب استفاده کنید. اتصال باید توسط فرد آشنا با برق و طبق نقشه سازنده انجام شود؛ خروجی رله نباید مستقیماً به موتور وصل شود."},modifier=Modifier.weight(1f)) { Text("کنترلر هوشمند") }
                                    OutlinedButton(onClick={doorGuide="باتری ریموت، خوردگی کنتاکت‌ها، برد ریموت، آنتن گیرنده، تغذیه برد و ورودی شستی دیواری را بررسی کنید. ابتدا با ریموت اصلی از فاصله نزدیک تست کنید."},modifier=Modifier.weight(1f)) { Text("عیب‌یابی") }
                                }
                                Text("راهنمای عملیات انتخاب‌شده",color=Orange,fontWeight=FontWeight.Bold,fontSize=13.sp)
                                Text(doorGuide,color=Color.White,fontSize=12.sp)
                                Text("ماژول‌های لازم برای کنترل از گوشی: گیرنده/کنترلر رله سازگار با برد کرکره؛ برای ارتباط رادیویی اختصاصی، فرستنده و گیرنده مجاز با فرکانس و پروتکل سازگار.",color=Color.LightGray,fontSize=11.sp)
                                Text("محدودیت امنیتی: کپی‌برداری یا بازپخش کدهای بازکننده و دورزدن Rolling Code پشتیبانی نمی‌شود. ریموت‌های Rolling Code باید از مسیر رسمی Pair شوند.",color=Orange,fontSize=11.sp,fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                    Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(18.dp)){
                        Column(Modifier.fillMaxWidth().padding(16.dp)){
                            Text(item.description,color=Color.White,fontSize=14.sp)
                            Spacer(Modifier.height(12.dp))
                            Text("وضعیت پشتیبانی",color=Orange,fontWeight=FontWeight.Bold)
                            Text(if(item.available==true) "قابلیت پایه روی گوشی شناسایی شده است؛ عملکرد کامل به شرایط سخت‌افزار و مجوزها بستگی دارد." else "برای اجرای واقعی به سخت‌افزار یا درایور جانبی نیاز است.",color=Color.LightGray,fontSize=13.sp)
                            Spacer(Modifier.height(10.dp))
                            Text("سخت‌افزار موردنیاز",color=Orange,fontWeight=FontWeight.Bold)
                            Text(item.requirement,color=Color.LightGray,fontSize=13.sp)
                            Spacer(Modifier.height(16.dp))
                            Button(onClick={onSelect(item)},modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)){Text("اجرای / بررسی")}
                        }
                    }
                }
            } else if(page=="نتایج"){
                Text("نتایج شناسایی",color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp,modifier=Modifier.padding(vertical=4.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=10.dp)){
                    item { RadarPanel(title="رادار Bluetooth LE",count=bleDevices.size,levels=bleDevices.map { it.rssi },emptyText="برای یافتن تجهیزات، اسکن Bluetooth را اجرا کنید.") }
                    item { RadarPanel(title="رادار Wi-Fi",count=wifiNetworks.size,levels=wifiNetworks.map { it.rssi },emptyText="برای یافتن شبکه‌های اطراف، رادار Wi-Fi را اجرا کنید.") }
                    if(wifiNetworks.isNotEmpty()) {
                        item { Text("شبکه‌های Wi-Fi شناسایی‌شده",color=Orange,fontWeight=FontWeight.Bold) }
                        items(wifiNetworks,key={it.bssid}) { net ->
                            Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(13.dp)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text(net.ssid,color=Mint,fontWeight=FontWeight.Bold); Text("${net.rssi} dBm",color=Color.White) }
                                    Text("${net.frequency} MHz • ${net.security}",color=Color.LightGray,fontSize=11.sp)
                                    Text(net.bssid,color=Color.Gray,fontSize=10.sp)
                                }
                            }
                        }
                    }
                    if(usbDevices.isNotEmpty()){
                        item { Text("دستگاه‌های USB",color=Orange,fontWeight=FontWeight.Bold) }
                        items(usbDevices){device->Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(13.dp)){Text(device,color=Color.White,modifier=Modifier.fillMaxWidth().padding(14.dp),fontSize=13.sp)}}
                    }
                    item {
                        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(13.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                                    Text("پنل کنترل اسپیکر انتخاب‌شده",color=Mint,fontWeight=FontWeight.Bold,fontSize=15.sp)
                                    TextButton(onClick=onRefreshMedia){Text("به‌روزرسانی",color=Orange)}
                                }
                                Text(audioRouteDescription,color=Color.LightGray,fontSize=12.sp)
                                if(selectedAudioDevice!=null) Text("دستگاه انتخاب‌شده: $selectedAudioDevice",color=Mint,fontSize=12.sp)
                                Text("این کنترل‌ها صدای رسانه و پخش‌کننده فعال Android را مدیریت می‌کنند؛ لزوماً فرمان داخلی اختصاصی اسپیکر نیستند.",color=Color.Gray,fontSize=10.sp)
                                if(selectedAudioDevice==null) {
                                    Text("ابتدا یک اسپیکر یا هدفون را از فهرست دستگاه‌های جفت‌شده انتخاب کنید.",color=Color.Gray,fontSize=11.sp)
                                } else if(!hasBluetoothAudioOutput) {
                                    Text("دستگاه «$selectedAudioDevice» انتخاب شده اما هنوز خروجی صوتی Bluetooth فعال نیست. ابتدا اتصال را از تنظیمات Android برقرار کنید.",color=Orange,fontSize=11.sp)
                                } else {
                                    Text("کنترل‌ها برای خروجی صوتی Bluetooth فعال اندروید اعمال می‌شوند: $selectedAudioDevice",color=Mint,fontSize=11.sp)
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Button(onClick=onMute,modifier=Modifier.weight(1f).heightIn(min=46.dp)) { Text(if(mediaMuted) "فعال‌کردن صدا" else "قطع صدا") }
                                        OutlinedButton(onClick={onVolumeChange((mediaVolume-1).coerceAtLeast(0))},modifier=Modifier.weight(1f).heightIn(min=46.dp)) { Text("صدای کمتر") }
                                        OutlinedButton(onClick={onVolumeChange((mediaVolume+1).coerceAtMost(maxMediaVolume))},modifier=Modifier.weight(1f).heightIn(min=46.dp)) { Text("صدای بیشتر") }
                                    }
                                    Text("شدت صدا: $mediaVolume از $maxMediaVolume",color=Color.White,fontSize=11.sp)
                                    Slider(value=mediaVolume.toFloat(),onValueChange={onVolumeChange(it.toInt())},valueRange=0f..maxMediaVolume.toFloat())
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick={onMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)},modifier=Modifier.weight(1f)) { Text("قبلی") }
                                        Button(onClick={onMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)},modifier=Modifier.weight(1f)) { Text("پخش / توقف") }
                                        OutlinedButton(onClick={onMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)},modifier=Modifier.weight(1f)) { Text("بعدی") }
                                    }
                                }
                                OutlinedButton(onClick=onBluetoothSettings,modifier=Modifier.fillMaxWidth().heightIn(min=44.dp)) { Text("تنظیمات اتصال و انتخاب اسپیکر") }
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                            Text("دستگاه‌های Bluetooth جفت‌شده",color=Orange,fontWeight=FontWeight.Bold,fontSize=13.sp)
                            TextButton(onClick=onRefreshPaired){Text("بازیابی فهرست",color=Mint)}
                        }
                    }
                    if(pairedBluetoothDevices.isEmpty()) item {
                        Text("دستگاه جفت‌شده‌ای در دسترس نیست یا مجوز Bluetooth هنوز داده نشده است.",color=Color.Gray,fontSize=11.sp)
                    }
                    items(pairedBluetoothDevices,key={it.substringAfter("|")}) { paired ->
                        val pairedName=paired.substringBefore("|")
                        Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(12.dp)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal=11.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(pairedName,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
                                    Text(paired.substringAfter("|"),color=Color.Gray,fontSize=10.sp)
                                }
                                TextButton(onClick={onSelectPaired(paired)}){Text(if(selectedAudioDevice==pairedName) "انتخاب‌شده" else "انتخاب",color=Mint)}
                                TextButton(onClick=onBluetoothSettings){Text("اتصال",color=Orange)}
                            }
                        }
                    }
                    item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("دستگاه‌های Bluetooth LE",color=Orange,fontWeight=FontWeight.Bold,fontSize=14.sp);Text(bleDevices.size.toString()+" مورد",color=Color.LightGray,fontSize=11.sp)} }
                    if(bleDevices.isEmpty()) item {
                        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)){
                            Column(Modifier.fillMaxWidth().padding(22.dp),horizontalAlignment=Alignment.CenterHorizontally){
                                Text("هنوز نتیجه‌ای ثبت نشده است",color=Color.White,fontWeight=FontWeight.Bold,fontSize=16.sp)
                                Text("برای مشاهده دستگاه‌های اطراف، اسکن Bluetooth را اجرا کنید.",color=Color.LightGray,fontSize=12.sp)
                                Button(onClick=onBleScan,modifier=Modifier.padding(top=12.dp)){Text("شروع اسکن")}
                            }
                        }
                    }
                    items(bleDevices,key={it.address}){d->
                        Card(Modifier.fillMaxWidth().then(if(d.connectable) Modifier.clickable{onBleConnect(d.address)} else Modifier),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(15.dp)){
                            Column(Modifier.padding(15.dp)){
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                                    Text(d.name,color=if(d.connectable) Mint else Orange,fontSize=15.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                                    Text(d.rssi.toString()+" dBm",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.Bold)
                                }
                                Text(d.address,color=Color.LightGray,fontSize=11.sp,modifier=Modifier.padding(top=5.dp))
                                Text(if(d.connectable) "قابل اتصال • لمس برای اتصال GATT" else "Beacon • غیرقابل اتصال",color=if(d.connectable) Mint else Color.Gray,fontSize=11.sp,modifier=Modifier.padding(top=5.dp))
                            }
                        }
                    }
                    if(bleDevices.isNotEmpty() && bleDevices.none{it.connectable}) item { Text("در این اسکن دستگاه قابل‌اتصال پیدا نشد؛ Beaconها امکان اتصال GATT ندارند.",color=Orange,fontSize=11.sp) }
                    if(gattConnected && selectedBleDeviceName!=null) item {
                        val esp32Service="6e400001-b5a3-f393-e0a9-e50e24dcca9e"
                        val esp32Rx=gattCharacteristics.firstOrNull { it.serviceUuid.equals(esp32Service,true) && it.uuid.equals("6e400002-b5a3-f393-e0a9-e50e24dcca9e",true) && it.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0 }
                        val esp32Tx=gattCharacteristics.any { it.serviceUuid.equals(esp32Service,true) && it.uuid.equals("6e400003-b5a3-f393-e0a9-e50e24dcca9e",true) && it.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY!=0 }
                        val readable=gattCharacteristics.count { it.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0 }
                        val writable=gattCharacteristics.count { it.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0 }
                        val notifiable=gattCharacteristics.count { it.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0 }
                        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Text("پنل اختصاصی دستگاه متصل",color=Mint,fontWeight=FontWeight.Bold,fontSize=15.sp)
                                Text(selectedBleDeviceName,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
                                if(esp32Rx!=null) {
                                    Text("پروفایل Pocket Flipper ESP32 شناسایی شد. فرمان‌های زیر از UART رسمی همین Firmware ارسال می‌شوند.",color=Color.LightGray,fontSize=11.sp)
                                    Text("آزمایش اتصال = بررسی پاسخ برد؛ اطلاعات برد = درخواست وضعیت و نسخه؛ راهنما = فهرست فرمان‌های پشتیبانی‌شده.",color=Orange,fontSize=10.sp)
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                                        Button(onClick={onGattWrite(esp32Rx.uuid,"50 49 4E 47 0A")},modifier=Modifier.weight(1f).heightIn(min=46.dp)){Text("آزمایش اتصال")}
                                        OutlinedButton(onClick={onGattWrite(esp32Rx.uuid,"49 4E 46 4F 0A")},modifier=Modifier.weight(1f).heightIn(min=46.dp)){Text("اطلاعات برد")}
                                        OutlinedButton(onClick={onGattWrite(esp32Rx.uuid,"48 45 4C 50 0A")},modifier=Modifier.weight(1f).heightIn(min=46.dp)){Text("راهنما")}
                                    }
                                    Text(if(esp32Tx) "پاسخ‌های برد از طریق اعلان BLE دریافت می‌شوند؛ نتیجه در وضعیت اتصال و مقدار مشخصه TX دیده می‌شود." else "کانال دریافت پاسخ TX در این دستگاه شناسایی نشد.",color=if(esp32Tx) Mint else Orange,fontSize=10.sp)
                                } else {
                                    Text("قابلیت‌های واقعی اعلام‌شده توسط دستگاه: $readable مشخصه خواندنی، $writable مشخصه نوشتنی و $notifiable کانال اعلان.",color=Color.LightGray,fontSize=11.sp)
                                    Text("برای هر مشخصه، فقط عملیات مجاز همان دستگاه در کارت پایین فعال می‌شود؛ فرمان عمومی و حدسی ارسال نمی‌شود.",color=Color.Gray,fontSize=10.sp)
                                }
                                OutlinedButton(onClick=onBleDisconnect,modifier=Modifier.fillMaxWidth().heightIn(min=44.dp)){Text("قطع اتصال دستگاه")}
                            }
                        }
                    }
                    if(gattDetails.isNotEmpty()){
                        item { Text("سرویس‌های GATT",color=Orange,fontWeight=FontWeight.Bold,fontSize=14.sp,modifier=Modifier.padding(top=8.dp)) }
                        items(gattDetails){row->Text(row,color=Color.LightGray,fontSize=11.sp,modifier=Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(8.dp)).padding(9.dp))}
                    }
                    items(gattCharacteristics,key={it.uuid}){ch->
                        Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(13.dp)){
                            Column(Modifier.padding(12.dp)){
                                Text(ch.uuid,color=Mint,fontSize=12.sp,fontWeight=FontWeight.Bold)
                                Text("سرویس: "+ch.serviceUuid,color=Color.LightGray,fontSize=10.sp)
                                Text("ویژگی‌ها: "+buildList { if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0)add("خواندن"); if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0)add("نوشتن"); if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY!=0)add("Notify"); if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE!=0)add("Indicate") }.joinToString("، ").ifEmpty { "بدون عملیات عمومی" },color=Color.LightGray,fontSize=10.sp)
                                Text("راهنمای عملیات: "+buildList { if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0)add("خواندن = دریافت مقدار فعلی"); if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0)add("نوشتن = ارسال داده مستند سازنده"); if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0)add("اعلان = دریافت تغییرات زنده") }.joinToString(" • "),color=Orange,fontSize=10.sp)
                                if(ch.value.isNotBlank()) Text("مقدار: "+ch.value,color=Color.White,fontSize=11.sp)
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    if(ch.properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ!=0) Button(onClick={onGattTest(ch.uuid)},modifier=Modifier.weight(1f)){Text("خواندن")}
                                    if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0) OutlinedButton(onClick={writeTarget=ch.uuid;writeHex=""},modifier=Modifier.weight(1f)){Text("نوشتن هگز")}
                                    if(ch.properties and (android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY or android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0) OutlinedButton(onClick={onGattTest(ch.uuid)},modifier=Modifier.weight(1f)){Text("اعلان")}
                                }
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedTextField(value=searchQuery,onValueChange={searchQuery=it},modifier=Modifier.weight(1f),singleLine=true,label={Text("جست‌وجوی ابزار")},placeholder={Text("NFC، ESP32، RFID")})
                    Text(visible.size.toString(),color=Mint,modifier=Modifier.align(Alignment.CenterVertically))
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=7.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    categories.forEach{cat->FilterChip(selected=category==cat,onClick={category=cat},label={Text(cat,fontSize=11.sp)})}
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=10.dp)){
                    items(visible,key={it.name}){item->
                        Card(Modifier.fillMaxWidth().clickable{selectedTool=item},colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(15.dp)){
                            Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){
                                    Text(item.name,color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp)
                                    Text(item.description,color=Color.LightGray,fontSize=11.sp,maxLines=2,modifier=Modifier.padding(top=4.dp))
                                }
                                Text(if(item.available==true)"داخلی" else "ماژول",color=Orange,fontSize=10.sp)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(18.dp)).padding(5.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("نتایج","ابزارها").forEach { tab->
                    val active=page==tab && selectedTool==null
                    Button(onClick={selectedTool=null;page=tab},modifier=Modifier.weight(1f).heightIn(min=46.dp),colors=ButtonDefaults.buttonColors(containerColor=if(active) Mint else Panel,contentColor=if(active) Ink else Color.White),shape=RoundedCornerShape(14.dp)){Text(tab,fontWeight=FontWeight.Bold)}
                }
                TextButton(onClick=onDocs,modifier=Modifier.weight(1f).heightIn(min=46.dp)){Text("راهنما",color=Orange)}
            }
        }
    }
    if(writeTarget!=null) AlertDialog(onDismissRequest={writeTarget=null},title={Text("نوشتن مقدار روی مشخصه",color=Mint)},text={Column { Text("UUID: "+writeTarget,color=Color.LightGray,fontSize=11.sp); OutlinedTextField(value=writeHex,onValueChange={writeHex=it},label={Text("داده هگز (مثلاً 01 A0 FF)")},singleLine=true) }},confirmButton={TextButton(onClick={onGattWrite(writeTarget!!,writeHex);writeTarget=null}){Text("ارسال")}},dismissButton={TextButton(onClick={writeTarget=null}){Text("لغو")}},containerColor=Panel,titleContentColor=Mint,textContentColor=Color.White)
    if(showAbout) AlertDialog(onDismissRequest={showAbout=false},title={Text("درباره توسعه‌دهنده",color=Mint)},text={Column{Text("Kasra Yarahmadi");Text("ترنج رایانه اسپادانا");Text("torangrayaneh@gmail.com");Text("09202209190")}},confirmButton={TextButton(onClick={showAbout=false}){Text("بستن")}},containerColor=Panel,titleContentColor=Mint,textContentColor=Color.White)
}

@Composable
private fun RadarPanel(title:String,count:Int,levels:List<Int>,emptyText:String) {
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
                }
                drawCircle(color=Orange,radius=4.dp.toPx(),center=center)
            }
            Text(if(count==0) emptyText else "نقاط رادار بر اساس قدرت سیگنال مرتب شده‌اند؛ برای جزئیات، فهرست نتایج را ببینید.",color=Color.LightGray,fontSize=10.sp)
        }
    }
}

