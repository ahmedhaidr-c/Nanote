package com.nanote.app.ui.library

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.data.GridDensity
import com.nanote.app.data.LibraryPrefs
import com.nanote.app.data.db.NotebookEntity
import kotlin.math.floor
import kotlin.math.max

/** One labelled group of notebooks inside the gallery (label null = no header). */
data class GallerySection(val label: String? = null, val notebooks: List<NotebookEntity>)

/**
 * Adaptive file gallery. The number of columns is computed from the available
 * width and the density (min 170 dp, preferred 170/210/250 dp, max ~260 dp per
 * card); list view renders full-width rows in the same grid. Headers
 * (breadcrumb, folder shelf, section titles) are full-span items.
 */
@Composable
fun NotebookGallery(
    sections: List<GallerySection>,
    vm: LibraryViewModel,
    prefs: LibraryPrefs,
    selection: Set<String>,
    onOpen: (NotebookEntity) -> Unit,
    onLongPress: (NotebookEntity) -> Unit,
    onTap: (NotebookEntity) -> Unit,
    onToggleFavorite: (NotebookEntity) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
    header: (LazyGridScope.() -> Unit)? = null
) {
    val density = prefs.gridDensity
    val selectionMode = selection.isNotEmpty()
    BoxWithConstraints(modifier = modifier) {
        val gap = when (density) {
            GridDensity.COMPACT -> 12.dp
            GridDensity.SPACIOUS -> 20.dp
            else -> 16.dp
        }
        val vGap = when (density) {
            GridDensity.COMPACT -> 14.dp
            GridDensity.SPACIOUS -> 24.dp
            else -> 20.dp
        }
        val preferred = when (density) {
            GridDensity.COMPACT -> 170.dp
            GridDensity.SPACIOUS -> 250.dp
            else -> 210.dp
        }
        val sidePad = 20.dp
        val avail = (maxWidth - sidePad * 2).coerceAtLeast(160.dp)
        var columns = max(2, floor(((avail + gap) / (preferred + gap)).toDouble()).toInt())
        var cardW = (avail - gap * (columns - 1)) / columns
        if (cardW > 260.dp) {
            columns += 1
            cardW = (avail - gap * (columns - 1)) / columns
        }
        if (prefs.isGrid.not()) columns = 1

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(vGap),
            modifier = Modifier.fillMaxWidth()
        ) {
            header?.invoke(this)
            sections.forEach { section ->
                if (section.label != null) {
                    item(key = "label-${section.label}", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            section.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                }
                itemsIndexed(section.notebooks, key = { _, nb -> nb.id }) { _, nb ->
                    val thumb by produceState<Bitmap?>(
                        initialValue = vm.thumbs.cached(nb),
                        key1 = nb.id,
                        key2 = nb.updatedAt
                    ) { value = vm.thumbs.thumbnail(nb) }
                    val isSelected = nb.id in selection
                    val click = { if (selectionMode) onTap(nb) else onOpen(nb) }
                    val long = { if (selectionMode) onTap(nb) else onLongPress(nb) }
                    val motion = com.nanote.app.ui.theme.LocalMotion.current
                    val itemModifier = if (motion) {
                        Modifier.animateItem(
                            fadeInSpec = androidx.compose.animation.core.tween(com.nanote.app.ui.theme.Motion.Normal),
                            placementSpec = androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
                            fadeOutSpec = androidx.compose.animation.core.tween(com.nanote.app.ui.theme.Motion.Fast)
                        )
                    } else Modifier
                    if (prefs.isGrid) {
                        NotebookGridCard(
                            notebook = nb,
                            thumb = thumb,
                            onClick = click,
                            onLongClick = long,
                            onToggleFavorite = { onToggleFavorite(nb) },
                            onMore = { onLongPress(nb) },
                            selected = isSelected,
                            selectionMode = selectionMode,
                            modifier = itemModifier
                        )
                    } else {
                        NotebookListRow(
                            notebook = nb,
                            thumb = thumb,
                            onClick = click,
                            onLongClick = long,
                            onToggleFavorite = { onToggleFavorite(nb) },
                            onMore = { onLongPress(nb) },
                            selected = isSelected,
                            selectionMode = selectionMode,
                            modifier = itemModifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

/** View controls: grid/list, density, sort (with direction) — all instant, no reload. */
@Composable
fun GalleryViewControls(
    prefs: LibraryPrefs,
    onToggleView: () -> Unit,
    onDensity: (GridDensity) -> Unit,
    onSort: (LibrarySort) -> Unit,
    onAscending: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var densityOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = modifier) {
        IconButton(onClick = onToggleView) {
            Icon(
                if (prefs.isGrid) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                contentDescription = stringResource(if (prefs.isGrid) R.string.list_view else R.string.grid_view)
            )
        }
        Box {
            IconButton(onClick = { densityOpen = true }) {
                Icon(Icons.Rounded.AspectRatio, contentDescription = stringResource(R.string.density))
            }
            DropdownMenu(expanded = densityOpen, onDismissRequest = { densityOpen = false }) {
                listOf(
                    GridDensity.COMPACT to R.string.density_compact,
                    GridDensity.COMFORTABLE to R.string.density_comfortable,
                    GridDensity.SPACIOUS to R.string.density_spacious
                ).forEach { (d, label) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        trailingIcon = { if (prefs.gridDensity == d) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) },
                        onClick = { densityOpen = false; onDensity(d) }
                    )
                }
            }
        }
        Box {
            IconButton(onClick = { sortOpen = true }) {
                Icon(Icons.Rounded.Sort, contentDescription = stringResource(R.string.sort))
            }
            DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                val current = runCatching { LibrarySort.valueOf(prefs.sort) }.getOrDefault(LibrarySort.RECENT)
                listOf(
                    LibrarySort.RECENT to R.string.sort_recent,
                    LibrarySort.OPENED to R.string.sort_opened,
                    LibrarySort.CREATED to R.string.sort_created,
                    LibrarySort.TITLE to R.string.sort_title,
                    LibrarySort.TYPE to R.string.sort_type,
                    LibrarySort.FAVORITES to R.string.sort_favorites
                ).forEach { (s, label) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        trailingIcon = {
                            if (current == s) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (prefs.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                                }
                            }
                        },
                        onClick = { sortOpen = false; onSort(s) }
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(if (prefs.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, Modifier.size(16.dp))
                            Text(stringResource(if (prefs.ascending) R.string.sort_ascending else R.string.sort_descending))
                        }
                    },
                    onClick = { sortOpen = false; onAscending(!prefs.ascending) }
                )
            }
        }
    }
}

/** Kind filter chips (All / Notes / PDFs). */
@Composable
fun KindChips(current: LibraryKind, onPick: (LibraryKind) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            LibraryKind.ALL to R.string.all,
            LibraryKind.NOTE to R.string.kind_notes,
            LibraryKind.PDF to R.string.kind_pdfs
        ).forEach { (k, label) ->
            FilterChip(
                selected = current == k,
                onClick = { onPick(k) },
                label = { Text(stringResource(label)) },
                leadingIcon = {
                    Icon(
                        when (k) {
                            LibraryKind.PDF -> Icons.Rounded.PictureAsPdf
                            LibraryKind.NOTE -> Icons.AutoMirrored.Rounded.MenuBook
                            else -> Icons.Rounded.Layers
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
        }
    }
}

/** Recent searches shown when the search field is empty. */
@Composable
fun RecentSearches(searches: List<String>, onPick: (String) -> Unit) {
    if (searches.isEmpty()) return
    Column {
        Text(stringResource(R.string.recent_searches), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            searches.forEach { q ->
                AssistChip(onClick = { onPick(q) }, label = { Text(q) }, leadingIcon = { Icon(Icons.Rounded.History, null, Modifier.size(16.dp)) })
            }
        }
    }
}

/** Bottom action bar for the multi-selection (move, favourite, export, delete). */
@Composable
fun SelectionActionBar(
    count: Int,
    onMove: () -> Unit,
    onFavorite: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 8.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                stringResource(R.string.selected_n, count),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 8.dp, end = 4.dp)
            )
            ActionIcon(Icons.Rounded.DriveFileMove, stringResource(R.string.move_to_folder), onMove)
            ActionIcon(Icons.Rounded.Star, stringResource(R.string.favorites), onFavorite)
            ActionIcon(Icons.Rounded.PictureAsPdf, stringResource(R.string.share_pdf), onExport)
            ActionIcon(Icons.Rounded.Delete, stringResource(R.string.delete), onDelete)
            ActionIcon(Icons.Rounded.Check, stringResource(R.string.done), onCancel)
        }
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
    }
}
