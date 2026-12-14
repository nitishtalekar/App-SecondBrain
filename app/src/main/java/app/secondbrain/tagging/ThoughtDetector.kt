package app.secondbrain.tagging

/** What sort of thought something is. Stored as an ordinary tag, so it can be added or removed by hand. */
enum class ThoughtType(val tag: String) {
    // Ideas and quotes share their names with tag rules, which also earn a place in the collection.
    IDEA("ideas"), QUESTION("question"), WORRY("worry"), JOURNAL("journal"), QUOTE("quotes")
}

/** A word-pattern match, with the words that earned it. */
data class Detected(val name: String, val why: String)

/**
 * Reads the user's own wording for the kind of thought, and the people and projects it mentions.
 * Plain patterns, so every result can say why. Not used on web pages or photographed text.
 */
object ThoughtDetector {

    private fun rx(pattern: String) = Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

    private val patterns = listOf(
        ThoughtType.IDEA to rx("""^\s*idea\b|\bidea\s*:|\bwhat if\b|\b(we|i) could (build|make|start|write|try|create)\b|\b(would|might) be (cool|great|nice|fun) (if|to)\b|\b(app|business|startup|story|project) idea\b"""),
        ThoughtType.QUESTION to rx("""^\s*question\s*:|\bi wonder\b|^\s*(why|how|what(?! if)|when|where|who|which|is|are|can|could|does|do|did|should|would|will)\b[^.!?\n]*\?"""),
        ThoughtType.WORRY to rx("""^\s*worry\s*:|\b(i am|im|i'm|i’m|i feel|feeling|so) (worried|anxious|nervous|stressed|scared|afraid|overwhelmed)\b|\bworried (about|that)\b|\bi keep (worrying|overthinking)\b|\banxiety\b"""),
        ThoughtType.JOURNAL to rx("""\A\s*(today|tonight|this morning|this evening|yesterday|dear diary)\b|^\s*journal\s*:|\bi (feel|felt|am feeling)\b|\bgrateful (for|that)\b"""),
    )

    /** Text wrapped in quote marks, or signed off with a dash and a name: someone else's words. */
    private val quoted = Regex("""\A\s*["“«][\s\S]{12,}["”»](\s*[—–~-]{1,2}\s*\S[^\n]{0,80})?\s*\z""")
    private val signed = Regex("""([.!?…"”»]|\n)\s*[—–~]\s*\p{Lu}[^\n]{0,60}\s*\z""")

    fun types(text: String): List<Detected> {
        if (text.isBlank()) return emptyList()
        // Someone else's worries and questions aren't the user's. The tag rules mark these as quotes.
        if (quoted.containsMatchIn(text) || signed.containsMatchIn(text)) return emptyList()
        return patterns.mapNotNull { (type, regex) ->
            regex.find(text)?.let { Detected(type.tag, "You wrote “${it.value.trim().take(40)}”") }
        }
    }

    private val handle = Regex("""(?<![\p{L}\p{N}._%+-])@(\p{L}[\p{L}\p{M}_-]+)(?![\p{L}\p{N}_-]*\.\p{L})""")

    // The verb may be capitalised; the name must be.
    private val afterVerb = Regex(
        """\b(?i:with|met|meet|call|called|text|email|ask|asked|tell|told|message|visit)[ \t]+(\p{Lu}\p{Ll}+(?:[ \t]\p{Lu}\p{Ll}+)?)""",
    )
    private val speaks = Regex("""\b(\p{Lu}\p{Ll}+)[ \t]+(?:said|says|thinks|suggested|recommended|told me|asked me)\b""")
    private val family = Regex("""\b(mom|mum|dad|grandma|grandpa)\b""", RegexOption.IGNORE_CASE)

    fun people(text: String): List<Detected> {
        val found = LinkedHashMap<String, String>()
        handle.findAll(text).forEach { found.putIfAbsent(it.groupValues[1].lowercase(), "Mentioned as @${it.groupValues[1]}") }
        (afterVerb.findAll(text) + speaks.findAll(text)).forEach { match ->
            // "Call The Bank" is not a person: stop at the first word that is an ordinary one.
            val name = match.groupValues[1].split(' ', '\t')
                .takeWhile { !Keywords.isStopword(it) && it.lowercase() !in NOT_PEOPLE }
            if (name.isNotEmpty()) found.putIfAbsent(name.joinToString(" ").lowercase(), "Named in “${match.value.trim().take(40)}”")
        }
        family.findAll(text).forEach { found.putIfAbsent(it.value.lowercase(), "Family") }
        return found.map { Detected(it.key, it.value) }
    }

    private val projectColon = rx("""^\s*project\s*:\s*([^\n.,;:!?]{2,32})""")
    private val projectBefore = Regex("""\b[Pp]roject[ \t]+(\p{Lu}[\p{L}\p{N}]+)""")
    private val projectAfter = Regex("""\b(\p{Lu}[\p{L}\p{N}]+)[ \t]+[Pp]roject\b""")

    fun projects(text: String): List<Detected> {
        val found = LinkedHashMap<String, String>()
        sequenceOf(projectColon, projectBefore, projectAfter).forEach { regex ->
            regex.findAll(text).forEach { match ->
                val name = match.groupValues[1].trim()
                if (!Keywords.isStopword(name) && name.lowercase() !in NOT_PROJECTS) {
                    found.putIfAbsent(name.lowercase(), "Written as “${match.value.trim().take(40)}”")
                }
            }
        }
        return found.map { Detected(it.key, it.value) }
    }

    /** Capitalised words that follow those verbs without naming anyone. */
    private val NOT_PEOPLE = setOf(
        "the", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
        "google", "amazon", "apple", "netflix", "uber", "bank", "support", "customer", "doctor", "everyone", "someone",
    )
    private val NOT_PROJECTS = setOf("the", "new", "side", "this", "that", "our", "your", "school", "my")
}
