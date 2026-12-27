package com.wonderlandkid.biliaudio.ui.library

import android.widget.Toast
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.navigation.LocalMiniPlayerContentInset
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AlbumsTab(state: LibraryUiState, grid: LazyGridState, vm: LibraryViewModel, open: (Long) -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember { WallStore(context) }
    var prefs by remember { mutableStateOf(store.load()) }
    val (layout, sort, seed) = prefs
    val albums = state.albums
    val sections = remember(albums, sort) {
        if (sort == LibraryAlbumSort.TITLE) LetterIndex.sections(albums) { it.title } else emptyList()
    }
    val sorted = if (sort == LibraryAlbumSort.TITLE) {
        remember(sections) { sections.flatMap { it.items } }
    } else {
        produceState<List<Album>?>(null, albums, sort, seed) {
            if (sort == LibraryAlbumSort.COLOR) value = null
            val colors = if (sort == LibraryAlbumSort.COLOR) {
                albumColors(context, albums) { cached ->
                    value = withContext(Dispatchers.Default) { sortAlbums(albums, sort, cached) }
                }
            } else emptyMap()
            value = withContext(Dispatchers.Default) { sortAlbums(albums, sort, colors, seed) }
            grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        }.value
    }
    val showIndex = !state.isSearchActive && sections.isNotEmpty()
    val dense = layout.columns >= 4
    val gap = if (dense) Spacing.xs else Spacing.md
    fun update(value: WallPreferences) {
        if (prefs.sort != value.sort || prefs.seed != value.seed) grid.requestScrollToItem(0)
        prefs = value
        store.save(value)
    }

    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            WallMenu(sort.label, LibraryAlbumSort.entries.map { it.label }, sort.ordinal, true) {
                val choice = LibraryAlbumSort.entries[it]
                update(prefs.copy(sort = choice, seed = if (choice == LibraryAlbumSort.SHUFFLE) Random.nextLong() else seed))
            }
            if (sort == LibraryAlbumSort.COLOR && sorted == null) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Spacer(Modifier.weight(1f))
            WallMenu(layout.label, AlbumLayout.entries.map { it.label }, layout.ordinal, false) {
                update(prefs.copy(layout = AlbumLayout.entries[it]))
            }
        }
        if (sorted == null) return@Column
        Row(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(layout.columns), state = grid,
                modifier = Modifier.weight(1f).fillMaxHeight().pinchGrid(grid, layout) { update(prefs.copy(layout = it)) },
                contentPadding = PaddingValues(
                    start = Spacing.md, end = if (showIndex) Spacing.xs else Spacing.md,
                    bottom = Spacing.lg + LocalMiniPlayerContentInset.current,
                ),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(if (layout == AlbumLayout.LIST) Spacing.xxs else gap),
            ) {
                items(sorted, key = { it.id }, contentType = { layout.name }) { album ->
                    val current = state.currentAlbumId == album.id
                    var menu by remember { mutableStateOf(false) }
                    val click = { open(album.id) }
                    val hold = { menu = true }
                    Box {
                        if (layout == AlbumLayout.LIST) AlbumListRow(album, current, state.isPlaying, click, hold)
                        else AlbumCard(album, click, Modifier.fillMaxWidth(), hold, current, state.isPlaying, coverOnly = dense)
                        if (menu) AlbumMenu(state, album.id, vm) { menu = false }
                    }
                }
            }
            if (showIndex) LibraryIndex(sections, { grid.firstVisibleItemIndex }) { grid.animateScrollToItem(it) }
        }
    }
}

@Composable
private fun WallMenu(title: String, labels: List<String>, selected: Int, sorting: Boolean, choose: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Icon(if (sorting) Icons.AutoMirrored.Rounded.Sort else Icons.Rounded.GridView,
                if (sorting) "专辑排序" else "切换布局", Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.xs))
            Text(title)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            labels.forEachIndexed { index, label ->
                DropdownMenuItem(text = { Text(label) },
                    trailingIcon = { if (selected == index) Icon(Icons.Rounded.Check, "已选择") },
                    onClick = { expanded = false; choose(index) })
            }
        }
    }
}

@Composable
private fun AlbumMenu(state: LibraryUiState, id: Long, vm: LibraryViewModel, close: () -> Unit) {
    val app = LocalContext.current.applicationContext
    DropdownMenu(true, onDismissRequest = close) {
        DropdownMenuItem(text = { Text("从头播放") }, leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
            onClick = { close(); vm.playAlbum(id) })
        if (state.canResumeAlbum(id)) DropdownMenuItem(
            text = { Text("继续播放") }, leadingIcon = { Icon(Icons.Rounded.PlayCircle, null) },
            onClick = { close(); vm.resumeAlbum(id) })
        if (state.canEnqueueNextAlbum(id)) DropdownMenuItem(
            text = { Text("接下来播放一次") }, leadingIcon = { Icon(Icons.Rounded.QueuePlayNext, null) },
            onClick = {
                close()
                vm.enqueueNextAlbum(id) { ok ->
                    val text = if (ok) "已安排在当前专辑结束后播放" else "专辑不可用，请检查离线缓存"
                    Toast.makeText(app, text, Toast.LENGTH_SHORT).show()
                }
            })
    }
}

@Composable
private fun AlbumListRow(album: Album, current: Boolean, playing: Boolean, click: () -> Unit, hold: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = click, onLongClick = hold, onLongClickLabel = "专辑操作")
        .heightIn(min = 60.dp).padding(vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Box(contentAlignment = Alignment.Center) {
            CoverImage(album.coverModel(), Modifier.size(BiliLayout.listCoverSize), cornerRadius = BiliLayout.listCoverCorner)
            if (current) PlayingIndicator(playing)
        }
        Column {
            Text(album.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(album.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Modifier.pinchGrid(grid: LazyGridState, layout: AlbumLayout, change: (AlbumLayout) -> Unit): Modifier {
    val current by rememberUpdatedState(layout)
    val update by rememberUpdatedState(change)
    return pointerInput(grid) {
        awaitEachGesture {
            var zoom = 1f
            var pinch = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    pinch = true
                    zoom *= event.calculateZoom()
                    if (zoom !in 0.82f..1.22f) {
                        val step = if (zoom > 1) -1 else 1
                        val target = AlbumLayout.entries.getOrNull(current.ordinal + step)
                        if (target != null) {
                            val center = event.calculateCentroid()
                            val anchor = grid.layoutInfo.visibleItemsInfo.minByOrNull {
                                val dx = it.offset.x + it.size.width / 2 - center.x
                                val dy = it.offset.y + it.size.height / 2 - center.y
                                dx * dx + dy * dy
                            }
                            if (anchor != null) grid.requestScrollToItem(anchor.index, -anchor.offset.y)
                            update(target)
                        }
                        zoom = 1f
                    }
                }
                if (pinch) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
