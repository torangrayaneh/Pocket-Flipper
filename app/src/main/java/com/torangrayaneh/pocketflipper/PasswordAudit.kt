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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class PasswordAuditResult(
    val score: Int,
    val grade: String,
    val findings: List<String>
)

/**
 * Local-only password quality check. The password stays in memory in this screen,
 * is never transmitted, saved, logged, or added to exported reports.
 * This does not attempt authentication against a Wi-Fi router.
 */
@Composable
internal fun PasswordAuditCard() {
    var password by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<PasswordAuditResult?>(null) }
    val panel = Color(0xFF17272D)
    val mint = Color(0xFF75E0C1)
    val orange = Color(0xFFFFB45C)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = panel),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("آزمایشگاه بررسی قدرت رمز Wi-Fi", color = mint, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "رمز را فقط به‌صورت محلی بررسی می‌کنیم؛ هیچ اتصالی به روتر برقرار نمی‌شود و رمز ذخیره یا در گزارش صادر نمی‌شود.",
                color = Color.LightGray, fontSize = 10.sp
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; result = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("رمز عبور موردنظر برای بررسی") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation()
            )
            Button(
                onClick = { result = auditPasswordLocally(password) },
                enabled = password.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("تحلیل آفلاین رمز") }

            result?.let { audit ->
                Text("امتیاز: ${audit.score}/100 — ${audit.grade}", color = if (audit.score >= 75) mint else orange, fontWeight = FontWeight.Bold)
                audit.findings.forEach { Text("• $it", color = Color.LightGray, fontSize = 11.sp) }
                Text(
                    "این نتیجه فقط کیفیت رمز را تخمین می‌زند؛ تأیید نمی‌کند که رمز، رمز صحیح شبکه است.",
                    color = orange, fontSize = 10.sp
                )
            }
        }
    }
}

private fun auditPasswordLocally(raw: String): PasswordAuditResult {
    val p = raw
    val lower = p.lowercase()
    val common = setOf(
        "password", "password123", "12345678", "123456789", "1234567890",
        "qwerty123", "qwertyui", "admin123", "administrator", "letmein",
        "welcome123", "iloveyou", "00000000", "11111111", "87654321",
        "abc12345", "changeme", "wifi12345"
    )
    val findings = mutableListOf<String>()
    var score = 0

    if (p.length >= 16) score += 30
    else if (p.length >= 12) score += 24
    else if (p.length >= 8) score += 14
    else findings += "طول رمز کمتر از ۸ نویسه است؛ برای WPA2/WPA3 حداقل ۸ نویسه لازم است."

    val hasLower = p.any { it.isLowerCase() }
    val hasUpper = p.any { it.isUpperCase() }
    val hasDigit = p.any { it.isDigit() }
    val hasSymbol = p.any { !it.isLetterOrDigit() }
    if (hasLower) score += 10
    if (hasUpper) score += 10
    if (hasDigit) score += 10
    if (hasSymbol) score += 15
    if (listOf(hasLower, hasUpper, hasDigit, hasSymbol).count { it } >= 3) {
        findings += "ترکیب چند نوع نویسه مناسب است."
    } else {
        findings += "از ترکیب حروف بزرگ و کوچک، عدد و نماد استفاده کنید."
    }

    if (lower in common) {
        score = 0
        findings += "این رمز در فهرست نمونه رمزهای بسیار رایج قرار دارد؛ فوراً آن را تغییر دهید."
    }
    if (Regex("(.)\\1{3,}").containsMatchIn(p)) {
        score -= 15
        findings += "تکرار یک نویسه پشت سر هم، حدس‌زدن رمز را آسان‌تر می‌کند."
    }
    if (Regex("0123|1234|2345|3456|4567|5678|6789|9876|8765|7654|abcd|qwer", RegexOption.IGNORE_CASE).containsMatchIn(p)) {
        score -= 15
        findings += "الگوی ترتیبی یا صفحه‌کلیدی شناسایی شد."
    }
    if (p.length >= 12 && !lower.contains("password") && lower !in common) {
        score += 10
    }
    if (findings.isEmpty()) findings += "نشانه آشکار ضعف در قواعد پایه پیدا نشد."
    score = score.coerceIn(0, 100)
    val grade = when {
        score >= 80 -> "قوی"
        score >= 60 -> "متوسط"
        score >= 35 -> "ضعیف"
        else -> "بسیار ضعیف"
    }
    return PasswordAuditResult(score, grade, findings.distinct())
}
