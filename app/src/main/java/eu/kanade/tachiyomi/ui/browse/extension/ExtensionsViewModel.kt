package eu.kanade.tachiyomi.ui.browse.extension

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.extension.interactor.GetExtensionsByType
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.domain.extension.model.ContentWarning
import tachiyomi.i18n.MR
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class ExtensionContentFilter {
    ALL,
    SFW,
    MIXED,
    NSFW,
}

@Immutable
data class ExtensionLanguageOption(
    val lang: String,
    val displayName: String,
    val count: Int,
)

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ExtensionsViewModel(
    private val preferences: SourcePreferences,
    basePreferences: BasePreferences,
    private val extensionManager: ExtensionManager,
    private val getExtensions: GetExtensionsByType,
    private val context: Context,
) : ViewModel() {

    private val currentDownloads = MutableStateFlow<Map<String, InstallStep>>(hashMapOf())

    // Public so BrowseTab's search bar can observe it without subscribing to the whole state.
    val searchQuery: StateFlow<String?>
        field = MutableStateFlow(null)

    private val selectedLanguage = MutableStateFlow<String?>(null)
    private val contentFilter = MutableStateFlow(ExtensionContentFilter.ALL)

    // Public so the tab badge can observe it without subscribing to the whole state.
    val updatesCount = preferences.extensionUpdatesCount.changes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), 0)

    private val isRefreshing = MutableStateFlow(false)

    private fun extensionMapper(map: Map<String, InstallStep>): (Extension) -> ExtensionUiModel.Item = {
        ExtensionUiModel.Item(it, map[it.pkgName] ?: InstallStep.Idle)
    }

    @Suppress("LocalVariableName")
    private val filteredData = combine(
        searchQuery
            // No query is the common case on every open, so don't delay it
            .debounce { if (it.isNullOrEmpty()) Duration.ZERO else 0.25.seconds }
            .map { searchQueryPredicate(it ?: "") },
        currentDownloads,
        selectedLanguage,
        contentFilter,
        getExtensions.subscribe(
            filterByEnabledLanguages = false,
            filterByEnabledContentWarnings = false,
        ),
    ) { searchPredicate, downloads, lang, content, (_updates, _loaded, _available, _notLoaded) ->
        val availableLanguages = buildLanguageOptions(
            loaded = _loaded,
            available = _available,
            contentFilter = content,
        )
        val filterPredicate: (Extension) -> Boolean = { extension ->
            searchPredicate(extension) &&
                matchesContentFilter(extension, content) &&
                matchesLanguage(extension, lang)
        }
        val items = buildMap {
            val updates = _updates.filter(filterPredicate).map(extensionMapper(downloads))
            if (updates.isNotEmpty()) {
                put(ExtensionUiModel.Header.Resource(MR.strings.ext_updates_pending), updates)
            }

            val notLoaded = _notLoaded.filter(filterPredicate).map(extensionMapper(downloads))
            if (notLoaded.isNotEmpty()) {
                put(ExtensionUiModel.Header.Resource(MR.strings.ext_not_loaded), notLoaded)
            }

            val loaded = _loaded.filter(filterPredicate).map(extensionMapper(downloads))
            if (loaded.isNotEmpty()) {
                put(ExtensionUiModel.Header.Resource(MR.strings.ext_installed), loaded)
            }

            val languagesWithExtensions = _available
                .filter(filterPredicate)
                .groupBy { it.lang }
                .toSortedMap(LocaleHelper.comparator)
                .map { (groupLang, exts) ->
                    ExtensionUiModel.Header.Text(
                        groupLang,
                        LocaleHelper.getSourceDisplayName(groupLang, context),
                    ) to exts.map(extensionMapper(downloads))
                }
            if (languagesWithExtensions.isNotEmpty()) {
                putAll(languagesWithExtensions)
            }
        }
        FilteredExtensionsData(
            items = items,
            availableLanguages = availableLanguages,
            selectedLanguage = lang,
            contentFilter = content,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    val state: StateFlow<State> = combine(
        filteredData,
        searchQuery,
        isRefreshing,
        preferences.extensionUpdatesCount.changes(),
        basePreferences.extensionInstaller.changes(),
    ) { data, searchQuery, isRefreshing, updates, installer ->
        State(
            isLoading = data == null,
            isRefreshing = isRefreshing,
            items = data?.items.orEmpty(),
            updates = updates,
            installer = installer,
            searchQuery = searchQuery,
            selectedLanguage = data?.selectedLanguage,
            contentFilter = data?.contentFilter ?: ExtensionContentFilter.ALL,
            availableLanguages = data?.availableLanguages.orEmpty(),
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), State())

    init {

        viewModelScope.launch(Dispatchers.IO) { findAvailableExtensions() }
    }

    fun searchQueryPredicate(query: String): (Extension) -> Boolean {
        val subqueries = query.split(",")
            .map { it.trim() }
            .filterNot { it.isBlank() }

        if (subqueries.isEmpty()) return { true }

        return { extension ->
            subqueries.any { subquery ->
                if (extension.name.contains(subquery, ignoreCase = true)) return@any true

                when (extension) {
                    is Extension.Loaded -> extension.sources.any { source ->
                        source.name.contains(subquery, ignoreCase = true) ||
                            (source as? HttpSource)?.getHomeUrl()?.contains(subquery, ignoreCase = true) == true ||
                            source.id == subquery.toLongOrNull()
                    }

                    is Extension.Available -> extension.sources.any {
                        it.name.contains(subquery, ignoreCase = true) ||
                            it.baseUrl.contains(subquery, ignoreCase = true) ||
                            it.id == subquery.toLongOrNull()
                    }

                    else -> false
                }
            }
        }
    }

    fun search(query: String?) {
        searchQuery.update { query }
    }

    fun selectLanguage(lang: String?) {
        selectedLanguage.update { lang }
    }

    fun selectContentFilter(filter: ExtensionContentFilter) {
        contentFilter.update { filter }
    }

    private fun matchesContentFilter(extension: Extension, filter: ExtensionContentFilter): Boolean {
        return when (filter) {
            ExtensionContentFilter.ALL -> true
            ExtensionContentFilter.SFW -> extension.contentWarning == ContentWarning.SAFE
            ExtensionContentFilter.MIXED -> extension.contentWarning == ContentWarning.MIXED
            ExtensionContentFilter.NSFW -> extension.contentWarning == ContentWarning.NSFW
        }
    }

    private fun matchesLanguage(extension: Extension, lang: String?): Boolean {
        if (lang == null) return true
        return when (extension) {
            is Extension.Loaded -> extension.lang == lang || extension.sources.any { it.lang == lang }
            is Extension.Available -> extension.lang == lang
            is Extension.NotLoaded -> extension.lang == lang
        }
    }

    private fun buildLanguageOptions(
        loaded: List<Extension.Loaded>,
        available: List<Extension.Available>,
        contentFilter: ExtensionContentFilter,
    ): List<ExtensionLanguageOption> {
        val counts = mutableMapOf<String, Int>()
        loaded.filter { matchesContentFilter(it, contentFilter) }.forEach { ext ->
            val langs = buildSet {
                ext.lang.takeIf { it.isNotBlank() }?.let(::add)
                ext.sources.forEach { source ->
                    source.lang.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
            langs.forEach { lang ->
                counts[lang] = (counts[lang] ?: 0) + 1
            }
        }
        available.filter { matchesContentFilter(it, contentFilter) }.forEach { ext ->
            val lang = ext.lang
            if (lang.isNotBlank()) {
                counts[lang] = (counts[lang] ?: 0) + 1
            }
        }
        return counts.entries
            .sortedWith(compareBy(LocaleHelper.comparator) { it.key })
            .map { (lang, count) ->
                ExtensionLanguageOption(
                    lang = lang,
                    displayName = LocaleHelper.getSourceDisplayName(lang, context),
                    count = count,
                )
            }
    }

    private data class FilteredExtensionsData(
        val items: ItemGroups,
        val availableLanguages: List<ExtensionLanguageOption>,
        val selectedLanguage: String?,
        val contentFilter: ExtensionContentFilter,
    )

    fun updateAllExtensions() {
        viewModelScope.launch(Dispatchers.IO) {
            state.value.items.values.flatten()
                .map { it.extension }
                .filterIsInstance<Extension.Installed>()
                .filter { it.hasUpdate }
                .forEach(::updateExtension)
        }
    }

    fun installExtension(extension: Extension.Available) {
        viewModelScope.launch(Dispatchers.IO) {
            extensionManager.installExtension(extension).collectToInstallUpdate(extension)
        }
    }

    fun updateExtension(extension: Extension.Installed) {
        viewModelScope.launch(Dispatchers.IO) {
            extensionManager.updateExtension(extension).collectToInstallUpdate(extension)
        }
    }

    fun cancelInstallUpdateExtension(extension: Extension) {
        extensionManager.cancelInstallUpdateExtension(extension)
        removeDownloadState(extension)
    }

    private fun addDownloadState(extension: Extension, installStep: InstallStep) {
        currentDownloads.update { it + Pair(extension.pkgName, installStep) }
    }

    private fun removeDownloadState(extension: Extension) {
        currentDownloads.update { it - extension.pkgName }
    }

    private suspend fun Flow<InstallStep>.collectToInstallUpdate(extension: Extension) =
        this
            .onEach { installStep -> addDownloadState(extension, installStep) }
            .takeWhile { installStep -> installStep != InstallStep.Installed }
            .onCompletion { removeDownloadState(extension) }
            .collect()

    fun uninstallExtension(extension: Extension.Installed) {
        extensionManager.uninstallExtension(extension)
    }

    fun findAvailableExtensions() {
        viewModelScope.launch(Dispatchers.IO) {
            isRefreshing.update { true }

            extensionManager.findAvailableExtensions()

            // Fake slower refresh so it doesn't seem like it's not doing anything
            delay(1.seconds)

            isRefreshing.update { false }
        }
    }

    fun trustExtension(extension: Extension.NotLoaded) {
        extensionManager.trust(extension)
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val isRefreshing: Boolean = false,
        val items: ItemGroups = mutableMapOf(),
        val updates: Int = 0,
        val installer: BasePreferences.ExtensionInstaller? = null,
        val searchQuery: String? = null,
        val selectedLanguage: String? = null,
        val contentFilter: ExtensionContentFilter = ExtensionContentFilter.ALL,
        val availableLanguages: List<ExtensionLanguageOption> = emptyList(),
    ) {
        val isEmpty = items.isEmpty()
        val hasActiveFilters: Boolean
            get() = selectedLanguage != null || contentFilter != ExtensionContentFilter.ALL
    }
}

typealias ItemGroups = Map<ExtensionUiModel.Header, List<ExtensionUiModel.Item>>

object ExtensionUiModel {
    sealed interface Header {
        val key: String

        data class Resource(val textRes: StringResource) : Header {
            override val key: String get() = "extensionHeader-${textRes.resourceId}"
        }

        data class Text(val lang: String, val text: String) : Header {
            override val key: String get() = "extensionHeader-$lang"
        }
    }

    data class Item(
        val extension: Extension,
        val installStep: InstallStep,
    ) {
        val key: String
            get() = when (extension) {
                is Extension.NotLoaded -> "extension-not-loaded-${extension.pkgName}"
                is Extension.Loaded -> "extension-loaded-${extension.pkgName}"
                is Extension.Available -> "extension-available-${extension.store.indexUrl}-${extension.pkgName}"
            }
    }
}
