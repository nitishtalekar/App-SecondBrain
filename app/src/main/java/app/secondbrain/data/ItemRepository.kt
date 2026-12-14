package app.secondbrain.data

import app.secondbrain.data.db.ItemDao
import app.secondbrain.data.db.ItemEntity
import app.secondbrain.ingest.Draft
import app.secondbrain.ingest.DraftAssembler
import app.secondbrain.ingest.ThoughtSplitter
import app.secondbrain.ingest.ImageAnalysis
import app.secondbrain.ingest.ImageAnalyzer
import app.secondbrain.ingest.ImageStore
import app.secondbrain.ingest.LinkMetadataFetcher
import app.secondbrain.ingest.LinkParser
import app.secondbrain.tagging.ItemAction
import app.secondbrain.tagging.ItemType
import app.secondbrain.tagging.TagEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** The most photos one post holds. */
const val MAX_PHOTOS = 10

@Singleton
class ItemRepository @Inject constructor(
    private val dao: ItemDao,
    private val rules: TagRulesRepository,
    private val images: ImageStore,
    private val analyzer: ImageAnalyzer,
    private val links: LinkMetadataFetcher,
) {
    /** Serialises read-modify-write so background work never overwrites a tap. */
    private val writes = Mutex()

    val entries: Flow<List<Entry>> = dao.observeAll()
        .map { rows -> rows.map { Entry(it) } }
        .flowOn(Dispatchers.Default)

    /** Page reading carries on after the screen that saved the link has gone. */
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Saves typed or shared words straight away, with no review. With [split], each thought becomes
     * its own item. Links are saved first and their pages read afterwards.
     */
    suspend fun capture(text: String, split: Boolean): List<Long> {
        val pieces = if (split) ThoughtSplitter.split(text) else listOf(text)
        val engine = rules.engine()
        val now = System.currentTimeMillis()
        val group = UUID.randomUUID().toString().takeIf { pieces.size > 1 }
        // A millisecond apart, so they keep the order they were written in.
        val drafts = pieces.flatMapIndexed { index, piece ->
            DraftAssembler.assemble(piece, emptyList(), null, null, engine, now + index)
        }
        val ids = dao.insertAll(drafts.map { it.toItem(now).copy(groupId = group) })
        val unread = ids.zip(drafts).filter { it.second.needsAnalysis }.map { it.first }
        if (unread.isNotEmpty()) background.launch { unread.forEach { analyse(it, firstRead = true) } }
        return ids
    }

    suspend fun setPinned(id: Long, pinned: Boolean) = change(id) {
        it.copy(pinnedAt = if (pinned) System.currentTimeMillis() else null)
    }

    /** Folds [otherId] into [id]. False if they can't be one post, and then nothing changes. */
    suspend fun merge(id: Long, otherId: Long): Boolean = writes.withLock {
        val kept = dao.get(id)
        val other = dao.get(otherId)
        if (kept == null || other == null || id == otherId || kept.photos.size + other.photos.size > MAX_PHOTOS) {
            false
        } else {
            dao.replace(kept.mergedWith(other).copy(updatedAt = System.currentTimeMillis()), otherId)
            true
        }
    }

    /** Saves the posts the user confirmed. */
    suspend fun add(drafts: List<Draft>): List<Long> =
        dao.insertAll(drafts.map { it.toItem(System.currentTimeMillis()) })

    suspend fun setCompleted(id: Long, completed: Boolean) = change(id) {
        it.copy(completedAt = if (completed) System.currentTimeMillis() else null)
    }

    suspend fun setAction(id: Long, action: ItemAction?) = change(id) {
        if (it.action == action) it else it.copy(action = action, completedAt = null)
    }

    suspend fun addTags(id: Long, names: List<String>) = change(id) { it.withUserTags(names) }

    suspend fun removeTag(id: Long, name: String) = change(id) { it.withoutTag(name) }

    suspend fun edit(id: Long, title: String?, body: String, url: String?, photoText: String?) {
        val engine = rules.engine()
        var refetch = false
        change(id) { current ->
            val cleanUrl = url?.trim()?.takeIf { it.isNotEmpty() }?.let(LinkParser::normalize)
            refetch = current.type == ItemType.LINK && cleanUrl != null && cleanUrl != current.url
            var next = current.copy(title = title?.trim()?.takeIf { it.isNotEmpty() }, body = body.trim())
            // Null means the editor didn't offer it.
            if (photoText != null && photoText.trim() != current.shownPhotoText.orEmpty()) {
                next = next.copy(photoText = photoText.trim())
            }
            if (refetch) {
                // The old page's details no longer describe this link.
                next = next.copy(
                    url = cleanUrl, linkTitle = null, linkDescription = null, linkSiteName = null,
                    linkKeywords = null, linkImageUrl = null, needsAnalysis = true,
                )
            }
            next.retaggedForNewContent(engine.tag(next.tagInput()).tags)
        }
        if (refetch) analyse(id)
    }

    suspend fun delete(id: Long) = withContext(NonCancellable) {
        writes.withLock {
            val current = dao.get(id) ?: return@withLock
            dao.delete(id)
            current.photos.forEach { if (dao.countImageUses(it) == 0) images.delete(it) }
        }
    }

    /** Reads a page or photo that couldn't be read before, and adds whatever tags it yields. */
    suspend fun analyse(id: Long, firstRead: Boolean = false) {
        val engine = rules.engine()
        val start = dao.get(id) ?: return
        try {
            if (start.type == ItemType.LINK && start.url != null) {
                val meta = links.fetch(start.url)
                change(id) { current ->
                    if (current.url != start.url) return@change current
                    val next = current.copy(
                        linkTitle = meta.title, linkDescription = meta.description, linkSiteName = meta.siteName,
                        linkKeywords = meta.keywords, linkImageUrl = meta.imageUrl, needsAnalysis = false,
                    )
                    // Guesses made from the address give way to what the page says.
                    val tags = decodeTags(next.tagsJson).filter { it.why != TagEngine.FROM_ADDRESS }
                    val result = engine.tag(next.tagInput())
                    next.copy(
                        tagsJson = encodeTags(tags),
                        action = next.action ?: result.action.takeIf { firstRead },
                    ).withAutoTags(result.tags)
                }
            } else if (start.type == ItemType.IMAGE && start.imagePath != null) {
                val analysis = ImageAnalysis.combine(start.photos.map { analyzer.analyze(it) })
                change(id) { current ->
                    val next = current.copy(
                        ocrText = analysis.text ?: current.ocrText,
                        // Older captures put the words in a post of their own; don't repeat them here.
                        photoText = current.photoText
                            ?: if (current.groupId != null) "" else analysis.keyText.takeIf { analysis.text != null },
                        imageLabels = analysis.labels.joinToString(",").ifEmpty { current.imageLabels },
                        needsAnalysis = analysis.failed,
                    )
                    next.withAutoTags(engine.tag(next.tagInput()).tags)
                }
            } else {
                change(id) { it.copy(needsAnalysis = false) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Still offline or unreadable. It stays flagged and is retried on a later launch.
        }
    }

    /** Startup housekeeping: tag anything from the folder era, then retry unread pages and photos. */
    suspend fun catchUp() = withContext(Dispatchers.Default) {
        val engine = rules.engine()
        dao.getTaggedBefore(TagEngine.VERSION).forEach { id ->
            change(id) {
                // Only never-tagged items get everything; a cleared action must not come back.
                if (it.taggerVersion == 0) it.migrated(engine, System.currentTimeMillis())
                else it.withDetected(engine.tag(it.tagInput()).tags).copy(taggerVersion = TagEngine.VERSION)
            }
        }
        dao.getNeedingAnalysis().forEach { analyse(it.id) }
    }

    /** Applies current rules to everything, only ever adding tags. Returns how many items gained some. */
    suspend fun retagAll(): Int = withContext(Dispatchers.Default) {
        val engine = rules.engine()
        var changed = 0
        dao.getAll().forEach { item ->
            change(item.id) { current ->
                current.withAutoTags(engine.tag(current.tagInput()).tags)
                    .also { if (it.tagsJson != current.tagsJson) changed++ }
            }
        }
        changed
    }

    private suspend fun change(id: Long, transform: (ItemEntity) -> ItemEntity) {
        writes.withLock {
            val current = dao.get(id) ?: return
            val next = transform(current)
            if (next != current) dao.update(next.copy(updatedAt = System.currentTimeMillis()))
        }
    }
}
