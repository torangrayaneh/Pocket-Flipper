package com.torangrayaneh.pocketflipper

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun RemoteCodeCompatibilityPanel(
    hardwareConnected: Boolean,
    cc1101Ready: Boolean,
    onCheckHardware: () -> Unit,
    onStartSignalCheck: (String) -> Unit,
    onStopSignalCheck: () -> Unit
) {
    var selectedFrequency by remember { mutableStateOf("433.92") }
    val frequencies = listOf("315.00", "390.00", "433.92", "868.30", "915.00")
    val mint = Color(0xFFB8F36B)
    val panel = Color(0xFF182321)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = panel),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("آزمایش سازگاری ریموت و گیرنده", color = mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                "این آزمایش فقط حضور انرژی رادیویی را در فرکانس انتخابی بررسی می‌کند. نتیجه، کد ریموت یا سازگاری قطعی گیرنده را مشخص نمی‌کند.",
                color = Color.LightGray, fontSize = 11.sp
            )
            Text("۱) ابتدا فرکانس درج‌شده روی ریموت یا دفترچه گیرنده را انتخاب کنید.", color = Color.White, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                frequencies.take(3).forEach { frequency ->
                    if (selectedFrequency == frequency) {
                        Button(onClick = { selectedFrequency = frequency }) { Text(frequency) }
                    } else {
                        OutlinedButton(onClick = { selectedFrequency = frequency }) { Text(frequency) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                frequencies.drop(3).forEach { frequency ->
                    if (selectedFrequency == frequency) {
                        Button(onClick = { selectedFrequency = frequency }) { Text(frequency) }
                    } else {
                        OutlinedButton(onClick = { selectedFrequency = frequency }) { Text(frequency) }
                    }
                }
            }
            Text("۲) وضعیت سخت‌افزار: " + when {
                !hardwareConnected -> "ESP32 متصل نیست"
                cc1101Ready -> "CC1101 آماده دریافت"
                else -> "ESP32 متصل؛ CC1101 هنوز تأیید نشده"
            }, color = if (cc1101Ready) mint else Color(0xFFFFB36B), fontSize = 11.sp)
            OutlinedButton(onClick = onCheckHardware, modifier = Modifier.fillMaxWidth(), enabled = hardwareConnected) {
                Text("بررسی اتصال CC1101")
            }
            Button(
                onClick = { onStartSignalCheck(selectedFrequency) },
                modifier = Modifier.fillMaxWidth(),
                enabled = hardwareConnected && cc1101Ready
            ) { Text("شروع پایش فرکانس $selectedFrequency MHz") }
            OutlinedButton(
                onClick = onStopSignalCheck,
                modifier = Modifier.fillMaxWidth(),
                enabled = hardwareConnected
            ) { Text("توقف پایش") }
            Text(
                "برای یافتن ریموت سازگار، از مشخصات سازنده و روش رسمی Learn/Pair گیرنده استفاده کنید. این برنامه کدهای تصادفی را ارسال نمی‌کند و قفل را با حدس‌زدن کد باز نمی‌کند؛ Rolling Code نیز با اسکن فرکانس قابل شناسایی یا ثبت نیست.",
                color = Color(0xFFFFB36B), fontSize = 11.sp
            )
        }
    }
}
