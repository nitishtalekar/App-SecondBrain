package app.secondbrain.ingest

import app.secondbrain.data.db.ItemEntity
import app.secondbrain.data.encodeTags
import app.secondbrain.tagging.ItemAction
import app.secondbrain.tagging.ItemType
import app.secondbrain.tagging.Tag
import app.secondbrain.tagging.TagEngine
import app.secondbrain.tagging.TagInput
import app.secondbrain.tagging.TagKind
import app.secondbrain.tagging.normalizeTag
import java.util.UUID

/** A post waiting for the user's confirmation. Nothing here is saved yet. */
data class Draft(
    val key: String,
    val type: ItemType,
    val body: String = "",
    val url: String? = null,
    /** The photos of this post; the first is its cover. */
    val imagePaths: List<String> = emptyList(),
    val ocrText: String? = null,
    /** The important part of [ocrText], which the user may correct. Null when nothing was read. */
    val photoText: String? = null,
    val imageLabels: List<String> = emptyList(),
    val meta: LinkMetadata? = null,
    /** Everything suggested, plus anything the user typed in. */
    val tags: List<Tag> = emptyList(),
    /** Names the user switched off; they will not be saved. */
    val removed: Set<String> = emptySet(),
    val action: ItemAction? = null,
    /** True once the user picked (or cleared) the action, so re-tagging leaves it alone. */
    val actionChosen: Boolean = false,
    val done: Boolean = false,
    /** The page or photo couldn't be read; try again after saving. */
    val needsAnalysis: Boolean = false,
    val createdAt: Long,
) {
    val keptTags: List<Tag> get() = tags.filter { it.name !in removed }

    val canSave: Boolean get() = type != ItemType.TEXT || body.isNotBlank()

    fun tagInput() = TagInput(
        type = type,
        text = body,
        url = url,
        pageTitle = meta?.title,
        pageDescription = meta?.description,
        pageKeywords = meta?.keywords,
        siteName = meta?.siteName,
        ocrText = photoText?.takeIf { it.isNotBlank() },
        imageLabels = imageLabels,
        createdAt = createdAt,
    )

    /** Derives suggestions again, keeping the user's own tags and choices. */
    fun retagged(engine: TagEngine): Draft {
        val result = engine.tag(tagInput())
        val typed = tags.filter { it.why == TYPED }
        return copy(
            tags = (typed + result.tags).distinctBy { it.name }.sortedBy { it.kind.ordinal },
            action = if (actionChosen) action else result.action,
        )
    }

    fun toggleTag(name: String): Draft = copy(removed = if (name in removed) removed - name else removed + name)

    fun addTags(names: List<String>): Draft {
        val clean = names.map(::normalizeTag).filter { it.isNotEmpty() }.distinct()
        val have = tags.map { it.name }.toSet()
        val added = clean.filter { it !in have }.map { Tag(it, TagKind.MINE, TYPED) }
        return copy(tags = (tags + added).sortedBy { it.kind.ordinal }, removed = removed - clean.toSet())
    }

    fun choose(action: ItemAction?): Draft = copy(action = action, actionChosen = true, done = done && action != null)

    fun toItem(now: Long) = ItemEntity(
        type = type,
        body = body.trim(),
        url = url,
        imagePath = imagePaths.firstOrNull(),
        morePhotos = imagePaths.drop(1).joinToString("\n"),
        ocrText = ocrText,
        photoText = photoText?.trim(),
        imageLabels = imageLabels.joinToString(",").ifEmpty { null },
        linkTitle = meta?.title,
        linkDescription = meta?.description,
        linkSiteName = meta?.siteName,
        linkKeywords = meta?.keywords,
        linkImageUrl = meta?.imageUrl,
        tagsJson = encodeTags(keptTags),
        removedTags = removed.joinToString(","),
        action = action,
        completedAt = now.takeIf { done && action != null },
        needsAnalysis = needsAnalysis,
        taggerVersion = TagEngine.VERSION,
        createdAt = createdAt,
        updatedAt = now,
    )

    companion object {
        const val TYPED = "Added by you"
    }
}

/** What was read from a capture, turned into the post to review. Pure, so it is easy to test. */
object DraftAssembler {

    fun assemble(
        text: String,
        imagePaths: List<String>,
        analysis: ImageAnalysis?,
        meta: LinkMetadata?,
        engine: TagEngine,
        now: Long,
        newKey: () -> String = { UUID.randomUUID().toString() },
    ): List<Draft> {
        val written = text.trim()
        val draft = if (imagePaths.isNotEmpty()) {
            // Note, photos and the words in them are one post.
            Draft(
                key = newKey(),
                type = ItemType.IMAGE,
                body = written,
                imagePaths = imagePaths,
                ocrText = analysis?.text,
                photoText = analysis?.keyText?.takeIf { analysis.text != null },
                imageLabels = analysis?.labels.orEmpty(),
                needsAnalysis = analysis == null || analysis.failed,
                createdAt = now,
            )
        } else {
            val parsed = LinkParser.parse(written)
            when {
                parsed.url != null -> Draft(
                    key = newKey(), type = ItemType.LINK, body = parsed.note, url = parsed.url,
                    meta = meta, needsAnalysis = meta == null, createdAt = now,
                )
                parsed.note.isNotBlank() -> Draft(key = newKey(), type = ItemType.TEXT, body = parsed.note, createdAt = now)
                else -> null
            }
        }
        return listOfNotNull(draft?.retagged(engine))
    }
}
