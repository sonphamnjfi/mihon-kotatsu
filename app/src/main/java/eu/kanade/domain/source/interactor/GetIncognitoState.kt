package eu.kanade.domain.source.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import mihon.domain.extension.model.ContentWarning

@Inject
class GetIncognitoState(
    private val basePreferences: BasePreferences,
    private val sourcePreferences: SourcePreferences,
    private val extensionManager: ExtensionManager,
) {
    suspend fun await(sourceId: Long?): Boolean {
        if (basePreferences.incognitoMode.get()) return true
        if (sourceId == null) return false
        val extension = extensionManager.getLoadedExtension(sourceId) ?: return false

        return isExtensionIncognito(
            extension = extension,
            incognitoExtensions = sourcePreferences.incognitoExtensions.get(),
            excludedExtensions = sourcePreferences.incognitoExcludedExtensions.get(),
        )
    }

    fun subscribe(sourceId: Long?): Flow<Boolean> {
        if (sourceId == null) return basePreferences.incognitoMode.changes()

        return combine(
            basePreferences.incognitoMode.changes(),
            sourcePreferences.incognitoExtensions.changes(),
            sourcePreferences.incognitoExcludedExtensions.changes(),
            extensionManager.getLoadedExtensionAsFlow(sourceId),
        ) { incognito, incognitoExtensions, excludedExtensions, extension ->
            incognito || (
                extension != null && isExtensionIncognito(
                    extension = extension,
                    incognitoExtensions = incognitoExtensions,
                    excludedExtensions = excludedExtensions,
                )
                )
        }
            .distinctUntilChanged()
    }

    private fun isExtensionIncognito(
        extension: Extension.Loaded,
        incognitoExtensions: Set<String>,
        excludedExtensions: Set<String>,
    ): Boolean {
        return extension.pkgName in incognitoExtensions ||
            (extension.contentWarning == ContentWarning.NSFW && extension.pkgName !in excludedExtensions)
    }
}
