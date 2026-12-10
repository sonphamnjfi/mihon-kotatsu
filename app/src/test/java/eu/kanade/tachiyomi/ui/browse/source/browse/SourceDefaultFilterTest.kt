package eu.kanade.tachiyomi.ui.browse.source.browse

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SourceDefaultFilterTest {

    private class TestCheckBox(name: String, state: Boolean = false) : Filter.CheckBox(name, state)
    private class TestTriState(name: String, state: Int = STATE_IGNORE) : Filter.TriState(name, state)
    private class TestText(name: String, state: String = "") : Filter.Text(name, state)
    private class TestSelect(name: String, values: Array<String>, state: Int = 0) :
        Filter.Select<String>(name, values, state)
    private class TestSort(name: String, values: Array<String>, state: Selection? = null) :
        Filter.Sort(name, values, state)
    private class TestGroup(name: String, state: List<Filter<*>>) : Filter.Group<Filter<*>>(name, state)

    private fun buildFilters(
        selectOptions: Array<String> = arrayOf("All", "VN", "EN"),
        sortOptions: Array<String> = arrayOf("Latest", "Popular", "Rating"),
    ): FilterList {
        return FilterList(
            Filter.Header("Header"),
            Filter.Separator(),
            TestCheckBox("Only completed"),
            TestText("Artist"),
            TestSelect("Language", selectOptions),
            TestSort("Sort by", sortOptions, Filter.Sort.Selection(index = 0, ascending = false)),
            TestGroup(
                "Genres",
                listOf(
                    TestTriState("Action"),
                    TestTriState("Tag"),
                    TestTriState("Tag"),
                ),
            ),
        )
    }

    @Test
    fun `round trip encodes and restores all filter types and nested duplicate names`() {
        val original = buildFilters()
        (original[2] as TestCheckBox).state = true
        (original[3] as TestText).state = "Artist X"
        (original[4] as TestSelect).state = 1 // "VN"
        (original[5] as TestSort).state = Filter.Sort.Selection(index = 2, ascending = true) // "Rating"
        val group = original[6] as TestGroup
        (group.state[0] as TestTriState).state = Filter.TriState.STATE_INCLUDE
        (group.state[1] as TestTriState).state = Filter.TriState.STATE_EXCLUDE
        (group.state[2] as TestTriState).state = Filter.TriState.STATE_INCLUDE

        val encoded = SourceDefaultFilterCodec.encode("language:vietnamese", original)
        val decoded = SourceDefaultFilterCodec.decode(encoded)!!

        decoded.query shouldBe "language:vietnamese"

        val target = buildFilters()
        SourceDefaultFilterCodec.applyTo(decoded, target) shouldBe true

        (target[2] as TestCheckBox).state shouldBe true
        (target[3] as TestText).state shouldBe "Artist X"
        (target[4] as TestSelect).state shouldBe 1
        (target[5] as TestSort).state shouldBe Filter.Sort.Selection(index = 2, ascending = true)
        val targetGroup = target[6] as TestGroup
        (targetGroup.state[0] as TestTriState).state shouldBe Filter.TriState.STATE_INCLUDE
        (targetGroup.state[1] as TestTriState).state shouldBe Filter.TriState.STATE_EXCLUDE
        (targetGroup.state[2] as TestTriState).state shouldBe Filter.TriState.STATE_INCLUDE
    }

    @Test
    fun `select and sort match option labels even when option indices shift`() {
        val original = buildFilters()
        (original[4] as TestSelect).state = 1 // "VN"
        (original[5] as TestSort).state = Filter.Sort.Selection(index = 2, ascending = true) // "Rating"

        val encoded = SourceDefaultFilterCodec.encode("  ", original)
        val decoded = SourceDefaultFilterCodec.decode(encoded)!!

        decoded.query shouldBe null

        val reordered = buildFilters(
            selectOptions = arrayOf("All", "EN", "JP", "VN"),
            sortOptions = arrayOf("Rating", "Latest", "Popular"),
        )
        SourceDefaultFilterCodec.applyTo(decoded, reordered) shouldBe true

        (reordered[4] as TestSelect).state shouldBe 3 // "VN" at new index 3
        (reordered[5] as TestSort).state shouldBe Filter.Sort.Selection(index = 0, ascending = true) // "Rating" at 0
    }

    @Test
    fun `query only default encodes and restores cleanly with empty filter list`() {
        val encoded = SourceDefaultFilterCodec.encode("tag:full_color", FilterList())
        val decoded = SourceDefaultFilterCodec.decode(encoded)!!

        decoded.query shouldBe "tag:full_color"
        SourceDefaultFilterCodec.applyTo(decoded, FilterList()) shouldBe true
        SourceDefaultFilterCodec.decode(" ") shouldBe null
        SourceDefaultFilterCodec.decode("{invalid json") shouldBe null
    }
}
