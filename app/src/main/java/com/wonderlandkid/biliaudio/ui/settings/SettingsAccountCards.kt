package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.repository.AuthState
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.theme.Spacing

internal fun LazyListScope.settingsAccountSection(
    authState: AuthState,
    onOpenLogin: () -> Unit,
    onLogoutClick: () -> Unit,
) {
    item(key = "account", contentType = "account") {
        SettingsPadded {
            AccountCard(
                authState = authState,
                onOpenLogin = onOpenLogin,
                onLogoutClick = onLogoutClick,
            )
        }
    }
}

/** 账号卡片：未登录 → 去登录；已登录 → 头像/昵称/退出。 */
@Composable
internal fun AccountCard(
    authState: AuthState,
    onOpenLogin: () -> Unit,
    onLogoutClick: () -> Unit,
) {
    if (authState is AuthState.LoggedOut) {
        SettingsNavigationCard(
            icon = Icons.Rounded.Person,
            title = "去登录",
            subtitle = "显示账号资料并使用可用音质",
            onClick = onOpenLogin,
        )
        return
    }
    BiliGroup {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            when (authState) {
                is AuthState.LoggedIn -> LoggedInAccountRow(authState, onLogoutClick)
                AuthState.Unknown -> UnknownAccountRow()
                AuthState.LoggedOut -> Unit
            }
        }
    }
}

@Composable
private fun RowScope.LoggedInAccountRow(
    authState: AuthState.LoggedIn,
    onLogoutClick: () -> Unit,
) {
    CoverImage(
        url = authState.profile.avatarUrl,
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape),
        cornerRadius = 28.dp,
    )
    Column(modifier = Modifier.weight(1f)) {
        Text(
            text = authState.profile.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "UID ${authState.profile.mid}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    OutlinedButton(
        onClick = onLogoutClick,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.error,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
        ),
        contentPadding = PaddingValues(horizontal = Spacing.md),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Logout,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text("退出登录")
    }
}

@Composable
private fun RowScope.UnknownAccountRow() {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
    }
    Column(modifier = Modifier.weight(1f)) {
        Text(
            text = "正在检查登录状态…",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = "登录后可展示头像昵称与可用音质",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    CircularProgressIndicator(
        modifier = Modifier.size(22.dp),
        strokeWidth = 2.5.dp,
    )
}

/** 退出登录二次确认。 */
@Composable
internal fun LogoutConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("退出登录") },
        text = { Text("退出后部分高音质音频可能无法获取，确定要退出当前 B 站账号吗？") },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
            ) {
                Text("退出登录", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
