package com.torangrayaneh.pocketflipper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.torangrayaneh.pocketflipper.data.ToolCategory
import com.torangrayaneh.pocketflipper.data.ToolItem
import com.torangrayaneh.pocketflipper.data.ToolsRepository
import com.torangrayaneh.pocketflipper.ui.components.CategoryHeader
import com.torangrayaneh.pocketflipper.ui.components.ToolCard
import com.torangrayaneh.pocketflipper.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onToolSelected: (ToolItem) -> Unit,
    connectionStatus: String,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf<ToolCategory?>(null) }

    val displayedTools = if (selectedCategory == null) {
        ToolsRepository.allTools
    } else {
        ToolsRepository.byCategory(selectedCategory!!)
    }

    val grouped = displayedTools.groupBy { it.category }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Ink)
    ) {
        // Top bar
        Surface(
            color = Panel,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Pocket Flipper",
                            color = Mint,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Text(
                            text = "مرکز کنترل ابزارهای سخت‌افزاری",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    // Version badge
                    Box(
                        modifier = Modifier
                            .background(Mint.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "v0.9",
                            color = Mint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Status line
                if (connectionStatus.isNotBlank()) {
                    Text(
                        text = connectionStatus,
                        color = TextTertiary,
                        fontSize = 11.sp,
                        maxLines = 2
                    )
                }
            }
        }

        // Category chips
        ScrollableCategoryChips(
            selected = selectedCategory,
            onSelected = { selectedCategory = it }
        )

        // Tools list
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(bottom = 24.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            grouped.forEach { (category, tools) ->
                item {
                    CategoryHeader(
                        title = category.title,
                        accent = category.accent,
                        count = tools.size,
                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                    )
                }

                // 2-column grid for tools in this category
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        tools.chunked(2).forEach { rowTools ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowTools.forEach { tool ->
                                    ToolCard(
                                        tool = tool,
                                        onClick = { onToolSelected(tool) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                // Fill empty space if odd number
                                if (rowTools.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrollableCategoryChips(
    selected: ToolCategory?,
    onSelected: (ToolCategory?) -> Unit
) {
    val categories = listOf(null to "همه") + ToolCategory.values().map { it to it.title }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Ink)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // We use a simple horizontal scroll via Row + horizontalScroll if needed,
        // but for few categories a wrap is fine. Using FlowRow alternative with simple Row.
        categories.forEach { (category, label) ->
            val isSelected = selected == category
            FilterChip(
                selected = isSelected,
                onClick = { onSelected(category) },
                label = {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Mint.copy(alpha = 0.18f),
                    selectedLabelColor = Mint,
                    containerColor = Panel,
                    labelColor = TextSecondary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = if (isSelected) Mint.copy(alpha = 0.5f) else TextTertiary.copy(alpha = 0.3f),
                    selectedBorderColor = Mint.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(10.dp)
            )
        }
    }
}
