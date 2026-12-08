package eu.kanade.presentation.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.more.settings.screen.SettingsDataScreen
import eu.kanade.presentation.more.settings.screen.openSettings
import eu.kanade.presentation.more.settings.widget.SwitchPreferenceWidget
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.tachiyomi.ui.more.DownloadQueueState
import eu.kanade.tachiyomi.ui.more.MoreViewModel
import mihon.core.navigation.AboutRoute
import mihon.core.navigation.CategoryRoute
import mihon.core.navigation.DownloadQueueRoute
import mihon.core.navigation.ExtensionStoresRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.StatsRoute
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Label
import mihon.icons.materialsymbols.rounded.CloudOff
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Eyeglasses2
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.QueryStats
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.Storage
import mihon.icons.materialsymbols.roundedfilled.Extension
import mihon.presentation.core.util.isTabletUi
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun KotatsuMenuSheet(
    onDismissRequest: () -> Unit,
) {
    val navigator = LocalNavigator.current
    val isTabletUi = isTabletUi()
    val viewModel = metroViewModel<MoreViewModel>()
    val downloadQueueState by viewModel.downloadQueueState.collectAsState()

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
        ) {
            TextPreferenceWidget(
                title = stringResource(MR.strings.label_settings),
                icon = MaterialSymbols.Rounded.Settings,
                onPreferenceClick = {
                    onDismissRequest()
                    navigator.openSettings(twoPane = isTabletUi)
                },
            )
            TextPreferenceWidget(
                title = stringResource(MR.strings.label_download_queue),
                subtitle = when (val queueState = downloadQueueState) {
                    DownloadQueueState.Stopped -> null
                    is DownloadQueueState.Paused -> {
                        val pending = queueState.pending
                        if (pending == 0) {
                            stringResource(MR.strings.paused)
                        } else {
                            "${stringResource(MR.strings.paused)} • ${
                                pluralStringResource(
                                    MR.plurals.download_queue_summary,
                                    count = pending,
                                    pending,
                                )
                            }"
                        }
                    }
                    is DownloadQueueState.Downloading -> {
                        val pending = queueState.pending
                        pluralStringResource(MR.plurals.download_queue_summary, count = pending, pending)
                    }
                },
                icon = MaterialSymbols.Rounded.Download,
                onPreferenceClick = {
                    onDismissRequest()
                    navigator.push(DownloadQueueRoute)
                },
            )
            TextPreferenceWidget(
                title = stringResource(MR.strings.extensionStores),
                icon = MaterialSymbols.RoundedFilled.Extension,
                onPreferenceClick = {
                    onDismissRequest()
                    navigator.push(ExtensionStoresRoute)
                },
            )

            HorizontalDivider()

            SwitchPreferenceWidget(
                title = stringResource(MR.strings.label_downloaded_only),
                subtitle = stringResource(MR.strings.downloaded_only_summary),
                icon = MaterialSymbols.Rounded.CloudOff,
                checked = viewModel.downloadedOnly,
                onCheckedChanged = { viewModel.downloadedOnly = it },
            )
            SwitchPreferenceWidget(
                title = stringResource(MR.strings.pref_incognito_mode),
                subtitle = stringResource(MR.strings.pref_incognito_mode_summary),
                icon = MaterialSymbols.Rounded.Eyeglasses2,
                checked = viewModel.incognitoMode,
                onCheckedChanged = { viewModel.incognitoMode = it },
            )

            HorizontalDivider()

            TextPreferenceWidget(
                title = stringResource(MR.strings.categories),
                icon = MaterialSymbols.AutoMirroredRounded.Label,
                onPreferenceClick = {
                    onDismissRequest()
                    navigator.push(CategoryRoute)
                },
            )
            TextPreferenceWidget(
                title = stringResource(MR.strings.label_stats),
                icon = MaterialSymbols.Rounded.QueryStats,
                onPreferenceClick = {
                    onDismissRequest()
                    navigator.push(StatsRoute)
                },
            )
            TextPreferenceWidget(
                title = stringResource(MR.strings.label_data_storage),
                icon = MaterialSymbols.Rounded.Storage,
                onPreferenceClick = {
                    onDismissRequest()
                    navigator.openSettings(SettingsDataScreen, isTabletUi)
                },
            )
            TextPreferenceWidget(
                title = stringResource(MR.strings.pref_category_about),
                icon = MaterialSymbols.Rounded.Info,
                onPreferenceClick = {
                    onDismissRequest()
                    navigator.openSettings(AboutRoute, isTabletUi)
                },
            )
        }
    }
}
