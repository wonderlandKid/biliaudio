package com.wonderlandkid.biliaudio.ui.components

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalFocusManager
import com.wonderlandkid.biliaudio.data.repository.CoverCandidate
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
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
    /** 相册和搜索结果共用同一份预览和保存数据。 */
    class Image(val bytes: ByteArray) : CoverPick

    /** 恢复 B 站原始封面（清空自定义封面）。 */
    data object RestoreBilibili : CoverPick
}

/**
 * 共享封面选择弹层（导入/专辑详情复用）：预览当前封面，支持网易云搜索、相册选图和恢复 B 站封面。
 * 只负责选择不写库，结果经 [onPick] 交给调用方保存并关闭。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoverPickerSheet(
    visible: Boolean,
    title: String,
    initialQuery: String,
    currentCoverModel: Any?,
    allowRestoreBilibili: Boolean,
    onDismiss: () -> Unit,
    onPick: (CoverPick) -> Unit,
) {
    if (!visible) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val covers = rememberAppContainer().albumCoverRepository
    val focus = LocalFocusManager.current
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<CoverCandidate>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun runTask(action: String, task: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        focus.clearFocus()
        scope.launch {
            try {
                task()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Diag.log("Cover", "$action failed type=${e.javaClass.simpleName}")
                error = "${action}失败，请重试"
            } finally {
                busy = false
            }
        }
    }

    fun search() {
        val keyword = query.trim()
        if (keyword.isEmpty()) return
        runTask("搜索封面") {
            results = null
            val matches = covers.searchCovers(keyword)
            if (query.trim() == keyword) results = matches
            Diag.log("Cover", "search results=${matches.size}")
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runTask("读取图片") {
            val bytes = withContext(Dispatchers.IO) { readUriBytes(context, uri, MAX_LOCAL_IMAGE_BYTES) }
            check(bytes.isNotEmpty())
            onPick(CoverPick.Image(bytes))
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                SearchField(
                    query = query,
                    onQueryChange = {
                        query = it
                        results = null
                        error = null
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = "专辑名或艺术家",
                    onSearch = ::search,
                )
                TextButton(onClick = ::search, enabled = !busy && query.isNotBlank()) {
                    Text("搜索")
                }
            }
            if (busy) {
                CircularProgressIndicator(Modifier.padding(Spacing.sm).size(24.dp), strokeWidth = 2.dp)
            }
            error?.let { CoverPickerError(it) }
            results?.let { matches ->
                if (matches.isEmpty()) {
                    Text("没有找到封面，试试只搜专辑名", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        items(matches, key = { it.imageUrl }) { album ->
                            Column(Modifier.width(120.dp).clickable(enabled = !busy) {
                                runTask("下载封面") {
                                    val bytes = checkNotNull(covers.fetchCoverBytes(album.imageUrl))
                                    onPick(CoverPick.Image(bytes))
                                }
                            }) {
                                CoverImage(album.thumbnailUrl, Modifier.size(120.dp))
                                Text(album.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelLarge)
                                Text(album.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.md))
            Button(
                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                enabled = !busy,
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text("从相册选择")
            }
            if (allowRestoreBilibili) {
                TextButton(
                    onClick = { onPick(CoverPick.RestoreBilibili) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("恢复 B 站原始封面")
                }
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
                "搜索网易云专辑封面，或从相册选择",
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
                if (currentCoverModel == null) "暂无封面" else "点选搜索结果即可使用该封面",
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
