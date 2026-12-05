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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

private val RemoteMint = Color(0xFFB8F36B)
private val RemotePanel = Color(0xFF182321)

/**
 * Beginner-friendly remote setup.
 *
 * This screen intentionally stores a local device profile only. It does not claim
 * to capture, clone, replay, or provision rolling-code credentials. RF reception
 * must be implemented and verified on the ESP32-S3 + CC1101 before a true
 * one-press signal-learning action can be exposed.
 */
@Composable
fun RemoteLearningScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("remote_profiles", android.content.Context.MODE_PRIVATE) }
    var selectedType by remember { mutableStateOf("کرکره فروشگاه") }
    var remoteName by remember { mutableStateOf("") }
    var savedCount by remember { mutableStateOf(prefs.getString("profiles", "[]")?.let { runCatching { JSONArray(it).length() }.getOrDefault(0) } ?: 0) }
    var message by remember { mutableStateOf("ابتدا نوع ریموت را انتخاب و یک نام ساده وارد کنید.") }
    val types = listOf("کرکره فروشگاه", "خودرو", "درب خانه")

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = RemotePanel),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("مدیریت ساده ریموت‌ها", color = RemoteMint, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("هر ریموت را با نام خودش نگه دارید تا بعداً سریع پیدایش کنید.", color = Color.LightGray, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                types.forEach { type ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = type },
                        label = { Text(type, fontSize = 11.sp) }
                    )
                }
            }
            OutlinedTextField(
                value = remoteName,
                onValueChange = { remoteName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("نام دلخواه ریموت") },
                placeholder = { Text("مثلاً درب پارکینگ خانه") }
            )
            Button(
                onClick = {
                    val name = remoteName.trim()
                    if (name.isBlank()) {
                        message = "لطفاً ابتدا برای ریموت یک نام وارد کنید."
                    } else {
                        val array = runCatching { JSONArray(prefs.getString("profiles", "[]") ?: "[]") }.getOrDefault(JSONArray())
                        array.put(JSONObject().put("name", name).put("type", selectedType).put("createdAt", System.currentTimeMillis()))
                        prefs.edit().putString("profiles", array.toString()).apply()
                        savedCount = array.length()
                        remoteName = ""
                        message = "پروفایل «$name» روی همین گوشی ذخیره شد. هنوز هیچ سیگنال رادیویی یا کد ریموتی خوانده نشده است."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("ذخیره پروفایل ریموت") }
            Text(message, color = Color(0xFFFFB66D), fontSize = 11.sp)
            Text("پروفایل‌های ذخیره‌شده: $savedCount", color = RemoteMint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(
                "برای خواندن واقعی سیگنال با یک بار فشار دکمه، برد ESP32-S3 و ماژول CC1101 باید متصل باشند و دریافت رادیویی آن‌ها با موفقیت پیاده‌سازی و آزمایش شود. نسخه فعلی firmware فقط اتصال BLE/USB را آزمایش می‌کند؛ بنابراین این صفحه فعلاً اطلاعات شناسایی ریموت را ذخیره می‌کند، نه کد آن را.",
                color = Color.LightGray,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )
            Text(
                "کدهای متغیر خودرو و درب‌های امن با ذخیره یک ارسال قابل جایگزینی نیستند؛ افزودن ریموت باید از مسیر رسمی ثبت در گیرنده یا خودرو انجام شود.",
                color = Color(0xFFFFB66D),
                fontSize = 11.sp,
                lineHeight = 17.sp
            )
        }
    }
}
