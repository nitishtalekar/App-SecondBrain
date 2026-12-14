package app.secondbrain.ui

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.secondbrain.data.ItemRepository
import app.secondbrain.data.MAX_PHOTOS
import app.secondbrain.data.SettingsRepository
import app.secondbrain.ingest.ThoughtSplitter
import app.secondbrain.data.TagRulesRepository
import app.secondbrain.ingest.Draft
import app.secondbrain.ingest.DraftBuilder
import app.secondbrain.ingest.ImageStore
import app.secondbrain.tagging.ItemAction
import app.secondbrain.tagging.TagEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What to take back, and the words to hand back with it. */
data class Undo(val ids: List<Long>, val text: String)

/** A passing message, with what it offers to do. */
data class Notice(val text: String, val undo: Undo? = null, val canView: Boolean = false)

data class AddUiState(
    val text: String = "",
    val imagePaths: List<String> = emptyList(),
    val importing: Boolean = false,
    val analysing: Boolean = false,
    /** Non-empty while the user is reviewing. */
    val drafts: List<Draft> = emptyList(),
    val saving: Boolean = false,
    /** Save each line or sentence as its own item. */
    val split: Boolean = false,
) {
    /** How many items the written words would make. */
    val thoughts: Int get() = if (imagePaths.isEmpty()) ThoughtSplitter.split(text).size else 1
    val reviewing: Boolean get() = drafts.isNotEmpty()
    val canAnalyse: Boolean get() = !importing && !analysing && (text.isNotBlank() || imagePaths.isNotEmpty())
    val photoSpace: Int get() = MAX_PHOTOS - imagePaths.size
    val savable: List<Draft> get() = drafts.filter { it.canSave }
}

/**
 * Words are saved the moment they are sent, and can be undone. Photos are reviewed first, because
 * reading them can go wrong. The typed text and attached photos survive the app being killed in the
 * background.
 */
@HiltViewModel
class AddViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val builder: DraftBuilder,
    private val items: ItemRepository,
    private val images: ImageStore,
    private val rules: TagRulesRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AddUiState(text = saved[TEXT] ?: "", imagePaths = saved.get<ArrayList<String>>(IMAGES).orEmpty()))
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.splitThoughts.collect { split -> _state.update { it.copy(split = split) } }
        }
    }

    fun setSplit(split: Boolean) {
        viewModelScope.launch { settings.setSplitThoughts(split) }
    }

    private val _messages = Channel<Notice>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val _shared = Channel<Unit>(Channel.CONFLATED)
    /** Fires when something arrives from another app, so the Add tab can come forward. */
    val shared = _shared.receiveAsFlow()

    private var analysis: Job? = null
    private val retagging = HashMap<String, Job>()

    fun newCaptureTarget() = images.newCaptureTarget()

    fun setText(text: String) {
        saved[TEXT] = text
        _state.update { it.copy(text = text) }
    }

    fun attach(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(importing = true) }
            importAll(uris)
            _state.update { it.copy(importing = false) }
        }
    }

    fun removeImage(path: String) = setImages(_state.value.imagePaths - path)

    fun share(text: String, shared: List<Uri>) {
        if (text.isBlank() && shared.isEmpty()) return
        _shared.trySend(Unit)
        // Shared words are saved as they are, leaving anything half written alone.
        if (shared.isEmpty()) {
            viewModelScope.launch { save(text, split = false) }
            return
        }
        analysis?.cancel()
        _state.update { it.copy(drafts = emptyList(), analysing = false, importing = shared.isNotEmpty()) }
        setText(text)
        setImages(emptyList())
        viewModelScope.launch {
            importAll(shared)
            _state.update { it.copy(importing = false) }
            analyse()
        }
    }

    /** Saves words at once; photos go to review. */
    fun send() {
        val current = _state.value
        if (current.imagePaths.isNotEmpty()) return analyse()
        if (!current.canAnalyse || current.saving) return
        _state.update { it.copy(saving = true) }
        // Clear the box first so the next thought can be started straight away.
        setText("")
        viewModelScope.launch {
            save(current.text, current.split)
            _state.update { it.copy(saving = false) }
        }
    }

    private suspend fun save(text: String, split: Boolean) {
        val ids = runCatching { items.capture(text, split) }.getOrNull()
        if (ids == null) {
            // Put the words back so nothing is lost.
            if (_state.value.text.isBlank()) setText(text)
            _messages.send(Notice("Couldn't save that. Try again."))
        } else if (ids.isNotEmpty()) {
            _messages.send(Notice(savedMessage(ids.size), undo = Undo(ids, text)))
        }
    }

    fun undo(undo: Undo) {
        viewModelScope.launch {
            undo.ids.forEach { items.delete(it) }
            if (_state.value.text.isBlank()) setText(undo.text)
        }
    }

    private fun savedMessage(count: Int) = if (count == 1) "Saved to your brain" else "Saved $count items to your brain"

    /** Reads the capture and shows the posts it would become. */
    fun analyse() {
        val current = _state.value
        if (!current.canAnalyse) return
        analysis = viewModelScope.launch {
            _state.update { it.copy(analysing = true) }
            try {
                val drafts = builder.build(current.text, current.imagePaths)
                _state.update { it.copy(drafts = drafts, analysing = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(analysing = false) }
                _messages.send(Notice("Couldn't read that. Try again."))
            }
        }
    }

    fun cancelAnalysis() {
        analysis?.cancel()
        _state.update { it.copy(analysing = false) }
    }

    /** Leaves review with the capture still in the composer. */
    fun backToCompose() = _state.update { it.copy(drafts = emptyList()) }

    fun toggleTag(key: String, tag: String) = change(key) { it.toggleTag(tag) }
    fun addTags(key: String, names: List<String>) = change(key) { it.addTags(names) }
    fun chooseAction(key: String, action: ItemAction?) = change(key) { it.choose(action) }
    fun setDone(key: String, done: Boolean) = change(key) { it.copy(done = done) }

    /** Corrected text (usually from a photo) gets fresh tags once typing pauses. */
    fun setBody(key: String, body: String) = rewrite(key) { it.copy(body = body) }

    fun setPhotoText(key: String, text: String) = rewrite(key) { it.copy(photoText = text) }

    private fun rewrite(key: String, transform: (Draft) -> Draft) {
        change(key, transform)
        retagging[key]?.cancel()
        retagging[key] = viewModelScope.launch {
            delay(RETAG_DELAY)
            val engine: TagEngine = rules.engine()
            change(key) { it.retagged(engine) }
        }
    }

    fun removeDraft(key: String) = _state.update { it.copy(drafts = it.drafts.filter { d -> d.key != key }) }

    /** Empties the composer and throws away anything not saved. */
    fun discard() {
        analysis?.cancel()
        setText("")
        setImages(emptyList())
        _state.value = AddUiState(split = _state.value.split)
    }

    fun confirm() {
        val current = _state.value
        val posts = current.savable
        if (posts.isEmpty() || current.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = runCatching {
                // Text edited a moment ago may not have been re-tagged yet.
                val engine = rules.engine()
                items.add(posts.map { draft -> if (retagging[draft.key]?.isActive == true) draft.retagged(engine) else draft })
            }
            if (result.isFailure) {
                _state.update { it.copy(saving = false) }
                _messages.send(Notice("Couldn't save that. Try again."))
                return@launch
            }
            // A post that was removed leaves its files behind.
            val kept = posts.flatMap { it.imagePaths }.toSet()
            current.imagePaths.filter { it !in kept }.forEach(images::delete)
            saved[TEXT] = ""
            saved[IMAGES] = null
            _state.value = AddUiState(split = _state.value.split)
            _messages.send(Notice(savedMessage(posts.size), canView = true))
        }
    }

    /** Adds as many as the post has room for, one at a time so their order is kept. */
    private suspend fun importAll(uris: List<Uri>) {
        var failed = false
        for (uri in uris.take(_state.value.photoSpace)) {
            val path = runCatching { images.import(uri) }.getOrNull()
            if (path == null) failed = true else setImages(_state.value.imagePaths + path)
        }
        if (failed) _messages.send(Notice("Couldn't open that photo"))
        else if (_state.value.photoSpace == 0 && uris.size > MAX_PHOTOS) _messages.send(Notice("A post holds $MAX_PHOTOS photos"))
    }

    /** The composer owns its photo files until the post is saved; dropping one deletes it. */
    private fun setImages(paths: List<String>) {
        _state.value.imagePaths.filter { it !in paths }.forEach(images::delete)
        saved[IMAGES] = ArrayList(paths)
        _state.update { it.copy(imagePaths = paths) }
    }

    private fun change(key: String, transform: (Draft) -> Draft) = _state.update { state ->
        state.copy(drafts = state.drafts.map { if (it.key == key) transform(it) else it })
    }

    private companion object {
        const val TEXT = "draft_text"
        const val IMAGES = "draft_images"
        const val RETAG_DELAY = 500L
    }
}
