package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

@Composable
fun BiliActionMenuItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    destructive: Boolean = false,
    active: Boolean? = null,
    onClick: () -> Unit,
) {
    val colors = if (destructive) {
        val error = MaterialTheme.colorScheme.error
        MenuDefaults.itemColors(textColor = error, leadingIconColor = error)
    } else MenuDefaults.itemColors(leadingIconColor = MaterialTheme.colorScheme.primary)
    DropdownMenuItem(
        text = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        modifier = if (active == null) Modifier else Modifier.semantics { selected = active },
        trailingIcon = if (active == true) {
            { Icon(Icons.Rounded.Check, contentDescription = null) }
        } else null,
        enabled = enabled,
        colors = colors,
        onClick = onClick,
    )
}

@Composable
fun LoudnessMenuItem(enabled: Boolean = true, onClick: () -> Unit) {
    BiliActionMenuItem("响度归一化", Icons.Rounded.GraphicEq, enabled = enabled, onClick = onClick)
}
