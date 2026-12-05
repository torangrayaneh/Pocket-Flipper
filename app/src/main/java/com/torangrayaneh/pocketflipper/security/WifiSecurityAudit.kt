package com.torangrayaneh.pocketflipper.security

enum class WifiSecurityType { OPEN, WEP, WPA, WPA2, WPA3, UNKNOWN }
enum class FindingSeverity { INFO, LOW, MEDIUM, HIGH, CRITICAL }

data class WifiAuditInput(
    val ssid: String,
    val security: WifiSecurityType,
    val wpsEnabled: Boolean? = null,
    val pmfRequired: Boolean? = null,
    val guestIsolationEnabled: Boolean? = null,
    val firmwareKnownCurrent: Boolean? = null
)
data class WifiFinding(
    val id: String, val title: String, val severity: FindingSeverity,
    val evidence: String, val remediation: String
)
data class WifiAuditReport(
    val ssid: String, val score: Int, val findings: List<WifiFinding>,
    val assessedAtEpochMs: Long
) {
    val overallRisk: FindingSeverity
        get() = findings.maxByOrNull { it.severity.ordinal }?.severity ?: FindingSeverity.INFO
}
data class PasswordAssessment(val score: Int, val estimatedStrength: String, val recommendations: List<String>)

/**
 * Local-only Wi-Fi assessment. No authentication attempts, deauthentication,
 * packet injection, password guessing against an AP, or password persistence.
 */
object WifiSecurityAudit {
    fun assessNetwork(input: WifiAuditInput, nowEpochMs: Long = System.currentTimeMillis()): WifiAuditReport {
        val findings = mutableListOf<WifiFinding>()
        fun add(id: String, title: String, severity: FindingSeverity, evidence: String, fix: String) {
            findings += WifiFinding(id, title, severity, evidence, fix)
        }
        when (input.security) {
            WifiSecurityType.OPEN -> add("WIFI-OPEN", "شبکه بدون رمزنگاری", FindingSeverity.CRITICAL,
                "شبکه به‌صورت باز گزارش شده است.", "WPA3-Personal یا WPA2-AES را فعال کنید.")
            WifiSecurityType.WEP -> add("WIFI-WEP", "استفاده از WEP", FindingSeverity.CRITICAL,
                "WEP روش قدیمی و ناامن است.", "WEP را حذف و WPA3 یا WPA2-AES را فعال کنید.")
            WifiSecurityType.WPA -> add("WIFI-WPA", "پروتکل قدیمی WPA", FindingSeverity.HIGH,
                "نسل قدیمی WPA شناسایی شده است.", "به WPA3 یا WPA2-AES ارتقا دهید و TKIP را خاموش کنید.")
            WifiSecurityType.WPA2 -> add("WIFI-WPA2", "شبکه WPA2", FindingSeverity.INFO,
                "WPA2 شناسایی شده؛ نوع رمز و تنظیمات تکمیلی باید در روتر بررسی شوند.", "از AES/CCMP و رمز طولانی و منحصربه‌فرد استفاده کنید.")
            WifiSecurityType.WPA3 -> add("WIFI-WPA3", "شبکه WPA3", FindingSeverity.INFO,
                "WPA3 شناسایی شده است.", "به‌روزرسانی firmware و رمز منحصربه‌فرد را حفظ کنید.")
            WifiSecurityType.UNKNOWN -> add("WIFI-UNKNOWN", "نوع امنیت نامشخص", FindingSeverity.MEDIUM,
                "اطلاعات اسکن برای تشخیص کافی نیست.", "نوع امنیت و رمزنگاری را در پنل روتر بررسی کنید.")
        }
        when (input.wpsEnabled) {
            true -> add("WIFI-WPS", "WPS فعال است", FindingSeverity.HIGH, "WPS فعال گزارش شده است.", "در صورت عدم نیاز WPS را در پنل روتر خاموش کنید.")
            null -> add("WIFI-WPS-UNKNOWN", "وضعیت WPS نامشخص", FindingSeverity.LOW, "Android معمولاً وضعیت WPS را قطعی نشان نمی‌دهد.", "وضعیت WPS را مستقیماً در پنل روتر بررسی کنید.")
            false -> add("WIFI-WPS-OFF", "WPS غیرفعال است", FindingSeverity.INFO, "WPS غیرفعال گزارش شده است.", "این تنظیم را حفظ کنید.")
        }
        when (input.pmfRequired) {
            false -> add("WIFI-PMF", "PMF اجباری نیست", FindingSeverity.MEDIUM, "802.11w/PMF اجباری نیست.", "در صورت پشتیبانی کلاینت‌ها، PMF را Required کنید.")
            null -> add("WIFI-PMF-UNKNOWN", "وضعیت PMF نامشخص", FindingSeverity.LOW, "از اسکن عمومی قابل تأیید نیست.", "تنظیم PMF را در پنل روتر بررسی کنید.")
            true -> add("WIFI-PMF-ON", "PMF اجباری است", FindingSeverity.INFO, "PMF اجباری گزارش شده است.", "سازگاری کلاینت‌های مجاز را حفظ و بررسی کنید.")
        }
        when (input.guestIsolationEnabled) {
            false -> add("WIFI-GUEST-ISOLATION", "جداسازی مهمان خاموش است", FindingSeverity.MEDIUM, "شبکه مهمان بدون جداسازی گزارش شده است.", "Client Isolation را فعال و دسترسی مهمان به LAN را محدود کنید.")
            null -> add("WIFI-GUEST-UNKNOWN", "جداسازی مهمان بررسی نشده", FindingSeverity.LOW, "اسکن بی‌سیم این کنترل را اثبات نمی‌کند.", "تنظیمات روتر و ارتباط دو دستگاه آزمایشی خود را بررسی کنید.")
            true -> add("WIFI-GUEST-ISOLATION-ON", "جداسازی مهمان فعال است", FindingSeverity.INFO, "جداسازی مهمان فعال گزارش شده است.", "پس از تغییر تنظیمات دوباره بررسی کنید.")
        }
        when (input.firmwareKnownCurrent) {
            false -> add("WIFI-FIRMWARE-OLD", "firmware به‌روز نیست", FindingSeverity.HIGH, "نسخه قدیمی گزارش شده است.", "فقط firmware رسمی سازنده را نصب کنید.")
            null -> add("WIFI-FIRMWARE-UNKNOWN", "نسخه firmware بررسی نشده", FindingSeverity.LOW, "نسخه از اسکن Wi-Fi قابل تشخیص نیست.", "نسخه روتر را با آخرین نسخه رسمی سازنده مقایسه کنید.")
            true -> add("WIFI-FIRMWARE-CURRENT", "firmware به‌روز است", FindingSeverity.INFO, "به‌روزبودن تأیید شده است.", "اعلان‌های امنیتی سازنده را دنبال کنید.")
        }
        val deduction = findings.fold(0) { total, finding ->
            total + when (finding.severity) {
                FindingSeverity.CRITICAL -> 35
                FindingSeverity.HIGH -> 20
                FindingSeverity.MEDIUM -> 10
                FindingSeverity.LOW -> 4
                FindingSeverity.INFO -> 0
            }
        }
        return WifiAuditReport(input.ssid, (100 - deduction).coerceIn(0, 100), findings, nowEpochMs)
    }

    /** Local heuristic only; not a password-cracking or crack-time estimate. */
    fun assessPassword(password: CharSequence): PasswordAssessment {
        val value = password.toString()
        val tips = mutableListOf<String>()
        var score = 0
        if (value.length >= 16) score += 35 else if (value.length >= 12) score += 25 else if (value.length >= 8) score += 15
        if (value.any { it.isLowerCase() }) score += 10
        if (value.any { it.isUpperCase() }) score += 10
        if (value.any { it.isDigit() }) score += 10
        if (value.any { !it.isLetterOrDigit() }) score += 10
        if (value.toSet().size >= 10) score += 15
        val common = setOf("password", "password123", "12345678", "qwerty", "admin", "letmein", "welcome")
        if (value.lowercase() in common) {
            score = minOf(score, 10)
            tips += "از رمزهای رایج و قابل حدس استفاده نکنید."
        }
        if (value.length < 16) tips += "یک عبارت عبور تصادفی حداقل ۱۶ کاراکتری انتخاب کنید."
        if (value.isNotEmpty() && (value.all { it.isDigit() } || value.all { it.isLetter() })) {
            score = minOf(score, 45)
            tips += "از ترکیب طولانی‌تر و متنوع‌تر استفاده کنید."
        }
        if (tips.isEmpty()) tips += "رمز را منحصربه‌فرد نگه دارید و در حساب‌های دیگر تکرار نکنید."
        val bounded = score.coerceIn(0, 100)
        val label = when {
            bounded < 30 -> "ضعیف"
            bounded < 55 -> "متوسط"
            bounded < 80 -> "خوب"
            else -> "قوی"
        }
        return PasswordAssessment(bounded, label, tips)
    }

    fun toCsv(report: WifiAuditReport): String = buildString {
        appendLine("ssid,score,risk,finding_id,title,severity,evidence,remediation")
        report.findings.forEach { finding ->
            val cells = listOf(report.ssid, report.score.toString(), report.overallRisk.name,
                finding.id, finding.title, finding.severity.name, finding.evidence, finding.remediation)
            appendLine(cells.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" })
        }
    }
}
