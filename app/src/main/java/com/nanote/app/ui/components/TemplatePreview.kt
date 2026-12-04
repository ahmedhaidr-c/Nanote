package com.nanote.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.PageTemplate
import com.nanote.app.ink.PagePainter
import androidx.compose.ui.res.stringResource

/** Localized name of a page template. */
fun templateNameRes(t: PageTemplate): Int = when (t) {
    PageTemplate.BLANK -> R.string.template_blank
    PageTemplate.LINED -> R.string.template_lined
    PageTemplate.GRID -> R.string.template_grid
    PageTemplate.DOTS -> R.string.template_dots
    PageTemplate.CORNELL -> R.string.template_cornell
    PageTemplate.CHECKLIST -> R.string.template_checklist
    PageTemplate.WEEKLY -> R.string.template_weekly
    PageTemplate.STAFF -> R.string.template_staff
    PageTemplate.HEX -> R.string.template_hex
}

/** Every page template offered when creating a note or changing a page. */
val ALL_TEMPLATES: List<PageTemplate> = PageTemplate.entries

/**
 * Miniature rendering of a paper template (real drawing code of the page
 * painter scaled down), used by the template pickers.
 */
@Composable
fun TemplatePreview(
    template: PageTemplate,
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(8.dp)
                )
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(72.dp).padding(5.dp)) {
                drawIntoCanvas { c ->
                    val page = PageEntity(
                        id = "preview", notebookId = "preview", pageIndex = 0,
                        template = template.name,
                        width = size.width, height = size.height
                    )
                    // Scale the page painter's constants down to the thumbnail size.
                    val scale = size.width / 595f
                    c.nativeCanvas.save()
                    c.nativeCanvas.scale(scale, scale)
                    PagePainter.drawTemplate(
                        c.nativeCanvas,
                        page.copy(width = size.width / scale, height = size.height / scale)
                    )
                    c.nativeCanvas.restore()
                }
            }
        }
        Text(
            text = stringResource(templateNameRes(template)),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}
