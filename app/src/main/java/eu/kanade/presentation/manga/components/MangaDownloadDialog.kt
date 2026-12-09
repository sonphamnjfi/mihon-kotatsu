package eu.kanade.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.manga.ChapterList
import eu.kanade.tachiyomi.ui.manga.ChapterRangeParser
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

private enum class MangaDownloadMode {
    ALL,
    CUSTOM,
}

@Composable
fun MangaDownloadDialog(
    chapters: List<ChapterList.Item>,
    onDismissRequest: () -> Unit,
    onDownloadChapters: (List<Chapter>) -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(MangaDownloadMode.ALL) }
    var rangeInput by rememberSaveable { mutableStateOf("") }

    val allChapters = remember(chapters) { chapters.map { it.chapter } }
    val undownloadedIds = remember(chapters) {
        chapters.asSequence()
            .filter { it.downloadState != Download.State.DOWNLOADED }
            .map { it.id }
            .toHashSet()
    }
    val allUndownloaded = remember(allChapters, undownloadedIds) {
        allChapters.filter { it.id in undownloadedIds }
    }

    val parseResult = remember(rangeInput) { ChapterRangeParser.parse(rangeInput) }
    val matchedChapters = remember(allChapters, parseResult) {
        when (parseResult) {
            is ChapterRangeParser.ParseResult.Valid -> ChapterRangeParser.selectChapters(
                allChapters,
                parseResult.selectors,
            )
            else -> emptyList()
        }
    }
    val matchedUndownloaded = remember(matchedChapters, undownloadedIds) {
        matchedChapters.filter { it.id in undownloadedIds }
    }

    val chaptersToDownload = when (mode) {
        MangaDownloadMode.ALL -> allUndownloaded
        MangaDownloadMode.CUSTOM -> matchedUndownloaded
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = stringResource(MR.strings.manga_download))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { mode = MangaDownloadMode.ALL }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = mode == MangaDownloadMode.ALL,
                        onClick = { mode = MangaDownloadMode.ALL },
                    )
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text(
                            text = stringResource(MR.strings.kotatsu_download_all),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(
                                MR.strings.kotatsu_download_all_summary,
                                allChapters.size,
                                allUndownloaded.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { mode = MangaDownloadMode.CUSTOM }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = mode == MangaDownloadMode.CUSTOM,
                        onClick = { mode = MangaDownloadMode.CUSTOM },
                    )
                    Text(
                        text = stringResource(MR.strings.kotatsu_download_custom),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }

                if (mode == MangaDownloadMode.CUSTOM) {
                    val isError = parseResult is ChapterRangeParser.ParseResult.Invalid ||
                        (parseResult is ChapterRangeParser.ParseResult.Valid && matchedChapters.isEmpty())
                    val supportingText = when (parseResult) {
                        ChapterRangeParser.ParseResult.Empty ->
                            stringResource(MR.strings.kotatsu_download_range_helper)
                        ChapterRangeParser.ParseResult.Invalid ->
                            stringResource(MR.strings.kotatsu_download_range_invalid)
                        is ChapterRangeParser.ParseResult.Valid -> {
                            if (matchedChapters.isEmpty()) {
                                stringResource(MR.strings.kotatsu_download_range_no_match)
                            } else {
                                stringResource(
                                    MR.strings.kotatsu_download_range_matched,
                                    matchedChapters.size,
                                    matchedUndownloaded.size,
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = rangeInput,
                        onValueChange = { rangeInput = it },
                        singleLine = true,
                        placeholder = {
                            Text(text = stringResource(MR.strings.kotatsu_download_range_placeholder))
                        },
                        isError = isError,
                        supportingText = {
                            Text(text = supportingText)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDownloadChapters(chaptersToDownload)
                    onDismissRequest()
                },
                enabled = chaptersToDownload.isNotEmpty(),
            ) {
                Text(text = stringResource(MR.strings.action_download))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}
