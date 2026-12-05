package com.torangrayaneh.pocketflipper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.torangrayaneh.pocketflipper.data.ToolItem
import com.torangrayaneh.pocketflipper.data.ToolStatus
import com.torangrayaneh.pocketflipper.ui.components.*
import com.torangrayaneh.pocketflipper.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolDetailScreen(
    tool: ToolItem,
    statusMessage: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
    ) {
        // Top bar
        Surface(color = Panel) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(onClick = onBack) {
                    Text("→ بازگشت", color = Orange, fontWeight = FontWeight.Medium)
                }
                Text(
                    text = tool.name,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header card
            Card(
                colors = CardDefaults.cardColors(containerColor = Panel),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(tool.category.accent.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tool.icon,
                                color = tool.category.accent,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tool.name,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            StatusBadge(tool.status)
                        }
                    }

                    Text(
                        text = tool.fullDescription,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )

                    Divider(color = TextTertiary.copy(alpha = 0.2f))

                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "نیازمندی:",
                            color = TextTertiary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = tool.requirement,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Dynamic content for the specific tool
            content()

            // Status message
            if (statusMessage.isNotBlank()) {
                StatusCard(message = statusMessage)
            }

            // Default guide based on status
            if (tool.status == ToolStatus.NEEDS_HARDWARE || tool.status == ToolStatus.GUIDE_ONLY) {
                GuideCard(
                    title = "نکات مهم این ابزار",
                    steps = listOf(
                        "این قابلیت نیازمند سخت‌افزار جانبی یا فقط راهنما است.",
                        "قبل از اتصال هر ماژول، ولتاژ و پین‌اوت را با دقت بررسی کنید.",
                        "فقط روی تجهیزات شخصی یا سامانه‌هایی که مجوز تست دارید استفاده کنید.",
                        "برای جزئیات بیشتر به مستندات رسمی Flipper Zero و راهنماهای پروژه مراجعه کنید."
                    )
                )
            }
        }
    }
}
