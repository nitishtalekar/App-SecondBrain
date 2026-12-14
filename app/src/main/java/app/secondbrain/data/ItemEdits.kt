package app.secondbrain.data

import app.secondbrain.data.db.ItemEntity
import app.secondbrain.tagging.ItemType
import app.secondbrain.tagging.Tag
import app.secondbrain.tagging.TagEngine
import app.secondbrain.tagging.TagKind
import app.secondbrain.tagging.normalizeTag

/*
 * Pure rules for changing an item. The shared principle: what the user did by hand always beats
 * what automatic tagging would do.
 */

/** Adds newly derived tags, never touching existing ones and never reviving a removed one. */
fun ItemEntity.withAutoTags(fresh: List<Tag>): ItemEntity {
    val current = decodeTags(tagsJson)
    val have = current.map { it.name }.toSet()
    val removed = removedTagSet()
    val added = fresh.filter { it.name !in have && it.name !in removed }
    return copy(tagsJson = encodeTags((current + added).sortedBy { it.kind.ordinal }))
}

/** After the content changes, automatic tags are derived again and the user's own tags are kept. */
fun ItemEntity.retaggedForNewContent(fresh: List<Tag>): ItemEntity {
    val mine = decodeTags(tagsJson).filter { it.kind == TagKind.MINE }
    return copy(tagsJson = encodeTags(mine)).withAutoTags(fresh)
}

fun ItemEntity.withUserTags(names: List<String>): ItemEntity {
    val clean = names.map(::normalizeTag).filter { it.isNotEmpty() }.distinct()
    val current = decodeTags(tagsJson)
    val have = current.map { it.name }.toSet()
    val added = clean.filter { it !in have }.map { Tag(it, TagKind.MINE, "Added by you") }
    return copy(
        tagsJson = encodeTags((current + added).sortedBy { it.kind.ordinal }),
        removedTags = (removedTagSet() - clean.toSet()).joinToString(","),
    )
}

fun ItemEntity.withoutTag(name: String): ItemEntity = copy(
    tagsJson = encodeTags(decodeTags(tagsJson).filter { it.name != name }),
    removedTags = (removedTagSet() + name).joinToString(","),
)

/**
 * Adds the kinds of thought, people and projects found in an already saved item, without touching
 * anything else. A word that was only a keyword is promoted.
 */
fun ItemEntity.withDetected(fresh: List<Tag>): ItemEntity {
    val removed = removedTagSet()
    val current = decodeTags(tagsJson)
    val mine = current.filter { it.kind == TagKind.MINE }.map { it.name }.toSet()
    val found = fresh.filter { it.kind in DETECTED && it.name !in removed && it.name !in mine }
    val names = found.map { it.name }.toSet()
    return copy(tagsJson = encodeTags((current.filter { it.name !in names } + found).sortedBy { it.kind.ordinal }))
}

private val DETECTED = setOf(TagKind.THOUGHT, TagKind.PERSON, TagKind.PROJECT)

/**
 * Two fragments become one post: this one keeps its place and takes in everything from [other].
 * Words, photos, tags and removed tags all survive; a second link is kept in the note.
 */
fun ItemEntity.mergedWith(other: ItemEntity): ItemEntity {
    fun join(vararg parts: String?): String? =
        parts.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.distinct().joinToString("\n\n").ifEmpty { null }

    val allPhotos = (photos + other.photos).distinct()
    val link = if (url != null) this else other
    val spareUrl = other.url?.takeIf { url != null && it != url }
    val type = when {
        allPhotos.isNotEmpty() -> ItemType.IMAGE
        link.url != null -> ItemType.LINK
        else -> ItemType.TEXT
    }
    val format = when (type) {
        ItemType.TEXT -> "note"
        ItemType.LINK -> "link"
        ItemType.IMAGE -> "photo"
    }
    val tags = (decodeTags(tagsJson) + decodeTags(other.tagsJson))
        .sortedBy { it.kind.ordinal }
        .distinctBy { it.name }
        // "note" no longer describes something that now has a photo.
        .filterNot { it.kind == TagKind.FORMAT && it.name in TYPE_FORMATS && it.name != format }
    val names = tags.map { it.name }.toSet()

    return copy(
        type = type,
        title = title ?: other.title,
        body = join(body, other.title.takeIf { title != null }, other.body, spareUrl).orEmpty(),
        url = link.url,
        linkTitle = link.linkTitle,
        linkDescription = link.linkDescription,
        linkSiteName = link.linkSiteName,
        linkKeywords = link.linkKeywords,
        linkImageUrl = link.linkImageUrl,
        imagePath = allPhotos.firstOrNull(),
        morePhotos = allPhotos.drop(1).joinToString("\n"),
        ocrText = join(ocrText, other.ocrText),
        photoText = join(shownPhotoText, other.shownPhotoText) ?: photoText ?: other.photoText,
        imageLabels = (labelList() + other.labelList()).distinct().joinToString(",").ifEmpty { null },
        tagsJson = encodeTags(tags),
        removedTags = ((removedTagSet() + other.removedTagSet()) - names).joinToString(","),
        action = action ?: other.action,
        completedAt = if (action != null) completedAt else other.completedAt,
        needsAnalysis = needsAnalysis || other.needsAnalysis,
        scanned = scanned && other.scanned,
        createdAt = minOf(createdAt, other.createdAt),
        pinnedAt = pinnedAt ?: other.pinnedAt,
    )
}

private val TYPE_FORMATS = setOf("note", "link", "photo")

/** Brings an item saved by the folder-based app into the tag world. Its folders become the user's tags. */
fun ItemEntity.migrated(engine: TagEngine, now: Long): ItemEntity {
    val result = engine.tag(tagInput())
    return withUserTags(legacyTags.split('\n'))
        .withAutoTags(result.tags)
        .copy(action = action ?: result.action, legacyTags = "", taggerVersion = TagEngine.VERSION, updatedAt = now)
}
