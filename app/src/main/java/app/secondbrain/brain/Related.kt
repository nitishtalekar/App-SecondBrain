package app.secondbrain.brain

import app.secondbrain.data.Entry
import app.secondbrain.tagging.Keywords
import app.secondbrain.tagging.TagKind
import app.secondbrain.tagging.Text
import kotlin.math.ln

/** Other things that share something uncommon with this one. */
object Related {

    private const val MIN_WORD = 5

    fun to(target: Entry, all: List<Entry>, limit: Int = 4): List<Entry> {
        val terms = all.associate { it.id to terms(it) }
        val uses = HashMap<String, Int>()
        terms.values.forEach { set -> set.forEach { uses[it] = (uses[it] ?: 0) + 1 } }
        // Something on a third of everything says nothing about this pair.
        val common = maxOf(2, all.size / 3)
        val mine = terms[target.id].orEmpty().filter { uses.getValue(it) in 2..common }.toSet()
        if (mine.isEmpty()) return emptyList()

        return all.filter { it.id != target.id }
            .map { other ->
                other to terms.getValue(other.id).filter { it in mine }.sumOf { ln(1.0 + all.size.toDouble() / uses.getValue(it)) }
            }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Entry, Double>> { it.second }.thenByDescending { it.first.item.createdAt })
            .take(limit)
            .map { it.first }
    }

    /** Meaningful tags and longer words, folded so plurals meet. */
    private fun terms(entry: Entry): Set<String> {
        val tags = entry.tags
            .filter { it.kind != TagKind.TIME && it.kind != TagKind.FORMAT && it.kind != TagKind.SOURCE && it.kind != TagKind.THOUGHT }
            .map { Text.singular(it.name) }
        val words = Text.normalize(listOfNotNull(entry.item.title, entry.item.body).joinToString(" "))
            .split(' ')
            .filter { it.length >= MIN_WORD && !Keywords.isStopword(it) && it.any(Char::isLetter) }
            .map(Text::singular)
        return (tags + words).toSet()
    }
}
