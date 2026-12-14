package app.secondbrain.ui.screens

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.secondbrain.brain.Shelf
import app.secondbrain.data.Entry
import app.secondbrain.tagging.tagLabel
import app.secondbrain.ui.ShelfViewModel
import app.secondbrain.ui.components.EmptyState
import app.secondbrain.ui.components.EntryRow
import app.secondbrain.ui.components.FeedCard
import app.secondbrain.ui.components.RowDivider
import app.secondbrain.ui.components.SectionLabel
import app.secondbrain.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One collection. Ideas are a board, the journal is a timeline, the rest are lists. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfScreen(
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onComplete: (Long, Boolean) -> Unit,
    viewModel: ShelfViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val shelf = viewModel.shelf
    var timeline by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = Spacing.contentMaxWidth).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Text(
                    shelf?.label ?: tagLabel(viewModel.tag),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (state.isSubject) {
                    TextButton(onClick = { viewModel.hide(); onBack() }) { Text("Not a person or project") }
                }
            }
            if (shelf == null) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter, vertical = Spacing.s)) {
                    listOf("List" to false, "Timeline" to true).forEachIndexed { index, (label, value) ->
                        SegmentedButton(
                            selected = timeline == value,
                            onClick = { timeline = value },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                        ) { Text(label) }
                    }
                }
            }
            val complete: (Entry) -> (Boolean) -> Unit = { entry -> { done -> onComplete(entry.id, done) } }
            when {
                !state.loaded -> Unit
                state.entries.isEmpty() -> EmptyState("Nothing here yet", shelf?.empty ?: "Nothing carries this tag now.")
                shelf == Shelf.IDEAS -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(148.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = Spacing.gutter, end = Spacing.gutter, bottom = Spacing.xl),
                    horizontalArrangement = spacedBy(Spacing.s),
                    verticalItemSpacing = Spacing.s,
                ) {
                    items(state.entries, key = { it.id }) { entry ->
                        FeedCard(entry, onClick = { onOpen(entry.id) }, onComplete = complete(entry))
                    }
                }
                // The journal reads newest first; a subject's history reads from the beginning.
                shelf == Shelf.JOURNAL -> Timeline(
                    state.entries.sortedByDescending { it.item.createdAt }, "EEEE d MMMM yyyy", onOpen, complete,
                )
                shelf == null && timeline -> Timeline(
                    state.entries.sortedBy { it.item.createdAt }, "MMMM yyyy", onOpen, complete,
                )
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xl)) {
                    itemsIndexed(state.entries, key = { _, entry -> entry.id }) { index, entry ->
                        Column(Modifier.animateItem()) {
                            // Lists put finished things last, under their own heading.
                            if (shelf?.action != null && entry.done && (index == 0 || !state.entries[index - 1].done)) {
                                SectionLabel("Done", Modifier.padding(start = Spacing.gutter, top = Spacing.l, bottom = Spacing.s))
                            }
                            EntryRow(entry, onClick = { onOpen(entry.id) }, onComplete = complete(entry))
                            if (index < state.entries.lastIndex) RowDivider()
                        }
                    }
                }
            }
        }
    }
}

/** Entries in the order given, with a heading each time the date (to the [pattern]'s precision) changes. */
@Composable
private fun Timeline(
    entries: List<Entry>,
    pattern: String,
    onOpen: (Long) -> Unit,
    complete: (Entry) -> (Boolean) -> Unit,
) {
    val format = SimpleDateFormat(pattern, Locale.getDefault())
    val labels = entries.map { format.format(Date(it.item.createdAt)) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Spacing.gutter, end = Spacing.gutter, bottom = Spacing.xl),
        verticalArrangement = spacedBy(Spacing.s),
    ) {
        itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
            Column(verticalArrangement = spacedBy(Spacing.s)) {
                if (index == 0 || labels[index] != labels[index - 1]) {
                    SectionLabel(labels[index], Modifier.padding(top = Spacing.s))
                }
                FeedCard(entry, onClick = { onOpen(entry.id) }, onComplete = complete(entry))
            }
        }
    }
}
