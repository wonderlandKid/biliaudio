package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
fun BiliActionMenuItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = if (destructive) {
        val error = MaterialTheme.colorScheme.error
        MenuDefaults.itemColors(textColor = error, leadingIconColor = error)
    } else MenuDefaults.itemColors()
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        enabled = enabled,
        colors = colors,
        onClick = onClick,
    )
}

@Composable
fun LoudnessMenuItem(enabled: Boolean = true, onClick: () -> Unit) {
    BiliActionMenuItem("响度归一化", Icons.Rounded.GraphicEq, enabled = enabled, onClick = onClick)
}
