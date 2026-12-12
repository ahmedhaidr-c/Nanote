package com.nanote.app.ui.editor

import com.nanote.app.domain.ImageDto
import com.nanote.app.domain.StrokeDto
import com.nanote.app.domain.TextDto
import javax.inject.Inject
import javax.inject.Singleton

/** Elements copied from one page / notebook, ready to be pasted elsewhere. */
data class ClipboardContent(
    val strokes: List<StrokeDto> = emptyList(),
    val texts: List<TextDto> = emptyList(),
    val images: List<ImageDto> = emptyList(),
    // v2.3.8: remember which notebook the content was copied from so images
    // can be re-resolved when pasting into a different notebook.
    val sourceNotebookId: String? = null
) {
    val isEmpty: Boolean get() = strokes.isEmpty() && texts.isEmpty() && images.isEmpty()
}

/**
 * Process-wide editor clipboard. Living outside the ViewModel lets the user
 * copy on one page (or in one notebook) and paste in another.
 */
@Singleton
class EditorClipboard @Inject constructor() {
    var content: ClipboardContent = ClipboardContent()
        private set

    fun set(value: ClipboardContent) {
        content = value
    }
}
