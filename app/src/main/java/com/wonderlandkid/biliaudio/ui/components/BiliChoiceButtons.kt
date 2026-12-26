package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.wonderlandkid.biliaudio.ui.theme.Spacing

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BiliChoiceButtons(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    menuSuffix: String = "",
    enabled: Boolean = true,
) {
    ButtonGroup(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(menuState = it) },
    ) {
        labels.forEachIndexed { index, label ->
            customItem(
                buttonGroupContent = {
                    val interaction = remember { MutableInteractionSource() }
                    ToggleButton(
                        checked = selectedIndex == index,
                        enabled = enabled,
                        onCheckedChange = { if (it) onSelect(index) },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        interactionSource = interaction,
                        contentPadding = PaddingValues(horizontal = Spacing.md),
                        modifier = Modifier
                            .animateWidth(interactionSource = interaction, compressionLimit = Spacing.sm)
                            .semantics { role = Role.RadioButton },
                    ) {
                        Text(label, maxLines = 1, softWrap = false)
                    }
                },
                menuContent = { menu ->
                    DropdownMenuItem(
                        text = { Text(label + menuSuffix) },
                        enabled = enabled && selectedIndex != index,
                        onClick = {
                            menu.dismiss()
                            onSelect(index)
                        },
                    )
                },
            )
        }
    }
}
