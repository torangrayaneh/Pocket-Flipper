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
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class ToolInfo(val name:String,val description:String,val requirement:String,val available:Boolean?=null,val action:String="info")
private data class BleDeviceInfo(val name:String,val address:String,val rssi:Int)

class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {
    private var nfcAdapter:NfcAdapter?=null
    private var readerActive=false
    private var status by mutableStateOf("یک ابزار را انتخاب کنید.")
    private var tools by mutableStateOf(listOf<ToolInfo>())
    private var usbDevices by mutableStateOf(listOf<String>())
    private var bleDevices by mutableStateOf(listOf<BleDeviceInfo>())
    private var activeScanner:android.bluetooth.le.BluetoothLeScanner?=null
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
            ToolInfo("Bluetooth LE","جست‌وجوی تجهیزات BLE و آماده‌سازی اتصال بی‌سیم.","Bluetooth LE داخلی گوشی",ble,"bluetooth"),
            ToolInfo("Infrared (IR)","بررسی فرستنده IR داخلی برای کنترل لوازم شخصی با پروتکل سازگار.","گوشی دارای IR blaster یا فرستنده USB جانبی",ir?.hasIrEmitter()==true,"ir"),
            ToolInfo("Sub-GHz","تحلیل آزمایشگاهی سیگنال‌های مجاز؛ ارسال تابع قوانین باند و توان منطقه است.","ماژول CC1101 با رابط USB/BLE و firmware سازگار",false),
            ToolInfo("RFID 125 kHz","خواندن تگ‌های آزمایشی متعلق به شما؛ NFC گوشی این فرکانس را پشتیبانی نمی‌کند.","ماژول RFID 125 kHz مانند RDM6300 یا برد سازگار",false),
            ToolInfo("iButton / 1-Wire","بررسی باس 1-Wire و کلیدهای آزمایشی خودتان.","مبدل 1-Wire به USB-UART یا برد میکروکنترلری",false),
            ToolInfo("GPIO / UART","عیب‌یابی بردها و مشاهده داده سریال؛ اتصال مستقیم GPIO گوشی ممکن نیست.","USB-OTG + USB-UART؛ برد رابط محافظت‌شده 3.3V برای GPIO",usb,"usb"),
            ToolInfo("I2C / SPI","توسعه و عیب‌یابی باس‌های الکترونیکی با رابط جانبی.","برد واسط USB/BLE با firmware و پروتکل مشخص",false),
            ToolInfo("اتصال به Flipper Zero واقعی","اتصال بی‌سیم یا USB برای مدیریت قابلیت‌های پشتیبانی‌شده؛ نیازمند پیاده‌سازی پروتکل دستگاه.","خود دستگاه Flipper Zero و کابل USB یا Bluetooth فعال",false),
            ToolInfo("آرشیو و گزارش آزمایش","ذخیره‌سازی محلی یادداشت‌ها و نتایج آزمایش در نسخه بعدی.","حافظه داخلی گوشی",true)
        )
        refreshUsbDevices()
        setContent {
            PocketFlipperApp(
                status, tools, connectionStatus, usbDevices, bleDevices,
                { handleTool(it) }, { refreshUsbDevices() }, { beginBleScan() },
                { startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://docs.flipper.net/zero"))) }
            )
        }
    }

    private fun handleTool(item:ToolInfo) {
        when(item.action) {
            "nfc" -> startNfc()
            "bluetooth" -> beginBleScan()
            "ir" -> { val m=getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager; status=if(m?.hasIrEmitter()==true) "فرستنده IR داخلی شناسایی شد؛ برای ارسال فرمان باید بانک کد و کنترل‌گر IR پیاده‌سازی شود." else "این گوشی فرستنده IR داخلی ندارد؛ از فرستنده IR USB-C/BLE سازگار استفاده کنید." }
            "usb" -> { refreshUsbDevices(); status="فهرست دستگاه‌های USB به‌روزرسانی شد. برای تبادل داده، درایور و پروتکل ماژول نیز لازم است." }
            else -> status="${item.name}\nنیازمندی: ${item.requirement}\nاین بخش پس از اتصال سخت‌افزار و پیاده‌سازی درایور فعال می‌شود."
        }
    }

    private fun refreshUsbDevices() {
        val manager=getSystemService(Context.USB_SERVICE) as UsbManager
        usbDevices=manager.deviceList.values.map {
            "USB device • VID %04X / PID %04X • %s".format(it.vendorId,it.productId,it.productName ?: it.deviceName)
        }
        connectionStatus=if(usbDevices.isEmpty()) "هیچ دستگاه USB شناسایی نشد؛ ماژول را با کابل OTG وصل و دوباره جست‌وجو کنید." else "دستگاه USB شناسایی شد؛ برای ارتباط سریال، درایور مناسب ماژول لازم است."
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
                val device=BleDeviceInfo(name,result.device.address,result.rssi)
                runOnUiThread {
                    val old=bleDevices.firstOrNull { it.address==device.address }
                    if(old==null) bleDevices=(bleDevices+device).take(30)
                    else if(kotlin.math.abs(old.rssi-device.rssi)>=5 || (old.name=="بدون نام" && device.name!="بدون نام"))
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
            connectionStatus="جست‌وجوی BLE به مدت ۱۰ ثانیه فعال شد. دستگاه‌ها بر اساس آدرس یکتا نمایش داده می‌شوند."
            scanHandler.removeCallbacks(stopScanTask)
            scanHandler.postDelayed(stopScanTask,10_000)
        } catch (_:SecurityException) { connectionStatus="مجوز Bluetooth داده نشده است." }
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
            connectionStatus=if(bleDevices.isEmpty()) "اسکن پایان یافت؛ دستگاه BLE پیدا نشد." else "اسکن پایان یافت؛ ${bleDevices.size} دستگاه یکتا پیدا شد. اتصال GATT هنوز پیاده‌سازی نشده است."
        }
    }

    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==permissionRequestCode) {
            if(grantResults.isNotEmpty() && grantResults.all { it==PackageManager.PERMISSION_GRANTED }) startBleScanNow()
            else connectionStatus="مجوز اسکن Bluetooth رد شد."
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
    override fun onPause(){if(readerActive){nfcAdapter?.disableReaderMode(this);readerActive=false};stopBleScan();super.onPause()}
}

private val Ink=Color(0xFF0B1010)
private val Panel=Color(0xFF182321)
private val Mint=Color(0xFFB8F36B)
private val Orange=Color(0xFFFF8A24)

@Composable
private fun PocketFlipperApp(status:String,tools:List<ToolInfo>,connectionStatus:String,usbDevices:List<String>,bleDevices:List<BleDeviceInfo>,onSelect:(ToolInfo)->Unit,onUsbScan:()->Unit,onBleScan:()->Unit,onDocs:()->Unit){
    var category by remember { mutableStateOf("همه") }
    var showAbout by remember { mutableStateOf(false) }
    val categories=listOf("همه","امکانات گوشی","ارتباطات","ماژول‌های جانبی","توسعه و عیب‌یابی","دستگاه Flipper")
    fun group(item:ToolInfo):String = when {
        item.name.contains("NFC") || item.name.contains("IR") || item.name.contains("مادون") -> "امکانات گوشی"
        item.name.contains("Bluetooth") || item.name.contains("USB") -> "ارتباطات"
        item.name.contains("Sub-GHz") || item.name.contains("RFID") || item.name.contains("iButton") -> "ماژول‌های جانبی"
        item.name.contains("GPIO") || item.name.contains("I2C") -> "توسعه و عیب‌یابی"
        else -> "دستگاه Flipper"
    }
    val visible=if(category=="همه") tools else tools.filter { group(it)==category }
    MaterialTheme(colorScheme=darkColorScheme(primary=Mint,secondary=Orange,background=Ink,surface=Panel)){
        Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding().padding(horizontal=16.dp,vertical=10.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Column {
                    Text("POCKET FLIPPER",color=Orange,fontSize=13.sp,fontWeight=FontWeight.Black,letterSpacing=2.sp)
                    Text("مرکز ابزارهای سخت‌افزاری",color=Color.White,fontSize=22.sp,fontWeight=FontWeight.Bold)
                    Text("مدیریت امکانات گوشی و ماژول‌ها",color=Color.LightGray,fontSize=12.sp)
                }
                TextButton(onClick={showAbout=true}){Text("درباره",color=Mint)}
            }
            Spacer(Modifier.height(10.dp))
            Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(18.dp)){
                Column(Modifier.fillMaxWidth().padding(13.dp)){
                    Text("اتصال و شناسایی",color=Mint,fontWeight=FontWeight.Bold)
                    Text(connectionStatus,color=Color.LightGray,fontSize=12.sp,modifier=Modifier.padding(top=4.dp))
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Button(onClick=onUsbScan,modifier=Modifier.weight(1f)){Text("جست‌وجوی USB",fontSize=12.sp)}
                        Button(onClick=onBleScan,modifier=Modifier.weight(1f)){Text("اسکن Bluetooth",fontSize=12.sp)}
                    }
                    if(usbDevices.isNotEmpty()){
                        Text("USB",color=Orange,fontWeight=FontWeight.Bold,fontSize=12.sp)
                        usbDevices.take(3).forEach{Text(it,color=Color.LightGray,fontSize=11.sp)}
                    }
                    if(bleDevices.isNotEmpty()){
                        Text("دستگاه‌های BLE: "+bleDevices.size+" دستگاه یکتا",color=Orange,fontWeight=FontWeight.Bold,fontSize=12.sp,modifier=Modifier.padding(top=6.dp))
                        bleDevices.take(6).forEach{d->Text(d.name+" • "+d.address+" • "+d.rssi+" dBm",color=Color.LightGray,fontSize=11.sp)}
                        if(bleDevices.size>6) Text("و "+(bleDevices.size-6)+" دستگاه دیگر",color=Color.Gray,fontSize=10.sp)
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            Text("وضعیت ابزار",color=Mint,fontWeight=FontWeight.Bold,fontSize=13.sp)
            Text(status,color=Color.LightGray,fontSize=12.sp,modifier=Modifier.padding(top=3.dp))
            Spacer(Modifier.height(9.dp))
            Text("دسته‌بندی قابلیت‌ها",color=Color.White,fontWeight=FontWeight.Bold,fontSize=15.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                categories.forEach{cat->FilterChip(selected=category==cat,onClick={category=cat},label={Text(cat,fontSize=11.sp)})}
            }
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=7.dp)){
                items(visible,key={it.name}){item->
                    Card(Modifier.fillMaxWidth().clickable{onSelect(item)},colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(15.dp)){
                        Column(Modifier.padding(13.dp)){
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                                Text(item.name,color=Mint,fontWeight=FontWeight.Bold,fontSize=14.sp)
                                Text(if(item.available==true)"قابلیت داخلی" else "ماژول/درایور لازم",color=Orange,fontSize=10.sp)
                            }
                            Text(item.description,color=Color.LightGray,fontSize=11.sp,modifier=Modifier.padding(top=5.dp))
                            Text("نیازمندی: "+item.requirement,color=Color(0xFFB9C7C2),fontSize=10.sp,modifier=Modifier.padding(top=5.dp))
                        }
                    }
                }
            }
            TextButton(onClick=onDocs,modifier=Modifier.fillMaxWidth()){Text("مستندات رسمی Flipper Zero",color=Mint)}
        }
    }
    if(showAbout) AlertDialog(onDismissRequest={showAbout=false},title={Text("درباره توسعه‌دهنده",color=Mint)},text={Column{Text("Kasra Yarahmadi");Text("ترنج رایانه اسپادانا");Text("torangrayaneh@gmail.com");Text("09202209190")}},confirmButton={TextButton(onClick={showAbout=false}){Text("بستن")}},containerColor=Panel,titleContentColor=Mint,textContentColor=Color.White)
}
