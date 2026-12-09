package eu.kanade.tachiyomi.ui.manga

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ChapterRangeParserTest {

    private fun chapter(id: Long, number: Double, sourceOrder: Long = 100L - id): Chapter {
        return Chapter.create().copy(
            id = id,
            name = if (number >= 0) "Chapter $number" else "Chapter $id",
            chapterNumber = number,
            sourceOrder = sourceOrder,
        )
    }

    @Test
    fun `parses valid ranges and single numbers including whitespace and unicode dashes`() {
        val chapters = (1..12).map { chapter(it.toLong(), it.toDouble()) } +
            listOf(chapter(99L, 2.5))

        val rangeResult = ChapterRangeParser.parse("1-10") as ChapterRangeParser.ParseResult.Valid
        ChapterRangeParser.selectChapters(chapters, rangeResult.selectors)
            .map { it.chapterNumber }
            .sorted() shouldBe listOf(1.0, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0)

        val pairResult = ChapterRangeParser.parse("3,7") as ChapterRangeParser.ParseResult.Valid
        ChapterRangeParser.selectChapters(chapters, pairResult.selectors)
            .map { it.chapterNumber } shouldBe listOf(3.0, 7.0)

        val mixedResult = ChapterRangeParser.parse(" 1 \u2013 2 , 7 , 11-12 ") as ChapterRangeParser.ParseResult.Valid
        ChapterRangeParser.selectChapters(chapters, mixedResult.selectors)
            .map { it.chapterNumber } shouldBe listOf(1.0, 2.0, 7.0, 11.0, 12.0)
    }

    @Test
    fun `returns Empty on blank and Invalid on malformed expressions`() {
        ChapterRangeParser.parse("   ") shouldBe ChapterRangeParser.ParseResult.Empty

        listOf("abc", "10-5", "1,,3", "3,", ",3", "-1", "1-2-3").forEach { input ->
            ChapterRangeParser.parse(input) shouldBe ChapterRangeParser.ParseResult.Invalid
        }
    }

    @Test
    fun `falls back to chronological order when chapters have no recognized numbers`() {
        val chapters = listOf(
            chapter(id = 3L, number = -1.0, sourceOrder = 0L),
            chapter(id = 2L, number = -1.0, sourceOrder = 1L),
            chapter(id = 1L, number = -1.0, sourceOrder = 2L),
        )

        val parsed = ChapterRangeParser.parse("1, 3") as ChapterRangeParser.ParseResult.Valid
        ChapterRangeParser.selectChapters(chapters, parsed.selectors)
            .map { it.id } shouldBe listOf(1L, 3L)
    }
}
