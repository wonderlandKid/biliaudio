package com.wonderlandkid.biliaudio.ui.components

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.readBounded
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 一次封面选择的结果（由调用方负责保存到数据库 / 文件）。 */
sealed interface CoverPick {
    /** 相册图片，已读取为 [bytes] 以便直接压缩保存。 */
    data class LocalImage(val uri: Uri, val bytes: ByteArray) : CoverPick

    /** 恢复 B 站原始封面（清空自定义封面）。 */
    data object RestoreBilibili : CoverPick
}

/**
 * 共享封面选择弹层（导入/专辑详情复用）：预览当前封面，支持相册选图和恢复 B 站封面。
 * 只负责选择不写库，结果经 [onPick] 交给调用方保存并关闭。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoverPickerSheet(
    visible: Boolean,
    title: String,
    currentCoverModel: Any?,
    allowRestoreBilibili: Boolean,
    onDismiss: () -> Unit,
    onPick: (CoverPick) -> Unit,
) {
    if (!visible) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isReadingLocal by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    // 从相册选择：读取图片字节后回调 LocalImage（最多 12MB，避免 OOM）
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isReadingLocal = true
        localError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { readUriBytes(context, uri, MAX_LOCAL_IMAGE_BYTES) }
            }
            isReadingLocal = false
            val bytes = result.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                onPick(CoverPick.LocalImage(uri = uri, bytes = bytes))
            } else {
                localError = "读取图片失败：${result.exceptionOrNull()?.message ?: "未知错误"}"
            }
        }
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = Spacing.md)
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xxxl),
        ) {
            CoverPickerIntro(
                title = title,
                currentCoverModel = currentCoverModel,
                onDismiss = onDismiss,
            )
            Spacer(Modifier.height(Spacing.lg))
            Button(
                onClick = {
                    localError = null
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                enabled = !isReadingLocal,
                shape = RoundedCornerShape(16.dp),
            ) {
                if (isReadingLocal) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    Text("读取图片中…")
                } else {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text("从相册选择")
                }
            }
            if (allowRestoreBilibili) {
                TextButton(
                    onClick = { onPick(CoverPick.RestoreBilibili) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("恢复 B 站原始封面")
                }
            }
            localError?.let { error ->
                Spacer(Modifier.height(Spacing.sm))
                CoverPickerError(message = error)
            }
            Spacer(Modifier.height(Spacing.lg))
            Text(
                text = "封面仅在导入 / 保存时保存到本机，版权归原平台及版权方所有。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun CoverPickerIntro(title: String, currentCoverModel: Any?, onDismiss: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "从相册选择图片作为新封面",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onDismiss) { Text("取消") }
    }
    Spacer(Modifier.height(Spacing.md))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        CoverImage(url = currentCoverModel, modifier = Modifier.size(84.dp), cornerRadius = 18.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "当前封面",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (currentCoverModel == null) "暂无封面" else "选择新封面后，确认导入 / 保存才会生效",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** 弹层内的错误提示。 */
@Composable
private fun CoverPickerError(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 读取 content Uri 的图片字节（带上限，避免超大图 OOM）。 */
private fun readUriBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("无法打开所选图片")
    input.use { stream ->
        return stream.readBounded(maxBytes, "图片过大（超过 ${maxBytes / 1024 / 1024} MB）")
    }
}

private const val MAX_LOCAL_IMAGE_BYTES = 12 * 1024 * 1024
