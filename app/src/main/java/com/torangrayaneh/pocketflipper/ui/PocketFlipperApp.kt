package com.torangrayaneh.pocketflipper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.torangrayaneh.pocketflipper.data.ToolItem
import com.torangrayaneh.pocketflipper.ui.screens.HomeScreen
import com.torangrayaneh.pocketflipper.ui.screens.ToolDetailScreen
import com.torangrayaneh.pocketflipper.ui.theme.PocketFlipperTheme

/**
 * Root composable of the improved Pocket Flipper app.
 * Handles simple navigation between Home and Tool Detail.
 */
@Composable
fun PocketFlipperApp(
    connectionStatus: String,
    onToolAction: (ToolItem) -> Unit,
    statusMessage: String,
    toolContent: @Composable (ToolItem) -> Unit = {}
) {
    var selectedTool by remember { mutableStateOf<ToolItem?>(null) }

    BackHandler(enabled = selectedTool != null) {
        selectedTool = null
    }

    PocketFlipperTheme {
        if (selectedTool == null) {
            HomeScreen(
                onToolSelected = { tool ->
                    selectedTool = tool
                    onToolAction(tool)
                },
                connectionStatus = connectionStatus
            )
        } else {
            ToolDetailScreen(
                tool = selectedTool!!,
                statusMessage = statusMessage,
                onBack = { selectedTool = null }
            ) {
                toolContent(selectedTool!!)
            }
        }
    }
}
