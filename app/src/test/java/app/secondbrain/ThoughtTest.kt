package app.secondbrain

import app.secondbrain.brain.Related
import app.secondbrain.brain.Shelf
import app.secondbrain.brain.Subjects
import app.secondbrain.data.decodeTags
import app.secondbrain.data.db.ItemEntity
import app.secondbrain.data.encodeTags
import app.secondbrain.data.mergedWith
import app.secondbrain.data.withDetected
import app.secondbrain.ingest.ThoughtSplitter
import app.secondbrain.tagging.ItemAction
import app.secondbrain.tagging.ItemType
import app.secondbrain.tagging.Tag
import app.secondbrain.tagging.TagInput
import app.secondbrain.tagging.TagKind
import app.secondbrain.tagging.ThoughtDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThoughtTest {

    private fun types(text: String) = ThoughtDetector.types(text).map { it.name }
    private fun people(text: String) = ThoughtDetector.people(text).map { it.name }
    private fun projects(text: String) = ThoughtDetector.projects(text).map { it.name }
    private fun tags(text: String) = defaultEngine.tag(TagInput(text = text)).tags

    @Test fun `the wording gives the kind of thought`() {
        assertEquals(listOf("ideas"), types("What if the shelves were labelled by mood?"))
        assertEquals(listOf("question"), types("Why does bread go stale faster in the fridge?"))
        assertEquals(listOf("worry"), types("I'm worried about the lease"))
        assertEquals(listOf("journal"), types("Today was long and quiet"))
        assertEquals(emptyList<String>(), types("Milk, eggs and rice"))
    }

    @Test fun `someone else's words are only a quote`() {
        assertEquals(emptyList<String>(), types("\"I am worried about the future of reading.\""))
        assertTrue(tags("“The only way out is through.” — Robert Frost").any { it.name == "quotes" })
    }

    @Test fun `people are named by handle, verb or family`() {
        assertEquals(listOf("john doe"), people("lunch plans with John Doe"))
        assertEquals(listOf("sam"), people("ask @sam about the keys"))
        assertEquals(listOf("mom"), people("Mom likes the blue one"))
        assertEquals(listOf("arjun"), people("Arjun said the cafe moved"))
    }

    @Test fun `ordinary words are not people`() {
        assertEquals(emptyList<String>(), people("call The bank on Monday"))
        assertEquals(emptyList<String>(), people("met Monday's deadline"))
        assertEquals(emptyList<String>(), people("write to me at sam@example.com"))
    }

    @Test fun `projects are named after or before the word`() {
        assertEquals(listOf("atlas"), projects("Ideas for project Atlas"))
        assertEquals(listOf("kitchen remodel"), projects("Project: kitchen remodel"))
        assertEquals(emptyList<String>(), projects("the project is late"))
    }

    @Test fun `a ramble splits by line, or by sentence on one line`() {
        assertEquals(
            listOf("Call the plumber", "Try the new cafe"),
            ThoughtSplitter.split("- Call the plumber\n2. Try the new cafe\n"),
        )
        assertEquals(
            listOf("Saw Dr. Rao today.", "Why is the sky pink?", "Pi is 3.14 roughly."),
            ThoughtSplitter.split("Saw Dr. Rao today. Why is the sky pink? Pi is 3.14 roughly."),
        )
    }

    @Test fun `a heading keeps its list together`() {
        assertEquals(
            listOf("Shopping list:\n- milk\n- eggs", "A separate thought"),
            ThoughtSplitter.split("Shopping list:\n- milk\n- eggs\n\nA separate thought"),
        )
    }

    private fun item(
        id: Long,
        body: String = "",
        tags: List<Tag> = emptyList(),
        type: ItemType = ItemType.TEXT,
        url: String? = null,
        photo: String? = null,
        removed: String = "",
    ) = ItemEntity(
        id = id, type = type, body = body, url = url, imagePath = photo, tagsJson = encodeTags(tags),
        removedTags = removed, createdAt = id, updatedAt = id,
    )

    @Test fun `merging keeps every word, photo, link and tag`() {
        val first = item(5, "look here", listOf(Tag("note", TagKind.FORMAT), Tag("cafe", TagKind.MINE)), removed = "coffee")
        val link = item(2, "their menu", listOf(Tag("link", TagKind.FORMAT), Tag("coffee", TagKind.TOPIC)), ItemType.LINK, "https://a.example")
        val photo = item(3, type = ItemType.IMAGE, photo = "/p.jpg")

        val merged = first.mergedWith(link).mergedWith(photo)

        assertEquals(5L, merged.id)
        assertEquals(2L, merged.createdAt)
        assertEquals(ItemType.IMAGE, merged.type)
        assertEquals("look here\n\ntheir menu", merged.body)
        assertEquals("https://a.example", merged.url)
        assertEquals(listOf("/p.jpg"), merged.photos)
        // The removed tag came back with the other item, so it is no longer removed.
        assertEquals(setOf("cafe", "coffee"), decodeTags(merged.tagsJson).map { it.name }.toSet())
        assertEquals("", merged.removedTags)
    }

    @Test fun `a second link survives in the note`() {
        val a = item(1, type = ItemType.LINK, url = "https://a.example")
        val b = item(2, type = ItemType.LINK, url = "https://b.example")
        assertEquals("https://b.example", a.mergedWith(b).body)
    }

    @Test fun `detection on old items adds only its own kinds and respects removals`() {
        val old = item(1, tags = listOf(Tag("john-doe", TagKind.KEYWORD), Tag("lunch", TagKind.KEYWORD)), removed = "worry")
        val after = old.withDetected(tags("I'm worried about lunch with John Doe"))
        val byName = decodeTags(after.tagsJson).associateBy { it.name }
        assertEquals(TagKind.PERSON, byName.getValue("john-doe").kind)
        assertEquals(setOf("john-doe", "lunch"), byName.keys)
    }

    @Test fun `shelves list open things first, oldest at the top`() {
        val entries = listOf(
            entry(1, action = ItemAction.DO, completedAt = 9),
            entry(2, action = ItemAction.DO),
            entry(3, action = ItemAction.DO),
            entry(4, tags = listOf("ideas")),
        )
        assertEquals(listOf(2L, 3L, 1L), Shelf.TODO.of(entries).map { it.id })
        assertEquals(listOf(4L), Shelf.IDEAS.of(entries).map { it.id })
    }

    @Test fun `once named, plain mentions join a person's page`() {
        val entries = listOf(
            entry(1, tags = listOf("john-doe"), kind = TagKind.PERSON),
            entry(2, tags = listOf("john-doe"), kind = TagKind.KEYWORD),
        )
        assertEquals(2, Subjects.of(entries).single().count)
        assertTrue(Subjects.of(entries, hidden = setOf("john-doe")).isEmpty())
    }

    @Test fun `related things share something uncommon`() {
        val entries = listOf(
            entry(1, "sourdough starter schedule"),
            entry(2, "feeding the sourdough"),
            entry(3, "bicycle repair"),
            entry(4, "window plants"),
        )
        assertEquals(listOf(2L), Related.to(entries[0], entries).map { it.id })
    }
}
