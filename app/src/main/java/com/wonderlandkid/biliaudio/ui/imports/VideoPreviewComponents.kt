package com.wonderlandkid.biliaudio.ui.imports

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.impl.SplitTextParser
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.ImportMode
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.ImportTimeFormatSelector
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

// ---------------------------------------------------------------------------
// 视频预览卡片（BV Tab 与搜索预览共用）
// ---------------------------------------------------------------------------

/** 视频解析结果与导入表单。 */
@Composable
fun VideoPreviewCard(
    state: VideoImportState,
    /** 草稿身份（BV / 搜索 + draftId）；变化时文本域按新草稿重新初始化 */
    draftKey: Any,
    onAlbumTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onSplitTextChange: (String) -> Unit,
    splitTimeFormat: SplitTextParser.TimeFormat,
    onSplitTimeFormatChange: (SplitTextParser.TimeFormat) -> Unit,
    onImportModeChange: (ImportMode) -> Unit,
    onOpenVideo: () -> Unit,
    onChangeCover: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val info = state.info ?: return
    // 文本域自己保存 TextFieldValue（含选区与输入法组合文本），避免把每次按键经异步 ViewModel
    // 回写；该反馈若晚一帧，IME 的删除/组字可能与旧文本竞态，已删除内容会回弹（见 CP1 计划）。
    // 草稿身份变化时才用草稿值重新初始化，导入提交仍以 ViewModel 中同步后的最新文本为准。
    var titleField by remember(draftKey) { mutableStateOf(TextFieldValue(state.albumTitle)) }
    var artistField by remember(draftKey) { mutableStateOf(TextFieldValue(state.artist)) }
    ImportCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            VideoPreviewHeader(
                info = info,
                pendingCoverModel = state.pendingCoverModel,
                onOpenVideo = onOpenVideo,
                onChangeCover = onChangeCover,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            VideoMetadataFields(
                titleField = titleField,
                artistField = artistField,
                onTitleValueChange = { value ->
                    titleField = value
                    onAlbumTitleChange(value.text)
                },
                onArtistValueChange = { value ->
                    artistField = value
                    onArtistChange(value.text)
                },
            )

            if (info.pages.size > 1) {
                MultiPageModeSection(
                    pageCount = info.pages.size,
                    importMode = state.importMode,
                    onImportModeChange = onImportModeChange,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            if (!state.isMultiPageMode) {
                SplitTextSection(
                    state = state,
                    onSplitTextChange = onSplitTextChange,
                    splitTimeFormat = splitTimeFormat,
                    onSplitTimeFormatChange = onSplitTimeFormatChange,
                )
            }

            VideoImportSubmit(
                state = state,
                pageCount = info.pages.size,
                onImport = onImport,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoPreviewHeader(
    info: BiliVideoInfo,
    pendingCoverModel: Any?,
    onOpenVideo: () -> Unit,
    onChangeCover: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        // 封面可点击更换（相册 / 网易云搜索）；有 pendingCover 时预览选中的封面
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable(onClickLabel = "更换专辑封面", role = Role.Button, onClick = onChangeCover),
        ) {
            CoverImage(
                url = pendingCoverModel,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 16.dp,
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) {
                Text(
                    text = "换封面",
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = info.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = info.ownerName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                InfoPill(TimeUtils.formatDuration(info.durationMs))
                InfoPill("${info.pages.size} 个分 P")
                InfoPill(info.bvid)
            }
            TextButton(
                onClick = onOpenVideo,
                contentPadding = PaddingValues(0.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("在 B 站打开（看分段/时间点）", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun VideoMetadataFields(
    titleField: TextFieldValue,
    artistField: TextFieldValue,
    onTitleValueChange: (TextFieldValue) -> Unit,
    onArtistValueChange: (TextFieldValue) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text(
            text = "专辑信息（可修改）",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AlbumTextField(
            value = titleField,
            onValueChange = onTitleValueChange,
            label = "专辑名",
        )
        AlbumTextField(
            value = artistField,
            onValueChange = onArtistValueChange,
            label = "艺术家",
        )
    }
}

@Composable
private fun AlbumTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiPageModeSection(
    pageCount: Int,
    importMode: ImportMode,
    onImportModeChange: (ImportMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text(
            text = "该视频包含 $pageCount 个分 P，选择导入方式：",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            ImportMode.entries.forEach { option ->
                ToggleButton(
                    checked = importMode == option,
                    onCheckedChange = { if (it) onImportModeChange(option) },
                    modifier = Modifier.semantics { role = Role.RadioButton },
                ) {
                    Text(when (option) {
                        ImportMode.SINGLE_VIDEO -> "整段视频"
                        ImportMode.MULTI_PAGE -> "按分 P 自动分曲"
                    })
                }
            }
        }
        Text(
            text = if (importMode == ImportMode.MULTI_PAGE) {
                "每个分 P 导入为一首曲目。"
            } else {
                "整段视频作为一张专辑导入，可配合下方分曲文本手动分曲。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SplitTextSection(
    state: VideoImportState,
    onSplitTextChange: (String) -> Unit,
    splitTimeFormat: SplitTextParser.TimeFormat,
    onSplitTimeFormatChange: (SplitTextParser.TimeFormat) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        // ---- 可选：分曲文本（评论区「歌名 + 时间点」） ----
        Text(
            text = "分曲文本（可选）",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "粘贴带时间点的歌名列表可自动生成分曲；不填则先导入为未分割专辑" +
                "（整张按一首播放），之后可在分曲编辑里补时间点。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = state.splitText,
            onValueChange = onSplitTextChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = "1.Breakaway00:00\n00:00 Tap Out\n Come Together00:00",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            },
            minLines = 6,
            maxLines = 12,
            shape = MaterialTheme.shapes.large,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
            ),
        )
        ImportTimeFormatSelector(
            selected = splitTimeFormat,
            onSelect = onSplitTimeFormatChange,
        )
        if (state.splitText.isNotBlank()) {
            SplitParseSummary(state = state, onSplitTextChange = onSplitTextChange)
        }
    }
}

@Composable
private fun SplitParseSummary(
    state: VideoImportState,
    onSplitTextChange: (String) -> Unit,
) {
    val parsed = state.splitParse
    val segments = state.splitSegments
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (state.fromChapters) "已识别 ${segments.size} 个视频章节，可编辑"
                else "已识别 ${segments.size} 个分割点 · 跳过 ${parsed?.skippedLines?.size ?: 0} 行",
                style = MaterialTheme.typography.bodySmall,
                color = if (segments.isEmpty()) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onSplitTextChange("") }) { Text("清空") }
        }
        if (segments.isEmpty()) {
            Text(
                text = "未识别到有效时间点：请检查格式（示例：00:42 歌名 / 歌名00:42 / " +
                    "1.歌名00:42），或清空分曲文本后以未分割专辑导入。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            val styleHint = parsed?.styleHint
            if (!styleHint.isNullOrBlank()) {
                Text(
                    text = styleHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // 前几条识别结果，便于用户快速确认
            segments.take(4).forEach { spec ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    InfoPill(TimeUtils.formatDuration(spec.startMs))
                    Text(
                        text = spec.title,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (segments.size > 4) {
                Text(
                    text = "… 等共 ${segments.size} 个分割点",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            val skipped = parsed?.skippedLines.orEmpty()
            if (skipped.isNotEmpty()) {
                Text(
                    text = "跳过的行：${skipped.take(2).joinToString("  /  ")}" +
                        if (skipped.size > 2) " 等 ${skipped.size} 行" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun VideoImportSubmit(
    state: VideoImportState,
    pageCount: Int,
    onImport: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Button(
            onClick = onImport,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            enabled = state.canImport,
            shape = MaterialTheme.shapes.large,
        ) {
            Text(
                text = when {
                    state.isMultiPageMode -> "导入 $pageCount 个分 P 为曲目"
                    state.splitText.isBlank() -> "导入为未分割专辑"
                    else -> "导入到音乐库"
                },
            )
        }
        if (state.importError != null) {
            Text(
                text = state.importError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** 导入成功提示卡片。 */
@Composable
internal fun ImportSuccessPanel(
    state: VideoImportState,
    onOpenAlbum: (Long) -> Unit,
    onReset: () -> Unit,
    resetLabel: String,
) {
    val albumId = state.importedAlbumId ?: return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(modifier = Modifier.padding(Spacing.lg)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "导入成功",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = if (state.importedTrackCount == 0) {
                    "《${state.importedTitle ?: state.albumTitle}》已导入（未分割，整张专辑按一首播放），" +
                        "之后可在分曲编辑里补时间点。"
                } else {
                    "《${state.importedTitle ?: state.albumTitle}》已加入音乐库，" +
                        "共 ${state.importedTrackCount} 首曲目。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(Spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Button(
                    onClick = { onOpenAlbum(albumId) },
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text("查看专辑")
                }
                TextButton(
                    onClick = onReset,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) {
                    Text(resetLabel)
                }
            }
        }
    }
}
