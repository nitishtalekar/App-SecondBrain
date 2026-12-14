package app.secondbrain

import app.secondbrain.ingest.PhotoLabels
import app.secondbrain.ingest.PhotoText
import app.secondbrain.ingest.ReadLine
import app.secondbrain.ingest.Seen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoReadingTest {

    @Test fun `a cover keeps its large lettering and drops the small print`() {
        val kept = PhotoText.pick(
            listOf(
                ReadLine("THE NEW YORK TIMES BESTSELLER", 18f),
                ReadLine("Atomic Habits", 120f),
                ReadLine("James Clear", 60f),
                ReadLine("an imprint of a very long publishing house name", 12f),
                ReadLine("9780735211292", 40f),
                ReadLine("All rights reserved", 70f),
            ),
        )
        assertEquals("Atomic Habits\nJames Clear", kept)
    }

    @Test fun `a poster keeps its date and price however small`() {
        val kept = PhotoText.pick(
            listOf(ReadLine("JAZZ NIGHT", 100f), ReadLine("14 March, 8 pm", 20f), ReadLine("Entry ₹500", 18f), ReadLine("please drink responsibly", 14f)),
        )
        assertEquals("JAZZ NIGHT\n14 March, 8 pm\nEntry ₹500", kept)
    }

    @Test fun `a page keeps its running text and loses footnotes and status bar`() {
        val body = (1..8).map { ReadLine("This is line number $it of the article being read", 30f) }
        val kept = PhotoText.pick(listOf(ReadLine("9:41", 30f), ReadLine("87%", 30f)) + body + ReadLine("a tiny footnote", 14f))
        assertEquals(body.joinToString("\n") { it.text }, kept)
    }

    @Test fun `misreads are thrown out`() {
        assertEquals("", PhotoText.pick(listOf(ReadLine("|| ~~ •", 40f), ReadLine("xkcdq", 40f), ReadLine("blurry words", 40f, 0.2f))))
        assertEquals("", PhotoText.pick(emptyList()))
    }

    @Test fun `labels are renamed, ordered and corrected`() {
        val labels = PhotoLabels.merge(
            objects = listOf(Seen("person", 0.9f), Seen("book", 0.5f)),
            scenes = listOf(Seen("book jacket", 0.4f), Seen("notebook", 0.3f)),
            general = listOf(Seen("Poster", 0.9f), Seen("Hand", 0.7f)),
        )
        assertEquals(listOf("Person", "Book", "Laptop", "Hand"), labels)
        assertTrue(PhotoLabels.merge(emptyList(), emptyList(), listOf(Seen("Poster", 0.9f))).contains("Poster"))
        assertFalse(PhotoLabels.merge(listOf(Seen("???", 0.9f)), emptyList(), emptyList()).isNotEmpty())
    }
}
