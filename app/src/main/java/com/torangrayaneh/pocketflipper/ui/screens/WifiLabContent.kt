package com.torangrayaneh.pocketflipper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.torangrayaneh.pocketflipper.data.WifiNetworkInfo
import com.torangrayaneh.pocketflipper.domain.security.*
import com.torangrayaneh.pocketflipper.ui.components.*
import com.torangrayaneh.pocketflipper.ui.theme.*

@Composable
fun WifiLabContent(
    networks: List<WifiNetworkInfo>,
    onScan: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onPickQrImage: () -> Unit,
    modifier: Modifier = Modifier
) {
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var passwordReport by remember { mutableStateOf<PasswordAssessment?>(null) }
    var selectedNetwork by remember { mutableStateOf<WifiNetworkInfo?>(null) }
    var networkReport by remember { mutableStateOf<WifiAuditReport?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onScan,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF0A1208)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("اسکن شبکه‌ها", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = onOpenWifiSettings,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Orange)
            ) {
                Text("تنظیمات وای‌فای", fontSize = 13.sp)
            }
        }

        OutlinedButton(
            onClick = onPickQrImage,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = CategoryWifi)
        ) {
            Text("خواندن QR وای‌فای از گالری", fontSize = 13.sp)
        }

        // Offline password audit
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionTitle("تحلیل آفلاین رمز عبور")
                Text(
                    text = "رمز فقط در حافظه همین گوشی بررسی می‌شود و ذخیره یا ارسال نمی‌گردد.",
                    color = TextTertiary,
                    fontSize = 11.sp
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        passwordReport = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("رمز عبور برای ارزیابی") },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { showPassword = !showPassword }) {
                            Text(if (showPassword) "مخفی" else "نمایش", color = Orange, fontSize = 12.sp)
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Mint,
                        unfocusedBorderColor = TextTertiary.copy(alpha = 0.4f),
                        focusedLabelColor = Mint,
                        cursorColor = Mint
                    ),
                    shape = RoundedCornerShape(12.dp)
                )
                PrimaryButton(
                    text = "ارزیابی قدرت رمز",
                    onClick = {
                        passwordReport = WifiSecurityAudit.assessPassword(password)
                    },
                    enabled = password.isNotBlank()
                )

                passwordReport?.let { report ->
                    PasswordResultCard(report)
                }
            }
        }

        // Networks list
        SectionTitle(
            title = "شبکه‌های پیدا شده",
            trailing = "${networks.size} مورد"
        )

        if (networks.isEmpty()) {
            EmptyState(
                title = "هنوز شبکه‌ای پیدا نشده",
                description = "دکمه «اسکن شبکه‌ها» را بزنید. نتایج به مجوزهای Android و محدودیت سیستم وابسته است."
            )
        } else {
            networks.forEach { net ->
                NetworkCard(
                    network = net,
                    isSelected = selectedNetwork?.bssid == net.bssid,
                    onClick = {
                        selectedNetwork = net
                        // Quick local assessment based on security string
                        val type = when {
                            net.security.contains("WPA3", ignoreCase = true) -> WifiSecurityType.WPA3
                            net.security.contains("WPA2", ignoreCase = true) -> WifiSecurityType.WPA2
                            net.security.contains("WPA", ignoreCase = true) -> WifiSecurityType.WPA
                            net.security.contains("WEP", ignoreCase = true) -> WifiSecurityType.WEP
                            net.security.contains("OPEN", ignoreCase = true) ||
                                    net.security.contains("OPEN", ignoreCase = true) ||
                                    net.security.equals("None", ignoreCase = true) -> WifiSecurityType.OPEN
                            else -> WifiSecurityType.UNKNOWN
                        }
                        networkReport = WifiSecurityAudit.assessNetwork(
                            WifiAuditInput(ssid = net.ssid, security = type)
                        )
                    }
                )
            }
        }

        // Selected network details + audit
        selectedNetwork?.let { net ->
            networkReport?.let { report ->
                NetworkAuditCard(net, report)
            }
        }
    }
}

@Composable
private fun NetworkCard(
    network: WifiNetworkInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) Color(0xFF23434A) else Panel
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = network.ssid.ifBlank { "(بدون نام)" },
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "${network.band} • کانال ${if (network.channel > 0) network.channel else "؟"} • ${network.security}",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Text(
                    text = network.bssid,
                    color = TextTertiary,
                    fontSize = 10.sp
                )
                Text(
                    text = "سیگنال: ${network.rssi} dBm  •  ${network.signalPercent}٪",
                    color = Mint,
                    fontSize = 11.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${network.rssi}",
                    color = Mint,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Text("dBm", color = TextTertiary, fontSize = 10.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("جزئیات ←", color = Orange, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PasswordResultCard(report: PasswordAssessment) {
    val scoreColor = when {
        report.score < 30 -> StatusError
        report.score < 55 -> StatusWarning
        report.score < 80 -> StatusInfo
        else -> StatusSuccess
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B3038)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("امتیاز امنیت", color = TextSecondary, fontSize = 12.sp)
                Text(
                    text = "${report.score} / ۱۰۰",
                    color = scoreColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            Text(
                text = "وضعیت: ${report.estimatedStrength}",
                color = scoreColor,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            )
            report.recommendations.forEach { tip ->
                Text("• $tip", color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun NetworkAuditCard(network: WifiNetworkInfo, report: WifiAuditReport) {
    val riskColor = when (report.overallRisk) {
        FindingSeverity.CRITICAL, FindingSeverity.HIGH -> StatusError
        FindingSeverity.MEDIUM -> StatusWarning
        FindingSeverity.LOW -> StatusInfo
        FindingSeverity.INFO -> StatusSuccess
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = PanelElevated),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionTitle("ارزیابی محلی شبکه: ${network.ssid}")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("امتیاز کلی", color = TextSecondary, fontSize = 12.sp)
                Text(
                    text = "${report.score} / ۱۰۰",
                    color = riskColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
            report.findings.forEach { finding ->
                val sevColor = when (finding.severity) {
                    FindingSeverity.CRITICAL, FindingSeverity.HIGH -> StatusError
                    FindingSeverity.MEDIUM -> StatusWarning
                    else -> StatusInfo
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(finding.title, color = sevColor, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                    Text(finding.evidence, color = TextSecondary, fontSize = 11.sp)
                    Text("راهکار: ${finding.remediation}", color = TextTertiary, fontSize = 11.sp)
                }
                Divider(color = TextTertiary.copy(alpha = 0.15f))
            }
            Text(
                text = "این ارزیابی فقط محلی و تقریبی است. هیچ تلاشی برای ورود یا حدس رمز روی روتر انجام نمی‌شود.",
                color = TextTertiary,
                fontSize = 10.sp
            )
        }
    }
}
