package com.torangrayaneh.pocketflipper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PocketFlipperApp() }
    }
}

private val Ink = Color(0xFF101414)
private val Panel = Color(0xFF1B2422)
private val Mint = Color(0xFFB8F36B)

@Composable
fun PocketFlipperApp() {
    val modules = listOf("NFC" to "خواندن تگ‌های سازگار", "Bluetooth" to "ابزارهای BLE", "Infrared" to "با ماژول مادون‌قرمز", "Sub-GHz" to "نیازمند ماژول خارجی", "RFID 125 kHz" to "نیازمند سخت‌افزار", "GPIO / UART" to "اتصال از طریق ماژول")
    MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Ink, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Ink).padding(20.dp)) {
            Text("POCKET FLIPPER", color = Mint, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(10.dp))
            Text("مرکز کنترل", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("ابزارهای گوشی و ماژول‌های جانبی", color = Color.LightGray, fontSize = 14.sp)
            Spacer(Modifier.height(20.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text("وضعیت دستگاه", color = Mint, fontWeight = FontWeight.Bold)
                    Text("آماده بررسی قابلیت‌ها", color = Color.White, modifier = Modifier.padding(top = 8.dp))
                    Text("قابلیت‌ها بر اساس سخت‌افزار واقعی گوشی و ماژول متصل فعال می‌شوند.", color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("ابزارها", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(columns = GridCells.Fixed(2), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(modules) { (name, detail) ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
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
