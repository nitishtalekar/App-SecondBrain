package app.secondbrain.brain

import app.secondbrain.data.Entry
import app.secondbrain.tagging.ItemAction
import app.secondbrain.tagging.TagKind
import app.secondbrain.tagging.ThoughtType

/** The ready-made views of the brain: by the kind of thought, and by what is waiting. */
enum class Shelf(val label: String, val empty: String, val type: ThoughtType? = null, val action: ItemAction? = null) {
    IDEAS("Ideas", "Start a thought with “Idea:” or “What if”.", type = ThoughtType.IDEA),
    QUESTIONS("Questions", "Ask something, ending in a question mark.", type = ThoughtType.QUESTION),
    WORRIES("Worries", "Write “worried about…” and it lands here.", type = ThoughtType.WORRY),
    JOURNAL("Journal", "Start with “Today” or “I feel”.", type = ThoughtType.JOURNAL),
    QUOTES("Quotes", "Put words in quote marks, or sign them with a dash.", type = ThoughtType.QUOTE),
    TODO("To do", "Things you mean to get to, whenever.", action = ItemAction.DO),
    READ("Reading list", "Article links, or “read …”.", action = ItemAction.READ),
    WATCH("Watch list", "Video links, or “watch …”.", action = ItemAction.WATCH),
    BUY("Shopping list", "Shop links, or “buy …”.", action = ItemAction.BUY);

    /** Pinned things lead. Lists keep unfinished things first, the longest waiting at the top. */
    fun of(entries: List<Entry>): List<Entry> {
        if (action != null) {
            return entries.filter { it.item.action == action }
                .sortedWith(compareBy<Entry> { it.done }.thenByDescending { it.pinned }.thenBy { it.item.createdAt })
        }
        val name = type!!.tag
        return entries.filter { entry -> entry.tags.any { it.name == name } }
            .sortedWith(compareByDescending<Entry> { it.pinned }.thenByDescending { it.item.createdAt })
    }
}

/** A person or project that has a page of its own. */
data class Subject(val name: String, val kind: TagKind, val count: Int, val latest: Long)

object Subjects {
    /**
     * Everyone and everything named as a person or project somewhere. Once named, plain mentions count
     * too, since they carry the same tag.
     */
    fun of(entries: List<Entry>, hidden: Set<String> = emptySet()): List<Subject> {
        val kinds = LinkedHashMap<String, TagKind>()
        entries.forEach { entry ->
            entry.tags.filter { it.kind == TagKind.PERSON || it.kind == TagKind.PROJECT }
                .forEach { kinds.putIfAbsent(it.name, it.kind) }
        }
        return kinds.filterKeys { it !in hidden }.map { (name, kind) ->
            val about = about(entries, name)
            Subject(name, kind, about.size, about.first().item.createdAt)
        }.sortedWith(compareByDescending<Subject> { it.latest }.thenBy { it.name })
    }

    /** Everything carrying [tag], newest first. */
    fun about(entries: List<Entry>, tag: String): List<Entry> =
        entries.filter { entry -> entry.tags.any { it.name == tag } }.sortedByDescending { it.item.createdAt }
}
