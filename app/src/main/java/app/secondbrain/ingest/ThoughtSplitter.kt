package app.secondbrain.ingest

/**
 * Breaks a ramble into separate thoughts: one per line, or one per sentence when it is all one line.
 * A line ending in a colon keeps the lines under it, so a list stays one thing.
 */
object ThoughtSplitter {

    private val bullet = Regex("""^\s*([-*•]|\d{1,2}[.)])\s+(?!\[)""")

    // A sentence ends at . ! or ? followed by a capital; common abbreviations don't end one.
    private val sentenceEnd = Regex("""(?<=[.!?])(?<!\b(?:Mr|Mrs|Ms|Dr|St|vs|e\.g|i\.e)\.)\s+(?=["“(]?\p{Lu})""")

    fun split(text: String): List<String> {
        val written = text.trim()
        if (written.isEmpty()) return emptyList()
        if ('\n' !in written) return written.split(sentenceEnd).map { it.trim() }.filter { it.isNotEmpty() }

        val thoughts = mutableListOf<String>()
        var list: StringBuilder? = null
        fun close() {
            list?.let { thoughts += it.toString() }
            list = null
        }
        for (line in written.lines()) {
            val trimmed = line.trim()
            val open = list
            when {
                trimmed.isEmpty() -> close()
                open != null -> open.append('\n').append(trimmed)
                trimmed.endsWith(":") -> list = StringBuilder(trimmed)
                else -> thoughts += trimmed.replace(bullet, "").trim()
            }
        }
        close()
        return thoughts.filter { it.isNotEmpty() }
    }
}
