package com.wonderlandkid.biliaudio.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.components.AlbumCard
import com.wonderlandkid.biliaudio.ui.components.MusicActions
import com.wonderlandkid.biliaudio.ui.navigation.LocalMiniPlayerContentInset
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag

@Composable
internal fun AlbumsTab(state: LibraryUiState, grid: LazyGridState, open: (Long) -> Unit) {
    var actionAlbum by remember { mutableStateOf<Album?>(null) }
    val prefs = LocalContext.current.getSharedPreferences("album_wall", 0)
    var columns by remember { mutableIntStateOf(prefs.getInt("columns", 3).coerceIn(3, 5)) }
    val sections = remember(state.albums) { LetterIndex.sections(state.albums) { it.title } }
    val albums = remember(sections) { sections.flatMap { it.items } }
    val showIndex = !state.isSearchActive && sections.isNotEmpty()
    val dense = columns > 3
    val gap = if (dense) Spacing.xs else Spacing.md
    val duration = BiliMotion.EntranceBaseMs
    val width = animateFloatAsState(1f / columns, tween(duration, easing = BiliMotion.Emphasized))

    Row(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns), state = grid,
            modifier = Modifier.weight(1f).fillMaxHeight().pointerInput(grid) {
                awaitEachGesture {
                    var zoom = 1f
                    var pinch = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            pinch = true
                            zoom *= event.calculateZoom()
                            if (zoom !in 0.82f..1.22f) {
                                val next = columns + if (zoom > 1) -1 else 1
                                if (next in 3..5) {
                                    val center = event.calculateCentroid()
                                    val anchor = grid.layoutInfo.visibleItemsInfo.minByOrNull {
                                        val dx = it.offset.x + it.size.width / 2 - center.x
                                        val dy = it.offset.y + it.size.width / 2 - center.y
                                        dx * dx + dy * dy
                                    }
                                    anchor?.let {
                                        val delta = it.size.width * (columns - next) / (2 * next)
                                        grid.requestScrollToItem(it.index, delta - it.offset.y)
                                    }
                                    columns = next
                                    prefs.edit().putInt("columns", next).apply()
                                    Diag.log("Library", "wall columns=$next")
                                }
                                zoom = 1f
                            }
                        }
                        if (pinch) event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            },
            contentPadding = PaddingValues(
                start = Spacing.md, end = if (showIndex) Spacing.xs else Spacing.md,
                bottom = Spacing.lg + LocalMiniPlayerContentInset.current,
            ),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            items(albums, key = { it.id }, contentType = { "album" }) { album ->
                AlbumCard(
                    album, { open(album.id) },
                    Modifier.animateItem(
                        fadeInSpec = tween(duration, easing = BiliMotion.Emphasized),
                        placementSpec = tween(duration, easing = BiliMotion.Emphasized),
                        fadeOutSpec = null,
                    ).graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = width.value * columns
                        scaleY = scaleX
                    },
                    isCurrent = state.currentAlbumId == album.id, isPlaying = state.isPlaying, coverOnly = dense,
                    onLongClick = { actionAlbum = album },
                )
            }
        }
        if (showIndex) LibraryIndex(sections, { grid.firstVisibleItemIndex }) { grid.animateScrollToItem(it) }
    }
    actionAlbum?.let { album ->
        MusicActions(album = album, onDismiss = { actionAlbum = null })
    }
}
