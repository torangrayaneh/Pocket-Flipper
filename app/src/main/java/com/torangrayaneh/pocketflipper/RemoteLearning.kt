package com.torangrayaneh.pocketflipper

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

private val RemoteMint = Color(0xFFB8F36B)
private val RemotePanel = Color(0xFF182321)
private val RemoteOrange = Color(0xFFFFA34A)

@Composable
fun RemoteLearningScreen(
    hardwareConnected: Boolean,
    cc1101Ready: Boolean,
    connectionStatus: String,
    onCheckHardware: () -> Unit,
    onStartSignalCheck: (String) -> Unit,
    onStopSignalCheck: () -> Unit,
    onFindHardware: () -> Unit,
    devices: List<Pair<String, String>>,
    onConnectHardware: (String) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("remote_profiles", Context.MODE_PRIVATE) }
    var selectedType by remember { mutableStateOf("کرکره فروشگاه") }
    var frequency by remember { mutableStateOf("433.92 MHz") }
    var remoteName by remember { mutableStateOf("سداد صنعت SV02") }
    var brandModel by remember { mutableStateOf("Sadad Sanat SV02") }
    var step by remember { mutableStateOf(0) }
    val selectedButton = "دکمه بالا سمت چپ (کانال ۱)"
    var signalStarted by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("برای شروع، نوع سامانه را انتخاب کنید.") }
    var savedCount by remember { mutableStateOf(runCatching { JSONArray(prefs.getString("profiles", "[]") ?: "[]").length() }.getOrDefault(0)) }
    val types = listOf("کرکره فروشگاه", "درب پارکینگ", "درب خانه", "ریموت خودرو")
    val steps = listOf("انتخاب سامانه", "اتصال سخت‌افزار", "بررسی سیگنال", "ثبت ریموت جدید", "ذخیره و آزمایش")
    val receiverSteps = listOf(
        "مدل دقیق گیرنده یا برد موتور را از روی برچسب پیدا کنید و دفترچه همان مدل را باز کنید.",
        "پیش از فشردن دکمه Learn، دستورالعمل سازنده را بخوانید؛ نگه‌داشتن طولانی بعضی دکمه‌ها ممکن است حافظه همه ریموت‌ها را پاک کند.",
        "اگر دفترچه تأیید می‌کند، گیرنده را طبق روش رسمی وارد حالت Learn/Pair کنید. چراغ یا نشانگر گیرنده باید مطابق دفترچه تغییر کند.",
        "دکمه ریموت جدیدِ مجاز را طبق زمان‌بندی سازنده فشار دهید. برنامه کد امنیتی را ضبط یا بازپخش نمی‌کند؛ ثبت توسط خود گیرنده انجام می‌شود.",
        "پس از تأیید گیرنده، محدوده عملکرد، توقف اضطراری، لبه ایمنی و حسگر مانع را آزمایش کنید."
    )

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = RemotePanel), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text("دستیار راه‌اندازی و ثبت ریموت", color = RemoteMint, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("پروفایل آماده: سداد صنعت SV02 • $selectedButton", color = RemoteOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text("مراحل را به ترتیب انجام دهید. این بخش برای ثبت ریموت مجاز در گیرنده و بررسی سازگاری سخت‌افزار است؛ کپی کدهای امنیتی یا Rolling Code انجام نمی‌شود.", color = Color.LightGray, fontSize = 11.sp, lineHeight = 17.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                steps.forEachIndexed { index, title ->
                    Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = if (step == index) Color(0xFF31523B) else Color(0xFF26312E)), shape = RoundedCornerShape(9.dp)) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${index + 1}", color = if (step == index) RemoteMint else Color.Gray, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(title, color = Color.White, fontSize = 8.sp, textAlign = TextAlign.Center, lineHeight = 10.sp)
                        }
                    }
                }
            }

            when (step) {
                0 -> {
                    Text("۱. نوع سامانه", color = RemoteMint, fontWeight = FontWeight.Bold)
                    types.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { type ->
                                FilterChip(selected = selectedType == type, onClick = { selectedType = type }, label = { Text(type, fontSize = 10.sp) }, modifier = Modifier.weight(1f))
                            }
                            if (row.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        }
                    }
                    OutlinedTextField(value = remoteName, onValueChange = { remoteName = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("نام دلخواه ریموت") }, placeholder = { Text("مثلاً کرکره ورودی فروشگاه") })
                    OutlinedTextField(value = brandModel, onValueChange = { brandModel = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("برند و مدل گیرنده (در صورت اطلاع)") }, placeholder = { Text("نام روی برد یا دفترچه") })
                    Button(onClick = { if (remoteName.isBlank()) message = "برای ادامه یک نام برای این ریموت وارد کنید." else { step = 1; message = "نوع سامانه انتخاب شد؛ سخت‌افزار را متصل کنید." } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("ادامه") }
                }
                1 -> {
                    Text("۲. اتصال سخت‌افزار", color = RemoteMint, fontWeight = FontWeight.Bold)
                    StatusLine("ESP32-S3", if (hardwareConnected) "اتصال BLE و سرویس فرمان تأیید شد" else "متصل نیست؛ برد را روشن و BLE را فعال کنید", hardwareConnected)
                    StatusLine("CC1101", if (cc1101Ready) "ماژول از طریق فرمان تشخیصی پاسخ داده است" else "هنوز پاسخ سخت‌افزاری تأیید نشده", cc1101Ready)
                    Text("سخت‌افزار لازم: ESP32-S3 + ماژول CC1101 + آنتن مناسب + اتصال BLE یا USB سازگار. CC1101 را فقط با ۳٫۳ ولت تغذیه کنید؛ پایه‌ها و سیم‌کشی را با نقشه همان برد تطبیق دهید.", color = Color.LightGray, fontSize = 11.sp, lineHeight = 17.sp)
                    Text("سیم‌کشی پیش‌فرض firmware: SCK=18، MISO=19، MOSI=23، CS=5، GDO0=4، GDO2=2، به‌علاوه 3V3 و GND. پین‌های برد خود را قبل از اتصال بررسی کنید.", color = RemoteOrange, fontSize = 10.sp, lineHeight = 16.sp)
                    Button(onClick = onFindHardware, modifier = Modifier.fillMaxWidth()) { Text("جست‌وجوی ESP32 از طریق BLE") }
                    if (!hardwareConnected && devices.isNotEmpty()) {
                        Text("دستگاه‌های پیدا شده", color = RemoteMint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        devices.forEach { device ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(device.first, color = Color.White, fontSize = 11.sp)
                                    Text(device.second, color = Color.Gray, fontSize = 9.sp)
                                }
                                OutlinedButton(onClick = { onConnectHardware(device.second) }) { Text("اتصال", fontSize = 10.sp) }
                            }
                        }
                    }
                    OutlinedButton(onClick = onCheckHardware, enabled = hardwareConnected, modifier = Modifier.fillMaxWidth()) { Text("آزمایش واقعی ماژول CC1101") }
                    Text(connectionStatus, color = if (cc1101Ready) RemoteMint else Color.LightGray, fontSize = 10.sp, lineHeight = 15.sp)
                    Button(onClick = { if (cc1101Ready) { step = 2; message = "برد و ماژول بررسی شدند." } else message = "ابتدا ESP32 را متصل و آزمایش CC1101 را اجرا کنید." }, modifier = Modifier.fillMaxWidth()) { Text("ادامه پس از تأیید سخت‌افزار") }
                }
                2 -> {
                    Text("۳. بررسی سیگنال و فرکانس", color = RemoteMint, fontWeight = FontWeight.Bold)
                    Text("ریموت SV02 — فقط دکمه بالا سمت چپ را یک‌بار فشار دهید. مولتی‌فرکانس بودن تا زمان مشاهده سیگنال روی باند مشخص، تأییدشده محسوب نمی‌شود.", color = RemoteOrange, fontSize = 11.sp, lineHeight = 17.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("315 MHz", "433.92 MHz", "868.3 MHz").forEach { f ->
                            FilterChip(selected = frequency == f, onClick = { frequency = f }, label = { Text(f, fontSize = 9.sp) }, modifier = Modifier.weight(1f))
                        }
                    }
                    Text("فرکانس را از برچسب ریموت یا دفترچه گیرنده انتخاب کنید؛ حدس زدن فرکانس کافی نیست. این آزمون فقط حضور حامل رادیویی و قدرت نسبی سیگنال را بررسی می‌کند و داده یا کد ریموت را ذخیره نمی‌کند.", color = Color.LightGray, fontSize = 11.sp, lineHeight = 17.sp)
                    Button(onClick = { onStartSignalCheck(frequency.substringBefore(" ")); signalStarted = true; message = "پایش دریافت آغاز شد؛ یک بار دکمه ریموت خودتان را در نزدیکی گیرنده فشار دهید." }, enabled = hardwareConnected && cc1101Ready, modifier = Modifier.fillMaxWidth()) { Text("شروع پایش حضور سیگنال") }
                    OutlinedButton(onClick = { onStopSignalCheck(); signalStarted = false; message = "پایش متوقف شد." }, enabled = signalStarted, modifier = Modifier.fillMaxWidth()) { Text("توقف پایش") }
                    Text(connectionStatus, color = RemoteMint, fontSize = 10.sp, lineHeight = 15.sp)
                    Button(onClick = { step = 3; message = "برای ثبت ریموت جدید از روش رسمی گیرنده استفاده کنید." }, modifier = Modifier.fillMaxWidth()) { Text("ادامه به راهنمای ثبت ریموت") }
                }
                3 -> {
                    Text("۴. ثبت ریموت جدید در گیرنده", color = RemoteMint, fontWeight = FontWeight.Bold)
                    Text("این روش، ریموت جدید را با اجازه مالک در حافظه گیرنده ثبت می‌کند؛ انتقال یا بازپخش کد از ریموت قبلی انجام نمی‌شود.", color = RemoteOrange, fontSize = 11.sp, lineHeight = 17.sp)
                    receiverSteps.forEachIndexed { index, text ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Text("${index + 1}.", color = RemoteMint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(text, color = Color.LightGray, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
                        }
                    }
                    Text("نکته: ترتیب و مدت فشردن دکمه‌ها بین سازندگان متفاوت است. اگر مدل گیرنده مشخص نیست، قبل از فشردن Learn آن را شناسایی کنید.", color = RemoteOrange, fontSize = 10.sp)
                    Button(onClick = { step = 4; message = "پس از ثبت موفق در گیرنده، مشخصات را ذخیره کنید." }, modifier = Modifier.fillMaxWidth()) { Text("ثبت انجام شد؛ ادامه") }
                }
                else -> {
                    Text("۵. ذخیره و آزمایش", color = RemoteMint, fontWeight = FontWeight.Bold)
                    Text("نام: $remoteName\\nریموت: Sadad Sanat SV02\\nدکمه: $selectedButton\\nنوع: $selectedType\\nمدل گیرنده: ${brandModel.ifBlank { "ثبت نشده" }}\\nفرکانس انتخابی: $frequency", color = Color.White, fontSize = 12.sp, lineHeight = 19.sp)
                    Text("اکنون عملکرد ریموت جدید را از فاصله امن آزمایش کنید. مسیر حرکت درب را خالی نگه دارید و عملکرد توقف و حسگر مانع را بررسی کنید.", color = Color.LightGray, fontSize = 11.sp, lineHeight = 17.sp)
                    Button(onClick = {
                        val array = runCatching { JSONArray(prefs.getString("profiles", "[]") ?: "[]") }.getOrDefault(JSONArray())
                        array.put(JSONObject().put("name", remoteName.trim()).put("type", selectedType).put("model", brandModel.trim()).put("frequency", frequency).put("remote", "Sadad Sanat SV02").put("button", selectedButton).put("createdAt", System.currentTimeMillis()))
                        prefs.edit().putString("profiles", array.toString()).apply()
                        savedCount = array.length()
                        message = "پروفایل در همین گوشی ذخیره شد. ثبت ریموت در گیرنده باید جداگانه با روش سازنده تأیید شده باشد."
                        step = 0
                    }, modifier = Modifier.fillMaxWidth()) { Text("ذخیره پروفایل ریموت") }
                    Text("پروفایل‌های ذخیره‌شده: $savedCount", color = RemoteMint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            Text(message, color = RemoteOrange, fontSize = 10.sp, lineHeight = 15.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { step = (step - 1).coerceAtLeast(0); message = "به مرحله قبل برگشتید." }, enabled = step > 0, modifier = Modifier.weight(1f)) { Text("مرحله قبل") }
                OutlinedButton(onClick = { step = 0; signalStarted = false; message = "راهنما از ابتدا آماده است." }, modifier = Modifier.weight(1f)) { Text("شروع مجدد") }
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, detail: String, good: Boolean) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (good) Color(0xFF1D3A2A) else Color(0xFF302D25)), shape = RoundedCornerShape(11.dp)) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label + if (good) " • متصل" else " • بررسی نشده", color = if (good) RemoteMint else RemoteOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(detail, color = Color.LightGray, fontSize = 10.sp)
        }
    }
}
