package eu.kanade.tachiyomi.ui.manga

import tachiyomi.domain.chapter.model.Chapter
import kotlin.math.abs

object ChapterRangeParser {

    sealed interface ParseResult {
        data object Empty : ParseResult
        data object Invalid : ParseResult
        data class Valid(val selectors: List<Selector>) : ParseResult
    }

    sealed interface Selector {
        fun matches(chapterNumber: Double): Boolean

        data class Single(val number: Double) : Selector {
            override fun matches(chapterNumber: Double): Boolean = abs(chapterNumber - number) < EPSILON
        }

        data class Range(val start: Double, val end: Double) : Selector {
            override fun matches(chapterNumber: Double): Boolean =
                chapterNumber >= start - EPSILON && chapterNumber <= end + EPSILON
        }
    }

    fun parse(input: String): ParseResult {
        val normalized = input
            .replace('\u2013', '-')
            .replace('\u2014', '-')
            .replace('\u2212', '-')
            .trim()
        if (normalized.isEmpty()) return ParseResult.Empty

        val rawTokens = normalized.split(',')
        val selectors = ArrayList<Selector>(rawTokens.size)
        for (rawToken in rawTokens) {
            val token = rawToken.trim()
            if (token.isEmpty()) return ParseResult.Invalid

            if ('-' in token) {
                val parts = token.split('-')
                if (parts.size != 2) return ParseResult.Invalid
                val start = parseNonNegativeNumber(parts[0]) ?: return ParseResult.Invalid
                val end = parseNonNegativeNumber(parts[1]) ?: return ParseResult.Invalid
                if (start > end) return ParseResult.Invalid
                selectors += Selector.Range(start, end)
            } else {
                val number = parseNonNegativeNumber(token) ?: return ParseResult.Invalid
                selectors += Selector.Single(number)
            }
        }
        return ParseResult.Valid(selectors)
    }

    fun selectChapters(chapters: List<Chapter>, selectors: List<Selector>): List<Chapter> {
        if (selectors.isEmpty() || chapters.isEmpty()) return emptyList()
        if (chapters.any { it.isRecognizedNumber }) {
            return chapters.filter { chapter ->
                chapter.isRecognizedNumber && selectors.any { it.matches(chapter.chapterNumber) }
            }
        }

        val ordered = chapters.sortedByDescending { it.sourceOrder }
        return ordered.filterIndexed { index, _ ->
            val ordinal = (index + 1).toDouble()
            selectors.any { it.matches(ordinal) }
        }
    }

    private fun parseNonNegativeNumber(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parsed = trimmed.toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || parsed < 0.0) return null
        return parsed
    }

    private const val EPSILON = 1e-6
}
