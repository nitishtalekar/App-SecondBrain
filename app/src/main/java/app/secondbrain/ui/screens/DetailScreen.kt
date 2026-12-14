package app.secondbrain.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.secondbrain.data.Entry
import app.secondbrain.data.MAX_PHOTOS
import app.secondbrain.data.labelList
import app.secondbrain.data.shownPhotoText
import app.secondbrain.tagging.ItemType
import app.secondbrain.tagging.TagKind
import app.secondbrain.tagging.Text as TextTools
import app.secondbrain.tagging.tagLabel
import app.secondbrain.ui.DetailViewModel
import app.secondbrain.ui.components.AddTagDialog
import app.secondbrain.ui.components.SectionLabel
import app.secondbrain.ui.components.icon
import app.secondbrain.ui.theme.Spacing
import coil.compose.AsyncImage
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Just the thing itself. If it is waiting on the user there is one button to complete it; tags,
 * facts, editing and deletion live under Advanced.
 */
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenItem: (Long) -> Unit,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(ui.gone) { if (ui.gone) onBack() }
    val entry = ui.entry ?: return
    val mergeFailed by viewModel.mergeFailed.collectAsStateWithLifecycle()
    var merging by rememberSaveable { mutableStateOf(false) }

    var advanced by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }

    if (editing) {
        Editor(
            entry,
            onClose = { editing = false },
            onSave = { title, body, url, photoText -> viewModel.save(title, body, url, photoText); editing = false },
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Box(Modifier.weight(1f))
            IconButton(onClick = { viewModel.setPinned(!entry.pinned) }) {
                Icon(
                    if (entry.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (entry.pinned) "Unpin" else "Pin to top",
                )
            }
            IconButton(onClick = { advanced = true }) { Icon(Icons.Rounded.Tune, contentDescription = "Advanced") }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = Spacing.contentMaxWidth)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.gutter)
                    .padding(bottom = Spacing.xl),
                verticalArrangement = spacedBy(Spacing.m),
            ) {
                Content(entry)
                if (ui.similar.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(top = Spacing.s), color = MaterialTheme.colorScheme.outlineVariant)
                    SectionLabel("Related")
                    Column { ui.similar.forEach { other -> OtherRow(other) { onOpenItem(other.id) } } }
                }
            }
        }
        entry.item.action?.let { action ->
            val button = Modifier
                .widthIn(max = Spacing.contentMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = Spacing.gutter, vertical = 12.dp)
                .height(52.dp)
                .align(Alignment.CenterHorizontally)
            if (entry.done) {
                FilledTonalButton(onClick = { viewModel.setCompleted(false) }, modifier = button) {
                    Text("${action.completed}. Undo")
                }
            } else {
                Button(onClick = { viewModel.setCompleted(true) }, modifier = button) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Text(action.verb, Modifier.padding(start = Spacing.s))
                }
            }
        }
    }

    if (advanced) {
        AdvancedSheet(
            entry = entry,
            related = ui.related,
            viewModel = viewModel,
            onDismiss = { advanced = false },
            onEdit = { advanced = false; editing = true },
            onOpenTag = { advanced = false; onOpenTag(it) },
            onOpenItem = { advanced = false; onOpenItem(it) },
            onMerge = { advanced = false; merging = true },
        )
    }
    if (merging) {
        MergeDialog(ui.others, onDismiss = { merging = false }) { merging = false; viewModel.merge(it) }
    }
    if (mergeFailed) {
        AlertDialog(
            onDismissRequest = viewModel::dismissMergeFailed,
            title = { Text("Couldn't merge these") },
            text = { Text("One post holds at most $MAX_PHOTOS photos.") },
            confirmButton = { TextButton(onClick = viewModel::dismissMergeFailed) { Text("OK") } },
        )
    }
}

@Composable
private fun OtherRow(other: Entry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(12.dp),
    ) {
        Icon(other.item.type.icon(), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(other.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Pick another item to fold into this one, then confirm: it can't be taken apart again. */
@Composable
private fun MergeDialog(others: List<Entry>, onDismiss: () -> Unit, onMerge: (Long) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    val picked = others.firstOrNull { it.id == chosen }
    if (picked != null) {
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text("Merge these two?") },
            text = { Text("“${picked.title.take(80)}” moves into this item. They can't be separated afterwards.") },
            confirmButton = { TextButton(onClick = { onMerge(picked.id) }) { Text("Merge") } },
            dismissButton = { TextButton(onClick = { chosen = null }) { Text("Back") } },
        )
        return
    }
    val shown = others.filter { other ->
        query.isBlank() || other.title.contains(query, ignoreCase = true) || other.item.body.contains(query, ignoreCase = true)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Merge with") },
        text = {
            Column(verticalArrangement = spacedBy(Spacing.s)) {
                TextField(query, { query = it }, singleLine = true, placeholder = { Text("Find an item") })
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(shown, key = { it.id }) { other -> OtherRow(other) { chosen = other.id } }
                }
                if (shown.isEmpty()) Text("Nothing to merge with.")
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Content(entry: Entry) {
    val item = entry.item
    val uriHandler = LocalUriHandler.current
    val photos = item.photos
    if (item.type == ItemType.IMAGE && photos.isNotEmpty()) Photos(photos, entry.title)
    val heading = item.title?.takeIf { it.isNotBlank() }
        ?: if (item.type == ItemType.LINK) item.linkTitle?.takeIf { it.isNotBlank() } else null
    if (heading != null) {
        Text(heading, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    }
    if (item.body.isNotBlank()) {
        SelectionContainer {
            // A short single thought gets to be large.
            val brief = item.type == ItemType.TEXT && item.body.length < 120 && '\n' !in item.body
            val style = if (brief) MaterialTheme.typography.headlineSmall
            else MaterialTheme.typography.bodyLarge
            Text(item.body, style = style)
        }
    }
    item.shownPhotoText?.takeIf { item.type == ItemType.IMAGE }?.let { read ->
        Column(verticalArrangement = spacedBy(Spacing.xs)) {
            SectionLabel(if (photos.size > 1) "From the photos" else "From the photo")
            SelectionContainer { Text(read, style = MaterialTheme.typography.bodyLarge) }
        }
    }
    if (item.type == ItemType.LINK && item.url != null) {
        // A page with no app to open it must not crash the screen.
        OutlinedButton(onClick = { runCatching { uriHandler.openUri(item.url) } }) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, Modifier.size(18.dp))
            Text(
                "Open ${TextTools.hostOf(item.url) ?: "link"}",
                Modifier.padding(start = Spacing.s),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One photo keeps its own shape; several are swiped through in a square frame. */
@Composable
private fun Photos(paths: List<String>, description: String) {
    if (paths.size == 1) {
        AsyncImage(
            model = File(paths.single()),
            contentDescription = description,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large),
        )
        return
    }
    val pager = rememberPagerState { paths.size }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = spacedBy(Spacing.xs)) {
        HorizontalPager(pager, pageSpacing = Spacing.s, modifier = Modifier.fillMaxWidth().aspectRatio(1f)) { page ->
            AsyncImage(
                model = File(paths[page]),
                contentDescription = "Photo ${page + 1} of ${paths.size}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.large),
            )
        }
        Text(
            "${pager.currentPage + 1} of ${paths.size}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AdvancedSheet(
    entry: Entry,
    related: List<Entry>,
    viewModel: DetailViewModel,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenItem: (Long) -> Unit,
    onMerge: () -> Unit,
) {
    val item = entry.item
    val colors = MaterialTheme.colorScheme
    var addingTag by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var showWhy by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.gutter)
                .padding(bottom = Spacing.l)
                .navigationBarsPadding(),
            verticalArrangement = spacedBy(12.dp),
        ) {
            SectionLabel("Tags")
            FlowRow(horizontalArrangement = spacedBy(Spacing.s)) {
                entry.tags.forEach { tag ->
                    SavedTagChip(
                        name = tagLabel(tag.name),
                        mine = tag.kind == TagKind.MINE,
                        onOpen = { onOpenTag(tag.name) },
                        onRemove = { viewModel.removeTag(tag.name) },
                    )
                }
                AssistChip(
                    onClick = { addingTag = true },
                    label = { Text("Add tag") },
                    leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                )
            }
            val reasons = entry.tags.filter { it.why != null }
            if (reasons.isNotEmpty()) {
                TextButton(onClick = { showWhy = !showWhy }) { Text(if (showWhy) "Hide reasons" else "Why these tags?") }
                if (showWhy) reasons.forEach { Fact(tagLabel(it.name), it.why!!) }
            }

            HorizontalDivider(color = colors.outlineVariant)
            SectionLabel("Is it waiting on you?")
            ActionChips(item.action) { viewModel.setAction(it) }

            if (related.isNotEmpty()) {
                HorizontalDivider(color = colors.outlineVariant)
                SectionLabel("Saved together")
                related.forEach { other -> OtherRow(other) { onOpenItem(other.id) } }
            }

            HorizontalDivider(color = colors.outlineVariant)
            SectionLabel("Details")
            Fact("Saved", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.createdAt)))
            item.completedAt?.let {
                Fact(item.action?.completed ?: "Done", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)))
            }
            item.url?.let { Fact("Address", it) }
            item.linkSiteName?.takeIf { it.isNotBlank() }?.let { Fact("Site", it) }
            item.linkDescription?.takeIf { it.isNotBlank() }?.let { Fact("About", it) }
            item.ocrText?.takeIf { it.isNotBlank() }?.let { Fact("All text in photo", it) }
            if (item.labelList().isNotEmpty()) Fact("Looks like", item.labelList().joinToString(", "))
            if (item.needsAnalysis) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (item.type == ItemType.LINK) "The page hasn't loaded yet." else "The photo hasn't been fully read.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.retry() }) { Text("Try again") }
                }
            }

            HorizontalDivider(color = colors.outlineVariant)
            OutlinedButton(onClick = onMerge, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Rounded.CallMerge, contentDescription = null, Modifier.size(18.dp))
                Text("Merge with another", Modifier.padding(start = Spacing.s))
            }
            Row(horizontalArrangement = spacedBy(Spacing.s)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, Modifier.size(18.dp))
                    Text("Edit", Modifier.padding(start = Spacing.s))
                }
                OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, Modifier.size(18.dp), tint = colors.error)
                    Text("Delete", Modifier.padding(start = Spacing.s), color = colors.error)
                }
            }
        }
    }
    if (addingTag) {
        AddTagDialog(onDismiss = { addingTag = false }) { viewModel.addTags(it); addingTag = false }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this?") },
            text = {
                Text(
                    if (item.type == ItemType.IMAGE) "Its photos are removed from Second Brain. This can't be undone."
                    else "It is removed from this device. This can't be undone.",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDismiss(); viewModel.delete() }) { Text("Delete", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/**
 * A tag with two jobs: the name searches for it, the cross removes it. It looks like a 32dp chip,
 * but each job has its own 48dp target so a near miss on the cross doesn't leave the screen.
 */
@Composable
private fun SavedTagChip(name: String, mine: Boolean, onOpen: () -> Unit, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val content = if (mine) colors.onSecondaryContainer else colors.onSurfaceVariant
    val shape = MaterialTheme.shapes.small
    Box {
        Box(
            Modifier
                .matchParentSize()
                .padding(vertical = 8.dp)
                .then(
                    if (mine) Modifier.background(colors.secondaryContainer, shape)
                    else Modifier.border(1.dp, colors.outlineVariant, shape),
                ),
        )
        Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxHeight()
                    .widthIn(min = 48.dp)
                    .clip(shape)
                    .clickable(onClickLabel = "Show in Library", role = Role.Button, onClick = onOpen)
                    .padding(start = 12.dp, end = Spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(name, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove tag $name", tint = content, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Editor(entry: Entry, onClose: () -> Unit, onSave: (String?, String, String?, String?) -> Unit) {
    val item = entry.item
    var title by rememberSaveable { mutableStateOf(item.title.orEmpty()) }
    var body by rememberSaveable { mutableStateOf(item.body) }
    var url by rememberSaveable { mutableStateOf(item.url.orEmpty()) }
    var photoText by rememberSaveable { mutableStateOf(item.shownPhotoText.orEmpty()) }
    val hasPhotoText = item.type == ItemType.IMAGE && !item.ocrText.isNullOrBlank()
    val colors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    )
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Discard changes") }
            Text("Edit", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(
                onClick = { onSave(title, body, url.takeIf { item.type == ItemType.LINK }, photoText.takeIf { hasPhotoText }) },
                enabled = item.type != ItemType.TEXT || body.isNotBlank(),
            ) { Text("Save") }
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.gutter, vertical = Spacing.s),
            verticalArrangement = spacedBy(Spacing.m),
        ) {
            TextField(title, { title = it }, label = { Text("Title (optional)") }, singleLine = true, colors = colors, modifier = Modifier.fillMaxWidth())
            if (item.type == ItemType.LINK) {
                TextField(url, { url = it }, label = { Text("Link") }, singleLine = true, colors = colors, modifier = Modifier.fillMaxWidth())
            }
            TextField(
                body, { body = it },
                label = { Text(if (item.type == ItemType.TEXT) "Note" else "Note (optional)") },
                minLines = if (hasPhotoText) 3 else 6, colors = colors, modifier = Modifier.fillMaxWidth(),
            )
            if (hasPhotoText) {
                TextField(
                    photoText, { photoText = it },
                    label = { Text("Text from the photo") },
                    minLines = 3, colors = colors, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
