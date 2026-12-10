package eu.kanade.tachiyomi.ui.browse.source.browse

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SavedSourceDefaultFilter(
    val query: String? = null,
    val entries: List<SavedFilterEntry> = emptyList(),
)

@Serializable
data class SavedFilterEntry(
    val path: List<String>,
    val occurrence: Int = 0,
    val type: String,
    val boolValue: Boolean? = null,
    val intValue: Int? = null,
    val stringValue: String? = null,
    val sortIndex: Int? = null,
    val sortAscending: Boolean? = null,
)

object SourceDefaultFilterCodec {
    private const val TYPE_CHECKBOX = "checkbox"
    private const val TYPE_TRISTATE = "tristate"
    private const val TYPE_TEXT = "text"
    private const val TYPE_SELECT = "select"
    private const val TYPE_SORT = "sort"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encode(query: String?, filters: FilterList): String {
        val normalizedQuery = query?.takeIf { it.isNotBlank() }
        val entries = buildList {
            collectEntries(
                items = filters,
                parentPath = emptyList(),
                out = this,
            )
        }
        return json.encodeToString(
            SavedSourceDefaultFilter(
                query = normalizedQuery,
                entries = entries,
            ),
        )
    }

    fun decode(raw: String?): SavedSourceDefaultFilter? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            json.decodeFromString<SavedSourceDefaultFilter>(raw)
        }.getOrNull()
    }

    fun applyTo(saved: SavedSourceDefaultFilter, filters: FilterList): Boolean {
        val entryMap = saved.entries.associateBy { Triple(it.path, it.type, it.occurrence) }
        val matchedAnyFilter = applyEntries(
            items = filters,
            parentPath = emptyList(),
            entryMap = entryMap,
        )
        return saved.query != null || matchedAnyFilter
    }

    private fun collectEntries(
        items: List<*>,
        parentPath: List<String>,
        out: MutableList<SavedFilterEntry>,
    ) {
        val occurrenceCounts = mutableMapOf<Pair<String, String>, Int>()
        items.forEach { rawFilter ->
            val filter = rawFilter as? Filter<*> ?: return@forEach
            val path = parentPath + filter.name
            when (filter) {
                is Filter.Header, is Filter.Separator -> Unit
                is Filter.Group<*> -> {
                    collectEntries(
                        items = filter.state,
                        parentPath = path,
                        out = out,
                    )
                }
                is Filter.CheckBox -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_CHECKBOX)
                    out.add(
                        SavedFilterEntry(
                            path = path,
                            occurrence = occurrence,
                            type = TYPE_CHECKBOX,
                            boolValue = filter.state,
                        ),
                    )
                }
                is Filter.TriState -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_TRISTATE)
                    out.add(
                        SavedFilterEntry(
                            path = path,
                            occurrence = occurrence,
                            type = TYPE_TRISTATE,
                            intValue = filter.state,
                        ),
                    )
                }
                is Filter.Text -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_TEXT)
                    out.add(
                        SavedFilterEntry(
                            path = path,
                            occurrence = occurrence,
                            type = TYPE_TEXT,
                            stringValue = filter.state,
                        ),
                    )
                }
                is Filter.Select<*> -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_SELECT)
                    out.add(
                        SavedFilterEntry(
                            path = path,
                            occurrence = occurrence,
                            type = TYPE_SELECT,
                            intValue = filter.state,
                            stringValue = filter.values.getOrNull(filter.state)?.toString(),
                        ),
                    )
                }
                is Filter.Sort -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_SORT)
                    val selection = filter.state
                    out.add(
                        SavedFilterEntry(
                            path = path,
                            occurrence = occurrence,
                            type = TYPE_SORT,
                            stringValue = selection?.index?.let { filter.values.getOrNull(it) },
                            sortIndex = selection?.index,
                            sortAscending = selection?.ascending,
                        ),
                    )
                }
            }
        }
    }

    private fun applyEntries(
        items: List<*>,
        parentPath: List<String>,
        entryMap: Map<Triple<List<String>, String, Int>, SavedFilterEntry>,
    ): Boolean {
        val occurrenceCounts = mutableMapOf<Pair<String, String>, Int>()
        var applied = false
        items.forEach { rawFilter ->
            val filter = rawFilter as? Filter<*> ?: return@forEach
            val path = parentPath + filter.name
            when (filter) {
                is Filter.Header, is Filter.Separator -> Unit
                is Filter.Group<*> -> {
                    if (applyEntries(filter.state, path, entryMap)) {
                        applied = true
                    }
                }
                is Filter.CheckBox -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_CHECKBOX)
                    val entry = entryMap[Triple(path, TYPE_CHECKBOX, occurrence)]
                    val boolVal = entry?.boolValue
                    if (boolVal != null) {
                        filter.state = boolVal
                        applied = true
                    }
                }
                is Filter.TriState -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_TRISTATE)
                    val entry = entryMap[Triple(path, TYPE_TRISTATE, occurrence)]
                    val intVal = entry?.intValue
                    if (intVal != null && intVal in 0..2) {
                        filter.state = intVal
                        applied = true
                    }
                }
                is Filter.Text -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_TEXT)
                    val entry = entryMap[Triple(path, TYPE_TEXT, occurrence)]
                    val strVal = entry?.stringValue
                    if (strVal != null) {
                        filter.state = strVal
                        applied = true
                    }
                }
                is Filter.Select<*> -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_SELECT)
                    val entry = entryMap[Triple(path, TYPE_SELECT, occurrence)]
                    if (entry != null) {
                        val byName = entry.stringValue?.let { target ->
                            filter.values.indexOfFirst { it?.toString() == target }
                        }?.takeIf { it >= 0 }
                        val resolvedIndex = byName ?: entry.intValue?.takeIf { it in filter.values.indices }
                        if (resolvedIndex != null) {
                            filter.state = resolvedIndex
                            applied = true
                        }
                    }
                }
                is Filter.Sort -> {
                    val occurrence = nextOccurrence(occurrenceCounts, filter.name, TYPE_SORT)
                    val entry = entryMap[Triple(path, TYPE_SORT, occurrence)]
                    if (entry != null) {
                        if (entry.sortIndex == null && entry.stringValue == null) {
                            filter.state = null
                            applied = true
                        } else {
                            val byName = entry.stringValue?.let { target ->
                                filter.values.indexOfFirst { it == target }
                            }?.takeIf { it >= 0 }
                            val resolvedIndex = byName ?: entry.sortIndex?.takeIf { it in filter.values.indices }
                            if (resolvedIndex != null) {
                                filter.state = Filter.Sort.Selection(
                                    index = resolvedIndex,
                                    ascending = entry.sortAscending ?: false,
                                )
                                applied = true
                            }
                        }
                    }
                }
            }
        }
        return applied
    }

    private fun nextOccurrence(
        counts: MutableMap<Pair<String, String>, Int>,
        name: String,
        type: String,
    ): Int {
        val key = name to type
        val current = counts[key] ?: 0
        counts[key] = current + 1
        return current
    }
}
