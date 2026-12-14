package app.secondbrain.ingest

/** One thing a model saw in a photo, in that model's own words. */
data class Seen(val name: String, val confidence: Float)

/**
 * Turns what the three on-device models report into one list of readable labels. Pure, so the naming
 * and the corrections are easy to test.
 */
object PhotoLabels {

    private const val MAX = 20

    private val RENAMED = mapOf(
        "book jacket" to listOf("Book"),
        "comic book" to listOf("Comic book", "Book"),
        "bookshop" to listOf("Bookshop", "Book"),
        "bookcase" to listOf("Bookcase"),
        // The classifier's "notebook" is the computer.
        "notebook" to listOf("Laptop"),
        "cellular telephone" to listOf("Mobile phone"),
        "cell phone" to listOf("Mobile phone"),
        "hand-held computer" to listOf("Mobile phone"),
        "web site" to listOf("Screenshot"),
        "tv" to listOf("Television"),
        "couch" to listOf("Sofa"),
        "studio couch" to listOf("Sofa"),
        "potted plant" to listOf("Plant"),
        "sports ball" to listOf("Ball"),
        "dining table" to listOf("Table"),
        "computer keyboard" to listOf("Keyboard"),
        "coffee mug" to listOf("Mug"),
        "hotdog" to listOf("Hot dog"),
    )

    /** The classifier's habitual guesses for anything flat and printed. */
    private val IGNORED = setOf("doormat", "jigsaw puzzle")

    /** Mistakes the scene labeller makes when another model has seen the real thing. */
    private val CORRECTED_BY = mapOf("Poster" to "Book")

    /** [objects] are things located in the photo, [scenes] describe it or part of it, [general] are broad labels. */
    fun merge(objects: List<Seen>, scenes: List<Seen>, general: List<Seen>): List<String> {
        val names = LinkedHashMap<String, String>()
        // Located objects are the most specific evidence, broad labels the least.
        for (source in listOf(objects, scenes, general)) {
            for (seen in source.sortedByDescending { it.confidence }) {
                val raw = seen.name.trim()
                if (raw.isEmpty() || raw.startsWith("?") || raw.lowercase() in IGNORED) continue
                val readable = RENAMED[raw.lowercase()] ?: listOf(raw.replaceFirstChar { it.titlecase() })
                readable.forEach { names.putIfAbsent(it.lowercase(), it) }
            }
        }
        CORRECTED_BY.forEach { (wrong, right) -> if (right.lowercase() in names) names.remove(wrong.lowercase()) }
        return names.values.take(MAX)
    }
}
