package com.torangrayaneh.pocketflipper

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.ConsumerIrManager
import android.hardware.usb.UsbManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.app.ActivityCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.torangrayaneh.pocketflipper.data.BleDeviceInfo
import com.torangrayaneh.pocketflipper.data.ToolItem
import com.torangrayaneh.pocketflipper.data.WifiNetworkInfo
import com.torangrayaneh.pocketflipper.ui.PocketFlipperApp
import com.torangrayaneh.pocketflipper.ui.screens.BluetoothLabContent
import com.torangrayaneh.pocketflipper.ui.screens.WifiLabContent

/**
 * Entry point – نگه داشتن منطق سخت‌افزاری در Activity
 * و واگذاری UI به ساختار ماژولار جدید.
 */
class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {

    private var nfcAdapter: NfcAdapter? = null
    private val scanHandler = Handler(Looper.getMainLooper())
    private val permissionRequestCode = 4102

    // UI state
    private var connectionStatus by mutableStateOf("آماده بررسی ابزارها.")
    private var statusMessage by mutableStateOf("")
    private var wifiNetworks by mutableStateOf(listOf<WifiNetworkInfo>())
    private var bleDevices by mutableStateOf(listOf<BleDeviceInfo>())
    private var isBleScanning by mutableStateOf(false)
    private var pendingWifiScan = false
    private var pendingBleScan = false

    private val wifiQrPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) {
            statusMessage = "انتخاب تصویر QR لغو شد."
            return@registerForActivityResult
        }
        statusMessage = "در حال خواندن QR تصویر..."
        try {
            val image = InputImage.fromFilePath(this, uri)
            val scanner = BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .build()
            )
            scanner.process(image)
                .addOnSuccessListener { codes ->
                    val raw = codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                    if (raw == null) {
                        statusMessage = "QR معتبر Wi-Fi در تصویر پیدا نشد."
                    } else {
                        val fields = raw.removePrefix("WIFI:").split(";").mapNotNull { part ->
                            val i = part.indexOf(':')
                            if (i > 0) part.substring(0, i) to part.substring(i + 1).replace("\\;", ";")
                            else null
                        }.toMap()
                        val ssid = fields["S"]
                        val password = fields["P"]
                        val security = fields["T"] ?: "نامشخص"
                        statusMessage = when {
                            raw.startsWith("WIFI:") && !ssid.isNullOrBlank() && !password.isNullOrBlank() ->
                                "QR وای‌فای خوانده شد\nنام شبکه: $ssid\nنوع امنیت: $security\nرمز عبور: $password"
                            raw.startsWith("WIFI:") && !ssid.isNullOrBlank() ->
                                "QR وای‌فای خوانده شد\nنام شبکه: $ssid\nاین QR رمز عبور ندارد یا شبکه بدون رمز است."
                            else -> "این QR از نوع اشتراک‌گذاری Wi-Fi نیست."
                        }
                    }
                }
                .addOnFailureListener { e ->
                    statusMessage = "خواندن QR ناموفق بود: ${e.localizedMessage ?: "خطای نامشخص"}"
                }
                .addOnCompleteListener { scanner.close() }
        } catch (e: Exception) {
            statusMessage = "بازکردن تصویر QR ناموفق بود: ${e.localizedMessage ?: "خطای نامشخص"}"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        setContent {
            PocketFlipperApp(
                connectionStatus = connectionStatus,
                onToolAction = { tool -> handleToolAction(tool) },
                statusMessage = statusMessage
            ) { tool ->
                when (tool.action) {
                    "wifi" -> WifiLabContent(
                        networks = wifiNetworks,
                        onScan = { startWifiScan() },
                        onOpenWifiSettings = {
                            runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                        },
                        onPickQrImage = { wifiQrPicker.launch("image/*") }
                    )
                    "bluetooth" -> BluetoothLabContent(
                        devices = bleDevices,
                        isScanning = isBleScanning,
                        onScan = { beginBleScan() },
                        onOpenBluetoothSettings = {
                            runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                        }
                    )
                    else -> { /* محتوای پیش‌فرض در ToolDetailScreen */ }
                }
            }
        }
    }

    private fun handleToolAction(tool: ToolItem) {
        statusMessage = ""
        when (tool.action) {
            "wifi" -> {
                statusMessage = "آزمایشگاه وای‌فای آماده است. اسکن را اجرا کنید."
                startWifiScan()
            }
            "wifi_qr" -> wifiQrPicker.launch("image/*")
            "bluetooth" -> {
                statusMessage = "در حال آماده‌سازی اسکن BLE..."
                beginBleScan()
            }
            "nfc" -> startNfc()
            "ir" -> {
                val ir = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
                statusMessage = if (ir?.hasIrEmitter() == true) {
                    "فرستنده IR داخلی شناسایی شد. برای ارسال فرمان به بانک کد و کنترل‌گر سازگار نیاز است."
                } else {
                    "این گوشی فرستنده IR داخلی ندارد. از فرستنده IR USB-C/BLE سازگار استفاده کنید."
                }
            }
            "usb" -> {
                val usbManager = getSystemService(Context.USB_SERVICE) as? UsbManager
                val count = usbManager?.deviceList?.size ?: 0
                statusMessage = "تعداد دستگاه USB شناسایی‌شده: $count\nارتباط سریال نیازمند مجوز USB و درایور مناسب است."
            }
            "esp32", "flipper" -> {
                statusMessage = "در حال جست‌وجوی دستگاه‌های BLE..."
                beginBleScan()
            }
            "door" -> {
                statusMessage = "بخش ریموت درب: فقط راه‌اندازی و عیب‌یابی مجاز است. برای ثبت ریموت از روش رسمی Learn/Pair گیرنده استفاده کنید."
            }
            else -> {
                statusMessage = "${tool.name}\nنیازمندی: ${tool.requirement}\nوضعیت: ${tool.status}"
            }
        }
    }

    // ---------- Wi-Fi ----------
    private fun startWifiScan() {
        val required = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = required.filter {
            ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            pendingWifiScan = true
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), permissionRequestCode)
            statusMessage = "برای اسکن وای‌فای مجوز لازم درخواست شد."
            return
        }
        pendingWifiScan = false
        performWifiScan()
    }

    private fun performWifiScan() {
        try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val success = wifiManager.startScan()
            statusMessage = if (success) "اسکن وای‌فای شروع شد..." else "درخواست اسکن رد شد (محدودیت سیستم)."
            scanHandler.postDelayed({
                try {
                    @Suppress("DEPRECATION")
                    val results = wifiManager.scanResults ?: emptyList()
                    wifiNetworks = results.map { r ->
                        val freq = r.frequency
                        val band = when {
                            freq in 2400..2500 -> "2.4 GHz"
                            freq in 4900..5900 -> "5 GHz"
                            freq >= 5925 -> "6 GHz"
                            else -> "نامشخص"
                        }
                        val channel = when {
                            freq in 2412..2484 -> ((freq - 2412) / 5) + 1
                            freq in 5170..5825 -> ((freq - 5170) / 5) + 34
                            else -> 0
                        }
                        val security = r.capabilities ?: "نامشخص"
                        val percent = ((r.level + 100).coerceIn(0, 70) * 100 / 70)
                        WifiNetworkInfo(
                            ssid = r.SSID ?: "",
                            bssid = r.BSSID ?: "",
                            rssi = r.level,
                            frequency = freq,
                            security = security,
                            channel = channel,
                            band = band,
                            signalPercent = percent
                        )
                    }.sortedByDescending { it.rssi }
                    statusMessage = "اسکن تمام شد • ${wifiNetworks.size} شبکه پیدا شد."
                } catch (e: Exception) {
                    statusMessage = "خواندن نتایج وای‌فای ناموفق بود: ${e.message}"
                }
            }, 2200)
        } catch (e: Exception) {
            statusMessage = "اسکن وای‌فای ناموفق بود: ${e.message}"
        }
    }

    // ---------- BLE ----------
    private fun beginBleScan() {
        val required = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = required.filter {
            ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            pendingBleScan = true
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), permissionRequestCode)
            statusMessage = "برای جست‌وجوی BLE مجوز لازم درخواست شد."
            return
        }
        pendingBleScan = false
        startBleScanNow()
    }

    private fun startBleScanNow() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            statusMessage = "این گوشی Bluetooth ندارد."
            return
        }
        if (!adapter.isEnabled) {
            statusMessage = "ابتدا Bluetooth را روشن کنید."
            runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            statusMessage = "اسکنر BLE در دسترس نیست."
            return
        }
        bleDevices = emptyList()
        isBleScanning = true
        statusMessage = "در حال اسکن BLE..."
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = runCatching { result.device.name }.getOrNull()
                    ?: result.scanRecord?.deviceName
                    ?: "بدون نام"
                val device = BleDeviceInfo(name, result.device.address, result.rssi, result.isConnectable)
                runOnUiThread {
                    val existing = bleDevices.firstOrNull { it.address == device.address }
                    bleDevices = if (existing == null) {
                        (bleDevices + device).sortedByDescending { it.rssi }.take(40)
                    } else {
                        bleDevices.map { if (it.address == device.address) device else it }
                            .sortedByDescending { it.rssi }
                    }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                runOnUiThread {
                    isBleScanning = false
                    statusMessage = "اسکن BLE ناموفق بود؛ کد خطا: $errorCode"
                }
            }
        }
        try {
            scanner.startScan(callback)
            scanHandler.postDelayed({
                runCatching { scanner.stopScan(callback) }
                isBleScanning = false
                statusMessage = "اسکن BLE تمام شد • ${bleDevices.size} دستگاه پیدا شد."
            }, 8000)
        } catch (e: SecurityException) {
            isBleScanning = false
            statusMessage = "مجوز BLE کافی نیست."
        }
    }

    // ---------- NFC ----------
    private fun startNfc() {
        if (nfcAdapter == null) {
            statusMessage = "این گوشی NFC ندارد."
            return
        }
        if (!nfcAdapter!!.isEnabled) {
            statusMessage = "NFC خاموش است. از تنظیمات آن را روشن کنید."
            runCatching { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
            return
        }
        statusMessage = "NFC آماده است. تگ را نزدیک گوشی نگه دارید."
        nfcAdapter?.enableReaderMode(
            this,
            this,
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                    NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V,
            null
        )
    }

    override fun onTagDiscovered(tag: Tag?) {
        if (tag == null) return
        val id = tag.id.joinToString(":") { "%02X".format(it) }
        val techs = tag.techList.joinToString(", ") { it.substringAfterLast('.') }
        runOnUiThread {
            statusMessage = "تگ NFC خوانده شد\nشناسه: $id\nفناوری‌ها: $techs"
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != permissionRequestCode) return
        val granted = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        if (granted) {
            if (pendingWifiScan) startWifiScan()
            if (pendingBleScan) beginBleScan()
        } else {
            statusMessage = "مجوزهای لازم داده نشد. بعضی قابلیت‌ها محدود می‌شوند."
        }
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableReaderMode(this)
    }
}
