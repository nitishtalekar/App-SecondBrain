package app.secondbrain

import app.secondbrain.data.decodeTags
import app.secondbrain.data.displayTitle
import app.secondbrain.data.removedTagSet
import app.secondbrain.data.retaggedForNewContent
import app.secondbrain.data.withAutoTags
import app.secondbrain.data.withUserTags
import app.secondbrain.data.withoutTag
import app.secondbrain.ingest.DraftAssembler
import app.secondbrain.ingest.ImageAnalysis
import app.secondbrain.tagging.ItemAction
import app.secondbrain.tagging.ItemType
import app.secondbrain.tagging.Tag
import app.secondbrain.tagging.TagKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftTest {

    private var keys = 0

    private fun assemble(text: String = "", images: List<String> = emptyList(), analysis: ImageAnalysis? = null) =
        DraftAssembler.assemble(text, images, analysis, null, defaultEngine, now = 1_000, newKey = { "k${keys++}" })

    private val menu = ImageAnalysis("Blue Door Cafe\nFresh coffee and breakfast served daily", listOf("Menu", "Food"), failed = false)

    @Test fun `note, photos and their text are one post`() {
        val post = assemble("from our walk", listOf("/x.jpg", "/y.jpg"), menu).single()
        assertEquals(ItemType.IMAGE, post.type)
        assertEquals("from our walk", post.body)
        assertEquals(menu.text, post.photoText)
        assertTrue(post.tags.any { it.name == "coffee" })
        assertTrue(post.tags.any { it.name == "food" })
        val item = post.toItem(2_000)
        assertEquals("/x.jpg", item.imagePath)
        assertEquals(listOf("/x.jpg", "/y.jpg"), item.photos)
    }

    @Test fun `unimportant text is searchable but neither shown nor tagged`() {
        val read = ImageAnalysis("MIDNIGHT LIBRARY\nrecipe inside", emptyList(), failed = false, keyText = "MIDNIGHT LIBRARY")
        val item = assemble(images = listOf("/x.jpg"), analysis = read).single().toItem(1)
        assertEquals("MIDNIGHT LIBRARY", item.photoText)
        assertEquals("MIDNIGHT LIBRARY", item.displayTitle())
        assertTrue("recipe" in item.ocrText!!)
        assertFalse(decodeTags(item.tagsJson).any { it.name == "recipes" })
    }

    @Test fun `correcting the photo text re-tags it`() {
        val post = assemble(images = listOf("/x.jpg"), analysis = menu).single()
        val cleared = post.copy(photoText = "").retagged(defaultEngine)
        assertFalse(cleared.tags.any { it.name == "coffee" })
        assertEquals("", cleared.toItem(1).photoText)
    }

    @Test fun `a photographed shopping list is something to buy`() {
        val read = ImageAnalysis("Shopping list\nmilk\neggs", emptyList(), failed = false)
        assertEquals(ItemAction.BUY, assemble(images = listOf("/x.jpg"), analysis = read).single().action)
    }

    @Test fun `photos are read as one`() {
        val both = ImageAnalysis.combine(
            listOf(
                ImageAnalysis("one", listOf("Book", "Paper"), failed = false),
                ImageAnalysis(null, listOf("Dog", "Book"), failed = true),
            ),
        )
        assertEquals("one", both.text)
        assertEquals("one", both.keyText)
        assertEquals(listOf("Book", "Dog", "Paper"), both.labels)
        assertTrue(both.failed)
    }

    @Test fun `an unreadable photo is still a post and is retried`() {
        val drafts = assemble(images = listOf("/x.jpg"), analysis = null)
        assertTrue(drafts.single().needsAnalysis)
        assertTrue(drafts.single().canSave)
    }

    @Test fun `a link that could not be fetched is flagged`() {
        val draft = assemble("https://example.com/a").single()
        assertEquals(ItemType.LINK, draft.type)
        assertTrue(draft.needsAnalysis)
    }

    @Test fun `nothing written makes no post`() {
        assertTrue(assemble("   ").isEmpty())
    }

    @Test fun `switched off tags are not saved and are remembered`() {
        val draft = assemble("pasta recipe for dinner").single()
        val item = draft.toggleTag("recipes").toItem(2_000)
        assertFalse(decodeTags(item.tagsJson).any { it.name == "recipes" })
        assertTrue("recipes" in item.removedTagSet())
        // Switching it back on undoes both.
        val again = draft.toggleTag("recipes").toggleTag("recipes").toItem(2_000)
        assertTrue(decodeTags(again.tagsJson).any { it.name == "recipes" })
        assertTrue(again.removedTagSet().isEmpty())
    }

    @Test fun `typed tags and chosen action survive re-tagging`() {
        val draft = assemble("buy milk").single()
        assertEquals(ItemAction.BUY, draft.action)
        val edited = draft.addTags(listOf("Home")).choose(null).copy(body = "buy oat milk").retagged(defaultEngine)
        assertNull(edited.action)
        assertTrue(edited.tags.any { it.name == "home" && it.kind == TagKind.MINE })
        assertTrue(edited.tags.any { it.name == "oat" })
    }

    @Test fun `already done is saved as completed`() {
        val draft = assemble("read Dune").single().copy(done = true)
        assertEquals(2_000L, draft.toItem(2_000).completedAt)
        assertNull(draft.choose(null).toItem(2_000).completedAt)
    }

    @Test fun `automatic tags never revive a removed tag`() {
        val item = assemble("pasta recipe").single().toItem(1).withoutTag("food")
        val after = item.withAutoTags(listOf(Tag("food", TagKind.TOPIC), Tag("new-one", TagKind.TOPIC)))
        val names = decodeTags(after.tagsJson).map { it.name }
        assertFalse("food" in names)
        assertTrue("new-one" in names)
        // Adding it by hand overrides the removal.
        assertTrue(decodeTags(after.withUserTags(listOf("food")).tagsJson).any { it.name == "food" })
    }

    @Test fun `editing content replaces automatic tags but keeps the user's`() {
        val item = assemble("pasta recipe").single().toItem(1).withUserTags(listOf("favourite"))
        val after = item.retaggedForNewContent(listOf(Tag("travel", TagKind.TOPIC)))
        assertEquals(setOf("favourite", "travel"), decodeTags(after.tagsJson).map { it.name }.toSet())
    }
}
