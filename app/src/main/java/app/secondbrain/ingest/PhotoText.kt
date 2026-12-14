package app.secondbrain.ingest

/** One line read from a photo. [height] is the size of the lettering, in pixels. */
data class ReadLine(val text: String, val height: Float, val confidence: Float = 1f)

/**
 * Chooses the words worth keeping from everything read in a photo. Two shapes of photo are told
 * apart: a page (many lines of one size) keeps its running text and loses the fine print; a cover,
 * sign or poster keeps its large lettering plus any date, price or contact. Rules only, no model.
 */
object PhotoText {

    private const val MIN_CONFIDENCE = 0.5f
    private const val PAGE_MIN_LINES = 6
    private const val PAGE_SHARE = 0.6
    private const val PAGE_KEEP = 0.7f
    private const val HEADLINE_KEEP = 0.4f
    private const val MAX_HEADLINES = 8

    private val boilerplate = Regex(
        """(?i)©|\ball rights reserved\b|\bterms (and|&) conditions\b|\bterms apply\b|\bscan (me|here|to)\b""" +
            """|\bmade in \p{L}+|\bnet (wt|weight)\b|\bbar ?code\b|\bpatent(ed)? pending\b|\bfollow us\b""" +
            """|\blike (and|&) (share|subscribe)\b|\bswipe up\b|\btap (to|here)\b|\bsponsored\b|^isbn\b""",
    )
    /** Status bar clutter in screenshots, and bare codes such as barcodes. */
    private val clutter = Regex("""(?i)^(\d{1,2}:\d{2}( ?[ap]m)?|\d{1,3} ?%|[345]g\+?|lte|vowifi|[\d\s-]{8,})$""")

    private val facts = Regex(
        """(?i)[$€£₹¥]\s?\d|\b(rs\.?|inr|usd|eur)\s?\d""" +
            """|\b\d{1,2}(st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b""" +
            """|\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+\d{1,2}\b""" +
            """|\b\d{1,2}[/.]\d{1,2}[/.]\d{2,4}\b|\b\d{1,2}(:\d{2})?\s?[ap]m\b""" +
            """|[\w.+-]+@[\w-]+\.[\w.-]+|\b(https?://|www\.)\S+|(\+\d{1,3}[\s-]?)?\b\d{3}[\s-]?\d{3}[\s-]?\d{4}\b""",
    )

    /** The important lines, in reading order. Empty when there is nothing worth keeping. */
    fun pick(lines: List<ReadLine>): String {
        val clean = lines.map { it.copy(text = it.text.trim()) }.filterNot(::isJunk)
        if (clean.isEmpty()) return ""
        val body = typicalHeight(clean)
        val isPage = clean.size >= PAGE_MIN_LINES &&
            clean.filter { it.height in body * 0.75f..body * 1.3f }.sumOf { it.text.length } >=
            clean.sumOf { it.text.length } * PAGE_SHARE

        val kept = if (isPage) {
            clean.filter { it.height >= body * PAGE_KEEP || facts.containsMatchIn(it.text) }
        } else {
            val largest = clean.maxOf { it.height }
            val headlines = clean.indices.filter { clean[it].height >= largest * HEADLINE_KEEP }
                .sortedByDescending { clean[it].height }.take(MAX_HEADLINES).toSet()
            clean.filterIndexed { index, line -> index in headlines || facts.containsMatchIn(line.text) }
        }
        return kept.map { it.text }.distinct().joinToString("\n")
    }

    private fun isJunk(line: ReadLine): Boolean {
        val text = line.text
        // A confidence of zero means the recogniser didn't report one.
        if (line.confidence > 0f && line.confidence < MIN_CONFIDENCE) return true
        if (clutter.matches(text) || boilerplate.containsMatchIn(text)) return true
        val solid = text.count { !it.isWhitespace() }
        val readable = text.count { it.isLetterOrDigit() }
        if (readable < 2 || readable < solid * 0.6) return true
        // A lone word without a vowel is a misread, not a word.
        return text.length >= 4 && text.all { it.lowercaseChar() in 'a'..'z' } && text.none { it.lowercaseChar() in "aeiouy" }
    }

    /** The line height that half of all the characters are at or below. */
    private fun typicalHeight(lines: List<ReadLine>): Float {
        var remaining = lines.sumOf { it.text.length } / 2
        for (line in lines.sortedBy { it.height }) {
            remaining -= line.text.length
            if (remaining <= 0) return line.height
        }
        return lines.last().height
    }
}
