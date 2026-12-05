package com.torangrayaneh.pocketflipper

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {
    private var nfcAdapter: NfcAdapter? = null
    private var nfcEnabled = false
    private var status by mutableStateOf("برنامه اجرا شد؛ یک ابزار را انتخاب کنید.")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        setContent {
            PocketFlipperApp(
                status = status,
                onNfc = { toggleNfc() },
                onBluetooth = { openBluetoothSettings() },
                onModule = { name -> explainModule(name) }
            )
        }
    }

    private fun toggleNfc() {
        val adapter = nfcAdapter
        if (adapter == null) {
            status = "این گوشی سخت‌افزار NFC ندارد."
            return
        }
        if (!adapter.isEnabled) {
            status = "NFC خاموش است؛ آن را از تنظیمات گوشی روشن کنید."
            startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
            return
        }
        if (nfcEnabled) {
            adapter.disableReaderMode(this)
            nfcEnabled = false
            status = "خواندن NFC متوقف شد."
        } else {
            adapter.enableReaderMode(
                this, this,
                NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                    NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V,
                null
            )
            nfcEnabled = true
            status = "حالت خواندن فعال شد؛ گوشی را به تگ NFC نزدیک کنید."
        }
    }

    override fun onTagDiscovered(tag: Tag) {
        val id = tag.id.joinToString("") { "%02X".format(it) }
        val technologies = tag.techList.joinToString()
        runOnUiThread {
            status = "تگ NFC شناسایی شد\nشناسه: $id\nفناوری: $technologies"
        }
    }

    override fun onPause() {
        if (nfcEnabled) {
            nfcAdapter?.disableReaderMode(this)
            nfcEnabled = false
        }
        super.onPause()
    }

    private fun openBluetoothSettings() {
        status = "صفحه تنظیمات Bluetooth باز می‌شود؛ اتصال دستگاه را از آنجا انجام دهید."
        startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    private fun explainModule(name: String) {
        status = when (name) {
            "Infrared" -> "مادون‌قرمز به فرستنده/گیرنده IR جانبی سازگار نیاز دارد؛ گوشی فقط در صورت داشتن فرستنده IR داخلی می‌تواند ارسال کند."
            "Sub-GHz" -> "برای Sub-GHz به ماژول رادیویی خارجی سازگار نیاز است. این نسخه هنوز درایور آن را ندارد."
            "RFID 125 kHz" -> "NFC گوشی کارت‌خوان 125kHz نیست؛ برای این بخش ماژول RFID خارجی لازم است."
            "GPIO / UART" -> "برای GPIO/UART باید مبدل USB-OTG به UART یا برد جانبی متصل شود؛ پشتیبانی نرم‌افزاری در مرحله بعد اضافه می‌شود."
            else -> "این ابزار در حال آماده‌سازی است."
        }
    }
}

private val Ink = Color(0xFF101414)
private val Panel = Color(0xFF1B2422)
private val Mint = Color(0xFFB8F36B)

@Composable
fun PocketFlipperApp(
    status: String,
    onNfc: () -> Unit,
    onBluetooth: () -> Unit,
    onModule: (String) -> Unit
) {
    val modules = listOf(
        "NFC" to "خواندن تگ‌های سازگار",
        "Bluetooth" to "بازکردن تنظیمات BLE",
        "Infrared" to "نیازمند فرستنده IR",
        "Sub-GHz" to "نیازمند ماژول رادیویی",
        "RFID 125 kHz" to "نیازمند سخت‌افزار جداگانه",
        "GPIO / UART" to "نیازمند USB-OTG و مبدل"
    )
    MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Ink, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Ink).padding(18.dp)) {
            Text("POCKET FLIPPER", color = Mint, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(8.dp))
            Text("مرکز کنترل", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Bold)
            Text("ابزارهای گوشی و ماژول‌های جانبی", color = Color.LightGray, fontSize = 14.sp)
            Spacer(Modifier.height(16.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("وضعیت و پیام ابزار", color = Mint, fontWeight = FontWeight.Bold)
                    Text(status, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 9.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("ابزارها — برای اجرا لمس کنید", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(modules) { (name, detail) ->
                    Card(
                        modifier = Modifier.clickable {
                            when (name) {
                                "NFC" -> onNfc()
                                "Bluetooth" -> onBluetooth()
                                else -> onModule(name)
                            }
                        },
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.padding(14.dp).height(92.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(name, color = Mint, fontWeight = FontWeight.Bold)
                            Text(detail, color = Color.LightGray, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
