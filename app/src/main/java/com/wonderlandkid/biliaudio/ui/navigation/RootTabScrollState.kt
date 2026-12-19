package com.wonderlandkid.biliaudio.ui.navigation

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// 根 Tab 滚动位置快照与恢复
// ---------------------------------------------------------------------------

/**
 * 根 Tab 的滚动位置跨详情页保持：
 * 进入详情时底栏收起、NavHost 视口变高，LazyList 会把「到底」状态向上 clamp；
 * 因此离开根 Tab 时快照位置，返回根 Tab 且底栏动画结束后再恢复。
 */
@Composable
internal fun rememberRootTabScrollState(
    navController: NavController,
    currentRoute: String?,
    scope: CoroutineScope,
): RootTabScrollState {
    // 根部 Tab 的滚动位置由 NavHost 外层持有：push 详情页再返回时不会因重组/inset 动画而跳位。
    val settingsListState = rememberLazyListState()
    val homeListState = rememberLazyListState()
    val librarySongsListState = rememberLazyListState()
    val libraryAlbumsGridState = rememberLazyGridState()
    val libraryArtistsListState = rememberLazyListState()
    val state = remember {
        RootTabScrollState(
            homeListState = homeListState,
            librarySongsListState = librarySongsListState,
            libraryAlbumsGridState = libraryAlbumsGridState,
            libraryArtistsListState = libraryArtistsListState,
            settingsListState = settingsListState,
        )
    }
    DisposableEffect(navController) {
        var lastRootRoute = if (currentRoute in RootTabRoutes) currentRoute else null
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            val route = destination.route ?: return@OnDestinationChangedListener
            if (route in RootTabRoutes) {
                lastRootRoute = route
                // 等两帧：第一帧 Scaffold 才完成底栏/inset 测量，此时再 requestScrollToItem，
                // 位置不会先被 clamp；两帧内的闪动基本不可见。
                scope.launch {
                    withFrameNanos { }
                    withFrameNanos { }
                    state.restore(route)
                }
            } else {
                state.capture(lastRootRoute)
            }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    return state
}

internal class RootTabScrollState(
    val homeListState: LazyListState,
    val librarySongsListState: LazyListState,
    val libraryAlbumsGridState: LazyGridState,
    val libraryArtistsListState: LazyListState,
    val settingsListState: LazyListState,
) {
    private var homeSnapshot by mutableStateOf<ScrollSnapshot?>(null)
    private var librarySnapshot by mutableStateOf<LibraryScrollSnapshot?>(null)
    private var settingsSnapshot by mutableStateOf<ScrollSnapshot?>(null)

    suspend fun restore(route: String) {
        when (route) {
            Routes.HOME -> homeSnapshot?.let {
                homeListState.requestScrollToItem(it.index, it.offset)
                homeSnapshot = null
            }
            Routes.LIBRARY -> librarySnapshot?.let {
                librarySongsListState.requestScrollToItem(it.songsIndex, it.songsOffset)
                libraryAlbumsGridState.requestScrollToItem(it.albumsIndex, it.albumsOffset)
                libraryArtistsListState.requestScrollToItem(it.artistsIndex, it.artistsOffset)
                librarySnapshot = null
            }
            Routes.SETTINGS -> settingsSnapshot?.let {
                settingsListState.requestScrollToItem(it.index, it.offset)
                settingsSnapshot = null
            }
        }
    }

    fun capture(route: String?) {
        when (route) {
            Routes.HOME -> homeSnapshot = homeListState.snapshot()
            Routes.LIBRARY -> librarySnapshot = LibraryScrollSnapshot(
                songsIndex = librarySongsListState.firstVisibleItemIndex,
                songsOffset = librarySongsListState.firstVisibleItemScrollOffset,
                albumsIndex = libraryAlbumsGridState.firstVisibleItemIndex,
                albumsOffset = libraryAlbumsGridState.firstVisibleItemScrollOffset,
                artistsIndex = libraryArtistsListState.firstVisibleItemIndex,
                artistsOffset = libraryArtistsListState.firstVisibleItemScrollOffset,
            )
            Routes.SETTINGS -> settingsSnapshot = settingsListState.snapshot()
        }
    }
}

private data class ScrollSnapshot(val index: Int, val offset: Int)

private data class LibraryScrollSnapshot(
    val songsIndex: Int,
    val songsOffset: Int,
    val albumsIndex: Int,
    val albumsOffset: Int,
    val artistsIndex: Int,
    val artistsOffset: Int,
)

private fun LazyListState.snapshot() =
    ScrollSnapshot(firstVisibleItemIndex, firstVisibleItemScrollOffset)
