package com.wonderlandkid.biliaudio.ui.album

import com.wonderlandkid.biliaudio.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class MultiPageDraftTest {
    @Test
    fun metadataRefreshKeepsDraftAfterFailedSaveButTrackChangesReload() {
        val track = Track(id = 1L, albumId = 7L, index = 0, title = "A", startMs = 0L, endMs = 1000L)
        val rows = listOf(EditableTrackName(track, "草稿"))
        val state = MultiPageTrackEditorUiState(rows = rows, message = "保存失败")
        assertEquals(rows, state.refreshedRows(listOf(track.copy())))
        assertEquals("B", state.refreshedRows(listOf(track.copy(title = "B"))).single().title)
        assertEquals(emptyList<EditableTrackName>(), state.refreshedRows(emptyList()))
    }
}
