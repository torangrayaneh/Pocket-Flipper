package com.torangrayaneh.pocketflipper.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.torangrayaneh.pocketflipper.data.BleDeviceInfo
import com.torangrayaneh.pocketflipper.ui.components.*
import com.torangrayaneh.pocketflipper.ui.theme.*

@Composable
fun BluetoothLabContent(
    devices: List<BleDeviceInfo>,
    isScanning: Boolean,
    onScan: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onConnect: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selected by remember { mutableStateOf<BleDeviceInfo?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onScan,
                enabled = !isScanning,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CategoryBluetooth,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (isScanning) "در حال اسکن..." else "اسکن BLE",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
            OutlinedButton(
                onClick = onOpenBluetoothSettings,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Orange)
            ) {
                Text("تنظیمات بلوتوث", fontSize = 13.sp)
            }
        }

        SectionTitle(
            title = "دستگاه‌های پیدا شده",
            trailing = "${devices.size} مورد"
        )

        if (devices.isEmpty()) {
            EmptyState(
                title = if (isScanning) "در حال جست‌وجو..." else "هنوز دستگاهی پیدا نشده",
                description = "دکمه اسکن را بزنید. نتایج به مجوزهای Android و روشن بودن بلوتوث وابسته است."
            )
        } else {
            devices.forEach { device ->
                BleDeviceCard(
                    device = device,
                    isSelected = selected?.address == device.address,
                    onClick = { selected = device }
                )
            }
        }

        selected?.let { device ->
            Card(
                colors = CardDefaults.cardColors(containerColor = PanelElevated),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SectionTitle("جزئیات دستگاه")
                    InfoRow("نام", device.name)
                    InfoRow("آدرس", device.address)
                    InfoRow("قدرت سیگنال", "${device.rssi} dBm")
                    InfoRow("قابل اتصال", if (device.connectable) "بله" else "خیر / نامشخص")

                    if (device.connectable) {
                        Spacer(modifier = Modifier.height(4.dp))
                        PrimaryButton(
                            text = "تلاش برای اتصال GATT",
                            onClick = { onConnect(device.address) }
                        )
                    }
                }
            }
        }

        GuideCard(
            title = "نکات اسکن BLE",
            steps = listOf(
                "برای اسکن در اندروید ۱۲ و بالاتر، مجوزهای BLUETOOTH_SCAN و BLUETOOTH_CONNECT لازم است.",
                "بعضی دستگاه‌ها نام خود را مخفی می‌کنند و فقط با آدرس MAC دیده می‌شوند.",
                "اتصال GATT فقط روی دستگاه‌هایی که سرویس مناسب دارند موفق می‌شود.",
                "این بخش صرفاً برای آزمایش و عیب‌یابی تجهیزات شخصی است."
            )
        )
    }
}

@Composable
private fun BleDeviceCard(
    device: BleDeviceInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val signalColor = when {
        device.rssi >= -60 -> StatusSuccess
        device.rssi >= -75 -> StatusWarning
        else -> StatusError
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) Color(0xFF1E2A4A) else Panel
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = device.name.ifBlank { "بدون نام" },
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(device.address, color = TextTertiary, fontSize = 11.sp)
                Text(
                    text = if (device.connectable) "قابل اتصال" else "وضعیت اتصال نامشخص",
                    color = if (device.connectable) Mint else TextTertiary,
                    fontSize = 11.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${device.rssi}",
                    color = signalColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Text("dBm", color = TextTertiary, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextTertiary, fontSize = 12.sp)
        Text(value, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
