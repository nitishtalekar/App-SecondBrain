package app.secondbrain.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.secondbrain.brain.Shelf
import app.secondbrain.tagging.TagKind
import app.secondbrain.tagging.tagLabel
import app.secondbrain.ui.CollectionsViewModel
import app.secondbrain.ui.components.ScreenHeader
import app.secondbrain.ui.components.SectionLabel
import app.secondbrain.ui.components.SettingsButton
import app.secondbrain.ui.theme.Spacing

fun Shelf.icon(): ImageVector = when (this) {
    Shelf.IDEAS -> Icons.Rounded.Lightbulb
    Shelf.QUESTIONS -> Icons.AutoMirrored.Rounded.HelpOutline
    Shelf.WORRIES -> Icons.Rounded.Cloud
    Shelf.JOURNAL -> Icons.Rounded.AutoStories
    Shelf.QUOTES -> Icons.Rounded.FormatQuote
    Shelf.TODO -> Icons.Rounded.Checklist
    Shelf.READ -> Icons.AutoMirrored.Rounded.MenuBook
    Shelf.WATCH -> Icons.Rounded.PlayCircle
    Shelf.BUY -> Icons.Rounded.ShoppingBag
}

/** The brain sorted for browsing: kinds of thought, lists, people and projects. */
@Composable
fun CollectionsScreen(
    onOpenShelf: (Shelf) -> Unit,
    onOpenSubject: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: CollectionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = Spacing.contentMaxWidth).fillMaxSize()) {
            ScreenHeader("Collections") { SettingsButton(onOpenSettings) }
            if (!state.loaded) return@Column
            LazyColumn(contentPadding = PaddingValues(bottom = Spacing.xl)) {
                fun shelves(title: String, shelves: List<Shelf>) {
                    heading(title)
                    items(shelves, key = { it.name }) { shelf ->
                        CollectionRow(shelf.icon(), shelf.label, state.counts[shelf] ?: 0) { onOpenShelf(shelf) }
                    }
                }
                shelves("Thoughts", Shelf.entries.filter { it.type != null })
                shelves("Lists", Shelf.entries.filter { it.action != null })

                fun subjects(title: String, kind: TagKind, icon: ImageVector, hint: String) {
                    heading(title)
                    val matching = state.subjects.filter { it.kind == kind }
                    if (matching.isEmpty()) {
                        item(key = "$title-hint") {
                            Text(
                                hint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = Spacing.gutter, vertical = Spacing.s),
                            )
                        }
                    }
                    items(matching, key = { "$title-${it.name}" }) { subject ->
                        CollectionRow(icon, tagLabel(subject.name), subject.count) { onOpenSubject(subject.name) }
                    }
                }
                subjects("People", TagKind.PERSON, Icons.Rounded.Person, "Write @name, or something like “call John Doe”.")
                subjects("Projects", TagKind.PROJECT, Icons.Rounded.Work, "Write “project Atlas” or “Project: kitchen”.")
            }
        }
    }
}

private fun LazyListScope.heading(title: String) = item(key = title) {
    SectionLabel(title, Modifier.padding(start = Spacing.gutter, end = Spacing.gutter, top = Spacing.l, bottom = Spacing.s))
}

@Composable
private fun CollectionRow(icon: ImageVector, label: String, count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = Spacing.gutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(Spacing.m),
    ) {
        Icon(icon, contentDescription = null, tint = if (count > 0) colors.onSurface else colors.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text("$count", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
    }
}
