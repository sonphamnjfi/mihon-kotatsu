package eu.kanade.presentation.download

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.DeleteSweep
import mihon.icons.materialsymbols.roundedfilled.Pause
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Pill
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun QuickDownloadQueueActionButton(
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val downloadManager = remember { context.appGraph.downloadManager }
    val queue by downloadManager.queueState.collectAsState()
    val isRunning by downloadManager.isDownloaderRunning.collectAsState(initial = false)
    val label = stringResource(MR.strings.label_download_queue)

    TooltipBox(
        positionProvider = rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip {
                Text(label)
            }
        },
        state = rememberTooltipState(),
        focusable = false,
    ) {
        IconButton(onClick = onClick) {
            BadgedBox(
                badge = {
                    if (queue.isNotEmpty()) {
                        Badge {
                            Text(text = if (queue.size > 99) "99+" else "${queue.size}")
                        }
                    }
                },
            ) {
                Icon(
                    imageVector = MaterialSymbols.AutoMirroredRounded.FormatListBulleted,
                    tint = if (isRunning && queue.isNotEmpty()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        LocalContentColor.current
                    },
                    contentDescription = label,
                )
            }
        }
    }
}

@Composable
fun QuickDownloadQueueSheet(
    onDismissRequest: () -> Unit,
    onOpenFullQueue: () -> Unit,
) {
    val context = LocalContext.current
    val downloadManager = remember { context.appGraph.downloadManager }
    val queue by downloadManager.queueState.collectAsState()
    val isRunning by downloadManager.isDownloaderRunning.collectAsState(initial = false)
    val scope = rememberCoroutineScope()

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.label_download_queue),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (queue.isNotEmpty()) {
                    Pill(
                        text = "${queue.size}",
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Box(modifier = Modifier.weight(1f))
                if (queue.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            if (isRunning) {
                                scope.launch { downloadManager.pauseDownloads() }
                            } else {
                                downloadManager.startDownloads()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (isRunning) {
                                MaterialSymbols.RoundedFilled.Pause
                            } else {
                                MaterialSymbols.RoundedFilled.PlayArrow
                            },
                            contentDescription = stringResource(
                                if (isRunning) MR.strings.action_pause else MR.strings.action_resume,
                            ),
                        )
                    }
                    IconButton(
                        onClick = { scope.launch { downloadManager.clearQueue() } },
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.DeleteSweep,
                            contentDescription = stringResource(MR.strings.action_cancel_all),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        onDismissRequest()
                        onOpenFullQueue()
                    },
                ) {
                    Icon(
                        imageVector = MaterialSymbols.AutoMirroredRounded.OpenInNew,
                        contentDescription = stringResource(MR.strings.kotatsu_download_queue_open_full),
                    )
                }
            }

            HorizontalDivider()

            if (queue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(MR.strings.information_no_downloads),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(
                        items = queue,
                        key = { it.chapter.id },
                    ) { download ->
                        QuickDownloadQueueItemRow(
                            download = download,
                            onCancel = {
                                scope.launch { downloadManager.cancelQueuedDownloads(listOf(download)) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickDownloadQueueItemRow(
    download: Download,
    onCancel: () -> Unit,
) {
    val status by download.statusFlow.collectAsState()
    val progress by remember(download) { download.quickProgressFlow() }.collectAsState(null)
    val animatedProgress by animateFloatAsState(progress?.fraction ?: 0f, label = "quick_download_progress")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                Text(
                    text = download.manga.title,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (status == Download.State.ERROR) {
                    Text(
                        text = stringResource(MR.strings.download_notifier_title_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    progress?.let {
                        Text(
                            text = "${it.downloadedPages}/${it.pageCount}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Text(
                text = download.chapter.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            )
        }
        IconButton(onClick = onCancel) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Close,
                contentDescription = stringResource(MR.strings.action_cancel),
            )
        }
    }
}

private class QuickPagesProgress(
    val pageCount: Int,
    val downloadedPages: Int,
    totalProgress: Int,
) {
    val fraction = if (pageCount == 0) 0f else totalProgress / (pageCount * 100f)
}

private fun Download.quickProgressFlow() = pagesFlow.flatMapLatest { pages ->
    when {
        pages == null -> flowOf(null)
        pages.isEmpty() -> flowOf(QuickPagesProgress(pageCount = 0, downloadedPages = 0, totalProgress = 0))
        else ->
            combine(pages.map { page -> combine(page.statusFlow, page.progressFlow, ::Pair) }) { states ->
                QuickPagesProgress(
                    pageCount = pages.size,
                    downloadedPages = states.count { (status, _) -> status == Page.State.Ready },
                    totalProgress = states.sumOf { (_, progress) -> progress },
                )
            }
    }
}
