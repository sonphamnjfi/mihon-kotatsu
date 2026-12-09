package eu.kanade.presentation.manga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastMap
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.chapterDateTimeText
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.ChapterHeader
import eu.kanade.presentation.manga.components.ExpandableMangaDescription
import eu.kanade.presentation.manga.components.MangaActionRow
import eu.kanade.presentation.manga.components.MangaBottomActionMenu
import eu.kanade.presentation.manga.components.MangaChapterListItem
import eu.kanade.presentation.manga.components.MangaInfoBox
import eu.kanade.presentation.manga.components.MangaToolbar
import eu.kanade.presentation.manga.components.MissingChapterCountListItem
import eu.kanade.presentation.util.formatChapterNumber
import eu.kanade.tachiyomi.data.coil.ChapterPreviewPage
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.getNameForMangaInfo
import eu.kanade.tachiyomi.ui.manga.ChapterList
import eu.kanade.tachiyomi.ui.manga.MangaViewModel
import eu.kanade.tachiyomi.util.system.copyToClipboard
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.TwoPanelBox
import tachiyomi.presentation.core.components.VerticalFastScroller
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.TabText
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.shouldExpandFAB
import tachiyomi.source.local.isLocal
import kotlin.time.Instant

@Composable
fun MangaScreen(
    state: MangaViewModel.State.Success,
    previewPagesState: MangaViewModel.PreviewPagesState,
    snackbarHostState: SnackbarHostState,
    nextUpdate: Instant?,
    isTabletUi: Boolean,
    navigateUp: () -> Unit,
    onChapterClicked: (Chapter) -> Unit,
    onPreviewPageClicked: (Chapter, Int) -> Unit,
    onLoadPreviewPages: (Boolean) -> Unit,
    onLoadNextPreviewChapter: (Boolean) -> Unit,
    onDownloadChapter: ((List<ChapterList.Item>, ChapterDownloadAction) -> Unit)?,
    downloadProgressProvider: (chapterId: Long) -> Int,
    onAddToLibraryClicked: () -> Unit,
    onWebViewClicked: (() -> Unit)?,
    onWebViewLongClicked: (() -> Unit)?,
    onTrackingClicked: () -> Unit,

    // For tags menu
    onTagSearch: (String, Boolean) -> Unit,

    onFilterButtonClicked: () -> Unit,
    onRefresh: () -> Unit,
    onContinueReading: () -> Unit,
    onSearch: (query: String, global: Boolean) -> Unit,
    onAuthorSearch: (query: String, global: Boolean) -> Unit,

    // For cover dialog
    onCoverClicked: () -> Unit,

    // For top action menu
    onShareClicked: (() -> Unit)?,
    onDownloadClicked: (() -> Unit)?,
    onDownloadQueueClicked: () -> Unit,
    onEditCategoryClicked: (() -> Unit)?,
    onEditFetchIntervalClicked: (() -> Unit)?,
    onMigrateClicked: (() -> Unit)?,
    onEditNotesClicked: () -> Unit,

    // For bottom action menu
    onMultiMarkAsReadClicked: (List<Chapter>, markAsRead: Boolean) -> Unit,
    onMarkPreviousAsReadClicked: (Chapter) -> Unit,
    onMultiDeleteClicked: (List<Chapter>) -> Unit,

    // Chapter selection
    onChapterSelected: (ChapterList.Item, Boolean, Boolean) -> Unit,
    onAllChapterSelected: (Boolean) -> Unit,
    onInvertSelection: () -> Unit,
) {
    val context = LocalContext.current
    val onCopyTagToClipboard: (tag: String) -> Unit = {
        if (it.isNotEmpty()) {
            context.copyToClipboard(it, it)
        }
    }

    if (!isTabletUi) {
        MangaScreenSmallImpl(
            state = state,
            previewPagesState = previewPagesState,
            snackbarHostState = snackbarHostState,
            nextUpdate = nextUpdate,
            navigateUp = navigateUp,
            onChapterClicked = onChapterClicked,
            onPreviewPageClicked = onPreviewPageClicked,
            onLoadPreviewPages = onLoadPreviewPages,
            onLoadNextPreviewChapter = onLoadNextPreviewChapter,
            onDownloadChapter = onDownloadChapter,
            downloadProgressProvider = downloadProgressProvider,
            onAddToLibraryClicked = onAddToLibraryClicked,
            onWebViewClicked = onWebViewClicked,
            onWebViewLongClicked = onWebViewLongClicked,
            onTrackingClicked = onTrackingClicked,
            onTagSearch = onTagSearch,
            onCopyTagToClipboard = onCopyTagToClipboard,
            onFilterClicked = onFilterButtonClicked,
            onRefresh = onRefresh,
            onContinueReading = onContinueReading,
            onSearch = onSearch,
            onAuthorSearch = onAuthorSearch,
            onCoverClicked = onCoverClicked,
            onShareClicked = onShareClicked,
            onDownloadClicked = onDownloadClicked,
            onDownloadQueueClicked = onDownloadQueueClicked,
            onEditCategoryClicked = onEditCategoryClicked,
            onEditIntervalClicked = onEditFetchIntervalClicked,
            onMigrateClicked = onMigrateClicked,
            onEditNotesClicked = onEditNotesClicked,
            onMultiMarkAsReadClicked = onMultiMarkAsReadClicked,
            onMarkPreviousAsReadClicked = onMarkPreviousAsReadClicked,
            onMultiDeleteClicked = onMultiDeleteClicked,
            onChapterSelected = onChapterSelected,
            onAllChapterSelected = onAllChapterSelected,
            onInvertSelection = onInvertSelection,
        )
    } else {
        MangaScreenLargeImpl(
            state = state,
            previewPagesState = previewPagesState,
            snackbarHostState = snackbarHostState,
            nextUpdate = nextUpdate,
            navigateUp = navigateUp,
            onChapterClicked = onChapterClicked,
            onPreviewPageClicked = onPreviewPageClicked,
            onLoadPreviewPages = onLoadPreviewPages,
            onLoadNextPreviewChapter = onLoadNextPreviewChapter,
            onDownloadChapter = onDownloadChapter,
            downloadProgressProvider = downloadProgressProvider,
            onAddToLibraryClicked = onAddToLibraryClicked,
            onWebViewClicked = onWebViewClicked,
            onWebViewLongClicked = onWebViewLongClicked,
            onTrackingClicked = onTrackingClicked,
            onTagSearch = onTagSearch,
            onCopyTagToClipboard = onCopyTagToClipboard,
            onFilterButtonClicked = onFilterButtonClicked,
            onRefresh = onRefresh,
            onContinueReading = onContinueReading,
            onSearch = onSearch,
            onAuthorSearch = onAuthorSearch,
            onCoverClicked = onCoverClicked,
            onShareClicked = onShareClicked,
            onDownloadClicked = onDownloadClicked,
            onDownloadQueueClicked = onDownloadQueueClicked,
            onEditCategoryClicked = onEditCategoryClicked,
            onEditIntervalClicked = onEditFetchIntervalClicked,
            onMigrateClicked = onMigrateClicked,
            onEditNotesClicked = onEditNotesClicked,
            onMultiMarkAsReadClicked = onMultiMarkAsReadClicked,
            onMarkPreviousAsReadClicked = onMarkPreviousAsReadClicked,
            onMultiDeleteClicked = onMultiDeleteClicked,
            onChapterSelected = onChapterSelected,
            onAllChapterSelected = onAllChapterSelected,
            onInvertSelection = onInvertSelection,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MangaScreenSmallImpl(
    state: MangaViewModel.State.Success,
    previewPagesState: MangaViewModel.PreviewPagesState,
    snackbarHostState: SnackbarHostState,
    nextUpdate: Instant?,
    navigateUp: () -> Unit,
    onChapterClicked: (Chapter) -> Unit,
    onPreviewPageClicked: (Chapter, Int) -> Unit,
    onLoadPreviewPages: (Boolean) -> Unit,
    onLoadNextPreviewChapter: (Boolean) -> Unit,
    onDownloadChapter: ((List<ChapterList.Item>, ChapterDownloadAction) -> Unit)?,
    downloadProgressProvider: (chapterId: Long) -> Int,
    onAddToLibraryClicked: () -> Unit,
    onWebViewClicked: (() -> Unit)?,
    onWebViewLongClicked: (() -> Unit)?,
    onTrackingClicked: () -> Unit,

    // For tags menu
    onTagSearch: (String, Boolean) -> Unit,
    onCopyTagToClipboard: (tag: String) -> Unit,

    onFilterClicked: () -> Unit,
    onRefresh: () -> Unit,
    onContinueReading: () -> Unit,
    onSearch: (query: String, global: Boolean) -> Unit,
    onAuthorSearch: (query: String, global: Boolean) -> Unit,

    // For cover dialog
    onCoverClicked: () -> Unit,

    // For top action menu
    onShareClicked: (() -> Unit)?,
    onDownloadClicked: (() -> Unit)?,
    onDownloadQueueClicked: () -> Unit,
    onEditCategoryClicked: (() -> Unit)?,
    onEditIntervalClicked: (() -> Unit)?,
    onMigrateClicked: (() -> Unit)?,
    onEditNotesClicked: () -> Unit,

    // For bottom action menu
    onMultiMarkAsReadClicked: (List<Chapter>, markAsRead: Boolean) -> Unit,
    onMarkPreviousAsReadClicked: (Chapter) -> Unit,
    onMultiDeleteClicked: (List<Chapter>) -> Unit,

    // Chapter selection
    onChapterSelected: (ChapterList.Item, Boolean, Boolean) -> Unit,
    onAllChapterSelected: (Boolean) -> Unit,
    onInvertSelection: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val windowHeightDp = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()
    val horizontalInsets = WindowInsets.systemBars
        .only(WindowInsetsSides.Horizontal)
        .asPaddingValues()

    var topBarHeight by remember { mutableIntStateOf(0) }
    val topPadding = if (topBarHeight > 0) {
        with(density) { topBarHeight.toDp() }
    } else {
        statusBarTop + 64.dp
    }
    val sheetPeekHeight = (windowHeightDp * 0.36f).coerceIn(220.dp, 320.dp) + navBarBottom
    val maxSheetHeight = (windowHeightDp - topPadding).coerceAtLeast(320.dp)

    val infoScrollState = rememberScrollState()
    val chapterListState = rememberLazyListState()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val sheetState = rememberStandardBottomSheetState(
        initialValue = SheetValue.PartiallyExpanded,
        skipHiddenState = true,
    )
    val bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = sheetState,
        snackbarHostState = snackbarHostState,
    )

    val (chapters, listItem, isAnySelected) = remember(state) {
        Triple(
            first = state.processedChapters,
            second = state.chapterListItems,
            third = state.isAnySelected,
        )
    }

    LaunchedEffect(pagerState.currentPage, state.chapters.size) {
        if (pagerState.currentPage == 1) {
            onLoadPreviewPages(false)
        }
    }

    val isSheetExpanded by remember {
        derivedStateOf {
            sheetState.targetValue == SheetValue.Expanded ||
                sheetState.currentValue == SheetValue.Expanded
        }
    }

    BackHandler(enabled = isAnySelected || isSheetExpanded) {
        if (isAnySelected) {
            onAllChapterSelected(false)
        } else {
            scope.launch { sheetState.partialExpand() }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BottomSheetScaffold(
            scaffoldState = bottomSheetScaffoldState,
            sheetPeekHeight = sheetPeekHeight,
            sheetMaxWidth = Dp.Unspecified,
            sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            sheetContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            sheetDragHandle = null,
            snackbarHost = { SnackbarHost(hostState = it) },
            sheetContent = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(maxSheetHeight),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        BottomSheetDefaults.DragHandle()
                    }

                    MangaChaptersAndImagesTabs(
                        pagerState = pagerState,
                        chapterCount = chapters.size,
                        previewPagesState = previewPagesState,
                    )

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.Top,
                    ) { page ->
                        when (page) {
                            0 -> {
                                VerticalFastScroller(
                                    listState = chapterListState,
                                    topContentPadding = 0.dp,
                                    endContentPadding = horizontalInsets.calculateEndPadding(layoutDirection),
                                ) {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        state = chapterListState,
                                        contentPadding = PaddingValues(
                                            start = horizontalInsets.calculateStartPadding(layoutDirection),
                                            end = horizontalInsets.calculateEndPadding(layoutDirection),
                                            bottom = navBarBottom + 88.dp,
                                        ),
                                    ) {
                                        item(
                                            key = MangaScreenItem.CHAPTER_HEADER,
                                            contentType = MangaScreenItem.CHAPTER_HEADER,
                                        ) {
                                            ChapterHeader(
                                                enabled = !isAnySelected,
                                                chapterCount = chapters.size,
                                                missingChapterCount = state.missingChapterCount,
                                                onClick = onFilterClicked,
                                            )
                                        }

                                        sharedChapterItems(
                                            manga = state.manga,
                                            chapters = listItem,
                                            isAnyChapterSelected = state.selectedChapters.isNotEmpty(),
                                            onChapterClicked = onChapterClicked,
                                            onDownloadChapter = onDownloadChapter,
                                            downloadProgressProvider = downloadProgressProvider,
                                            onChapterSelected = onChapterSelected,
                                        )
                                    }
                                }
                            }
                            else -> {
                                ChapterPreviewPagesGrid(
                                    sourceId = state.manga.source,
                                    previewPagesState = previewPagesState,
                                    contentPadding = PaddingValues(
                                        start = horizontalInsets.calculateStartPadding(layoutDirection) + 12.dp,
                                        end = horizontalInsets.calculateEndPadding(layoutDirection) + 12.dp,
                                        top = 8.dp,
                                        bottom = navBarBottom + 88.dp,
                                    ),
                                    onPageClicked = onPreviewPageClicked,
                                    onRetry = { onLoadPreviewPages(true) },
                                    onLoadNextChapter = onLoadNextPreviewChapter,
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            PullRefresh(
                refreshing = state.isRefreshingData,
                onRefresh = onRefresh,
                enabled = !isAnySelected,
                indicatorPadding = PaddingValues(top = topPadding),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(infoScrollState)
                        .padding(
                            start = horizontalInsets.calculateStartPadding(layoutDirection),
                            end = horizontalInsets.calculateEndPadding(layoutDirection),
                            bottom = innerPadding.calculateBottomPadding() + 16.dp,
                        ),
                ) {
                    MangaInfoBox(
                        isTabletUi = false,
                        appBarPadding = topPadding,
                        manga = state.manga,
                        source = remember { state.source },
                        sourceName = state.sourceName,
                        isStubSource = remember { state.source is StubSource },
                        onCoverClick = onCoverClicked,
                        doSearch = onSearch,
                        onAuthorSearch = onAuthorSearch,
                    )

                    MangaActionRow(
                        favorite = state.manga.favorite,
                        trackingCount = state.trackingCount,
                        nextUpdate = nextUpdate,
                        isUserIntervalMode = state.manga.fetchInterval < 0,
                        onAddToLibraryClicked = onAddToLibraryClicked,
                        onWebViewClicked = onWebViewClicked,
                        onWebViewLongClicked = onWebViewLongClicked,
                        onTrackingClicked = onTrackingClicked,
                        onEditIntervalClicked = onEditIntervalClicked,
                        onEditCategory = onEditCategoryClicked,
                    )

                    ExpandableMangaDescription(
                        defaultExpandState = state.isFromSource,
                        description = state.manga.description,
                        tagsProvider = { state.manga.genre },
                        notes = state.manga.notes,
                        onTagSearch = onTagSearch,
                        onCopyTagToClipboard = onCopyTagToClipboard,
                        onEditNotes = onEditNotesClicked,
                    )
                }
            }
        }

        val isInfoScrolled by remember {
            derivedStateOf { infoScrollState.value > 0 }
        }
        val titleAlpha by animateFloatAsState(
            targetValue = if (isInfoScrolled || isSheetExpanded) 1f else 0f,
            label = "Top Bar Title",
        )
        val backgroundAlpha by animateFloatAsState(
            targetValue = if (isInfoScrolled || isSheetExpanded) 1f else 0f,
            label = "Top Bar Background",
        )
        MangaToolbar(
            title = state.manga.title,
            hasFilters = state.filterActive,
            navigateUp = navigateUp,
            onClickFilter = onFilterClicked,
            onClickShare = onShareClicked,
            onClickDownload = onDownloadClicked,
            onClickDownloadQueue = onDownloadQueueClicked,
            onClickEditCategory = onEditCategoryClicked,
            onClickRefresh = onRefresh,
            onClickMigrate = onMigrateClicked,
            onClickEditNotes = onEditNotesClicked,
            actionModeCounter = state.selectedChapters.size,
            onCancelActionMode = { onAllChapterSelected(false) },
            onSelectAll = { onAllChapterSelected(true) },
            onInvertSelection = { onInvertSelection() },
            titleAlphaProvider = { titleAlpha },
            backgroundAlphaProvider = { backgroundAlpha },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { topBarHeight = it.height },
        )

        val isFABVisible = state.hasUnreadChapters && !isAnySelected && pagerState.currentPage == 0
        SmallExtendedFloatingActionButton(
            text = {
                Text(
                    text = stringResource(
                        if (state.hasReadChapters) MR.strings.action_resume else MR.strings.action_start,
                    ),
                )
            },
            icon = { Icon(imageVector = MaterialSymbols.RoundedFilled.PlayArrow, contentDescription = null) },
            onClick = onContinueReading,
            expanded = chapterListState.shouldExpandFAB(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp)
                .animateFloatingActionButton(
                    visible = isFABVisible,
                    alignment = Alignment.BottomEnd,
                ),
        )

        SharedMangaBottomActionMenu(
            selected = state.selectedChapters,
            onMultiMarkAsReadClicked = onMultiMarkAsReadClicked,
            onMarkPreviousAsReadClicked = onMarkPreviousAsReadClicked,
            onDownloadChapter = onDownloadChapter,
            onMultiDeleteClicked = onMultiDeleteClicked,
            fillFraction = 1f,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
fun MangaScreenLargeImpl(
    state: MangaViewModel.State.Success,
    previewPagesState: MangaViewModel.PreviewPagesState,
    snackbarHostState: SnackbarHostState,
    nextUpdate: Instant?,
    navigateUp: () -> Unit,
    onChapterClicked: (Chapter) -> Unit,
    onPreviewPageClicked: (Chapter, Int) -> Unit,
    onLoadPreviewPages: (Boolean) -> Unit,
    onLoadNextPreviewChapter: (Boolean) -> Unit,
    onDownloadChapter: ((List<ChapterList.Item>, ChapterDownloadAction) -> Unit)?,
    downloadProgressProvider: (chapterId: Long) -> Int,
    onAddToLibraryClicked: () -> Unit,
    onWebViewClicked: (() -> Unit)?,
    onWebViewLongClicked: (() -> Unit)?,
    onTrackingClicked: () -> Unit,

    // For tags menu
    onTagSearch: (String, Boolean) -> Unit,
    onCopyTagToClipboard: (tag: String) -> Unit,

    onFilterButtonClicked: () -> Unit,
    onRefresh: () -> Unit,
    onContinueReading: () -> Unit,
    onSearch: (query: String, global: Boolean) -> Unit,
    onAuthorSearch: (query: String, global: Boolean) -> Unit,

    // For cover dialog
    onCoverClicked: () -> Unit,

    // For top action menu
    onShareClicked: (() -> Unit)?,
    onDownloadClicked: (() -> Unit)?,
    onDownloadQueueClicked: () -> Unit,
    onEditCategoryClicked: (() -> Unit)?,
    onEditIntervalClicked: (() -> Unit)?,
    onMigrateClicked: (() -> Unit)?,
    onEditNotesClicked: () -> Unit,

    // For bottom action menu
    onMultiMarkAsReadClicked: (List<Chapter>, markAsRead: Boolean) -> Unit,
    onMarkPreviousAsReadClicked: (Chapter) -> Unit,
    onMultiDeleteClicked: (List<Chapter>) -> Unit,

    // Chapter selection
    onChapterSelected: (ChapterList.Item, Boolean, Boolean) -> Unit,
    onAllChapterSelected: (Boolean) -> Unit,
    onInvertSelection: () -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current

    val (chapters, listItem, isAnySelected) = remember(state) {
        Triple(
            first = state.processedChapters,
            second = state.chapterListItems,
            third = state.isAnySelected,
        )
    }

    val insetPadding = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues()
    var topBarHeight by remember { mutableIntStateOf(0) }

    val chapterListState = rememberLazyListState()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    LaunchedEffect(pagerState.currentPage, state.chapters.size) {
        if (pagerState.currentPage == 1) {
            onLoadPreviewPages(false)
        }
    }

    BackHandler(enabled = isAnySelected) {
        onAllChapterSelected(false)
    }

    Scaffold(
        topBar = {
            MangaToolbar(
                modifier = Modifier.onSizeChanged { topBarHeight = it.height },
                title = state.manga.title,
                hasFilters = state.filterActive,
                navigateUp = navigateUp,
                onClickFilter = onFilterButtonClicked,
                onClickShare = onShareClicked,
                onClickDownload = onDownloadClicked,
                onClickDownloadQueue = onDownloadQueueClicked,
                onClickEditCategory = onEditCategoryClicked,
                onClickRefresh = onRefresh,
                onClickMigrate = onMigrateClicked,
                onClickEditNotes = onEditNotesClicked,
                onCancelActionMode = { onAllChapterSelected(false) },
                actionModeCounter = state.selectedChapters.size,
                onSelectAll = { onAllChapterSelected(true) },
                onInvertSelection = { onInvertSelection() },
                titleAlphaProvider = { 1f },
                backgroundAlphaProvider = { 1f },
            )
        },
        bottomBar = {
            // Aligned by its own modifier: a wrapper would always be laid out, and the scaffold then drops the
            // navigation bar inset under the FAB
            SharedMangaBottomActionMenu(
                selected = state.selectedChapters,
                onMultiMarkAsReadClicked = onMultiMarkAsReadClicked,
                onMarkPreviousAsReadClicked = onMarkPreviousAsReadClicked,
                onDownloadChapter = onDownloadChapter,
                onMultiDeleteClicked = onMultiDeleteClicked,
                fillFraction = 0.5f,
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentWidth(Alignment.End),
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            val isFABVisible = state.hasUnreadChapters && !isAnySelected && pagerState.currentPage == 0
            SmallExtendedFloatingActionButton(
                text = {
                    Text(
                        text = stringResource(
                            if (state.hasReadChapters) MR.strings.action_resume else MR.strings.action_start,
                        ),
                    )
                },
                icon = { Icon(imageVector = MaterialSymbols.RoundedFilled.PlayArrow, contentDescription = null) },
                onClick = onContinueReading,
                expanded = chapterListState.shouldExpandFAB(),
                modifier = Modifier.animateFloatingActionButton(
                    visible = isFABVisible,
                    alignment = Alignment.BottomEnd,
                ),
            )
        },
    ) { contentPadding ->
        PullRefresh(
            refreshing = state.isRefreshingData,
            onRefresh = onRefresh,
            enabled = !isAnySelected,
            indicatorPadding = PaddingValues(
                start = insetPadding.calculateStartPadding(layoutDirection),
                top = with(density) { topBarHeight.toDp() },
                end = insetPadding.calculateEndPadding(layoutDirection),
            ),
        ) {
            TwoPanelBox(
                modifier = Modifier.padding(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                ),
                startContent = {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = contentPadding.calculateBottomPadding()),
                    ) {
                        MangaInfoBox(
                            isTabletUi = true,
                            appBarPadding = contentPadding.calculateTopPadding(),
                            manga = state.manga,
                            source = remember { state.source },
                            sourceName = state.sourceName,
                            isStubSource = remember { state.source is StubSource },
                            onCoverClick = onCoverClicked,
                            doSearch = onSearch,
                            onAuthorSearch = onAuthorSearch,
                        )
                        MangaActionRow(
                            favorite = state.manga.favorite,
                            trackingCount = state.trackingCount,
                            nextUpdate = nextUpdate,
                            isUserIntervalMode = state.manga.fetchInterval < 0,
                            onAddToLibraryClicked = onAddToLibraryClicked,
                            onWebViewClicked = onWebViewClicked,
                            onWebViewLongClicked = onWebViewLongClicked,
                            onTrackingClicked = onTrackingClicked,
                            onEditIntervalClicked = onEditIntervalClicked,
                            onEditCategory = onEditCategoryClicked,
                        )
                        ExpandableMangaDescription(
                            defaultExpandState = true,
                            description = state.manga.description,
                            tagsProvider = { state.manga.genre },
                            notes = state.manga.notes,
                            onTagSearch = onTagSearch,
                            onCopyTagToClipboard = onCopyTagToClipboard,
                            onEditNotes = onEditNotesClicked,
                        )
                    }
                },
                endContent = {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = contentPadding.calculateTopPadding()),
                    ) {
                        MangaChaptersAndImagesTabs(
                            pagerState = pagerState,
                            chapterCount = chapters.size,
                            previewPagesState = previewPagesState,
                        )

                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.Top,
                        ) { page ->
                            when (page) {
                                0 -> {
                                    VerticalFastScroller(
                                        listState = chapterListState,
                                        topContentPadding = 0.dp,
                                    ) {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxHeight(),
                                            state = chapterListState,
                                            contentPadding = PaddingValues(
                                                bottom = contentPadding.calculateBottomPadding(),
                                            ),
                                        ) {
                                            item(
                                                key = MangaScreenItem.CHAPTER_HEADER,
                                                contentType = MangaScreenItem.CHAPTER_HEADER,
                                            ) {
                                                ChapterHeader(
                                                    enabled = !isAnySelected,
                                                    chapterCount = chapters.size,
                                                    missingChapterCount = state.missingChapterCount,
                                                    onClick = onFilterButtonClicked,
                                                )
                                            }

                                            sharedChapterItems(
                                                manga = state.manga,
                                                chapters = listItem,
                                                isAnyChapterSelected = state.selectedChapters.isNotEmpty(),
                                                onChapterClicked = onChapterClicked,
                                                onDownloadChapter = onDownloadChapter,
                                                downloadProgressProvider = downloadProgressProvider,
                                                onChapterSelected = onChapterSelected,
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    ChapterPreviewPagesGrid(
                                        sourceId = state.manga.source,
                                        previewPagesState = previewPagesState,
                                        contentPadding = PaddingValues(
                                            start = 12.dp,
                                            end = 12.dp,
                                            top = 8.dp,
                                            bottom = contentPadding.calculateBottomPadding(),
                                        ),
                                        onPageClicked = onPreviewPageClicked,
                                        onRetry = { onLoadPreviewPages(true) },
                                        onLoadNextChapter = onLoadNextPreviewChapter,
                                    )
                                }
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun MangaChaptersAndImagesTabs(
    pagerState: PagerState,
    chapterCount: Int,
    previewPagesState: MangaViewModel.PreviewPagesState,
) {
    val scope = rememberCoroutineScope()
    val imageCount = (previewPagesState as? MangaViewModel.PreviewPagesState.Loaded)?.totalPageCount

    PrimaryTabRow(
        selectedTabIndex = pagerState.currentPage,
        containerColor = Color.Transparent,
    ) {
        Tab(
            selected = pagerState.currentPage == 0,
            onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
            text = {
                TabText(
                    text = stringResource(MR.strings.chapters),
                    badgeCount = chapterCount,
                )
            },
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Tab(
            selected = pagerState.currentPage == 1,
            onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
            text = {
                TabText(
                    text = stringResource(MR.strings.kotatsu_manga_tab_images),
                    badgeCount = imageCount,
                )
            },
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ChapterPreviewPagesGrid(
    sourceId: Long,
    previewPagesState: MangaViewModel.PreviewPagesState,
    contentPadding: PaddingValues,
    onPageClicked: (Chapter, Int) -> Unit,
    onRetry: () -> Unit,
    onLoadNextChapter: (Boolean) -> Unit,
) {
    when (previewPagesState) {
        MangaViewModel.PreviewPagesState.Idle,
        MangaViewModel.PreviewPagesState.Loading,
        -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        MangaViewModel.PreviewPagesState.Empty -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(MR.strings.kotatsu_preview_pages_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        is MangaViewModel.PreviewPagesState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = previewPagesState.message.ifBlank {
                            stringResource(MR.strings.kotatsu_preview_pages_error)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(onClick = onRetry) {
                        Text(text = stringResource(MR.strings.kotatsu_preview_retry))
                    }
                }
            }
        }
        is MangaViewModel.PreviewPagesState.Loaded -> {
            val gridState = rememberLazyGridState()

            LaunchedEffect(
                gridState,
                previewPagesState.hasNextChapter,
                previewPagesState.isLoadingNext,
                previewPagesState.nextChapterError,
                previewPagesState.chapters.size,
            ) {
                if (
                    !previewPagesState.hasNextChapter ||
                    previewPagesState.isLoadingNext ||
                    previewPagesState.nextChapterError != null
                ) {
                    return@LaunchedEffect
                }

                snapshotFlow {
                    val layoutInfo = gridState.layoutInfo
                    val totalItems = layoutInfo.totalItemsCount
                    val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                    val atBottomThreshold = totalItems > 0 && lastVisibleIndex >= totalItems - 6
                    val movedOrShortContent =
                        gridState.firstVisibleItemIndex > 0 ||
                            gridState.firstVisibleItemScrollOffset > 0 ||
                            !gridState.canScrollForward
                    atBottomThreshold && movedOrShortContent
                }.first { it }
                onLoadNextChapter(false)
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                previewPagesState.chapters.forEach { chapterSection ->
                    val chapter = chapterSection.chapter
                    if (chapter.name.isNotBlank()) {
                        item(
                            key = "preview-header-${chapter.id}",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            Text(
                                text = chapter.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        }
                    }

                    items(
                        items = chapterSection.pages,
                        key = { "${chapter.id}-${it.index}" },
                    ) { page ->
                        val shape = RoundedCornerShape(8.dp)
                        Surface(
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(shape)
                                .clickable { onPageClicked(chapter, page.index) },
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                AsyncImage(
                                    model = ChapterPreviewPage(
                                        sourceId = sourceId,
                                        chapterId = chapter.id,
                                        pageIndex = page.index,
                                        pageUrl = page.url,
                                        imageUrl = page.imageUrl,
                                    ),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp),
                                ) {
                                    Text(
                                        text = "${page.index + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (previewPagesState.isLoadingNext) {
                    item(
                        key = "preview-loading-next",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (previewPagesState.nextChapterError != null) {
                    item(
                        key = "preview-error-next",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = previewPagesState.nextChapterError.ifBlank {
                                    stringResource(MR.strings.kotatsu_preview_pages_error)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            OutlinedButton(onClick = { onLoadNextChapter(true) }) {
                                Text(text = stringResource(MR.strings.kotatsu_preview_retry))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedMangaBottomActionMenu(
    selected: List<ChapterList.Item>,
    onMultiMarkAsReadClicked: (List<Chapter>, markAsRead: Boolean) -> Unit,
    onMarkPreviousAsReadClicked: (Chapter) -> Unit,
    onDownloadChapter: ((List<ChapterList.Item>, ChapterDownloadAction) -> Unit)?,
    onMultiDeleteClicked: (List<Chapter>) -> Unit,
    fillFraction: Float,
    modifier: Modifier = Modifier,
) {
    MangaBottomActionMenu(
        visible = selected.isNotEmpty(),
        modifier = modifier.fillMaxWidth(fillFraction),
        onBookmarkClicked = null,
        onRemoveBookmarkClicked = null,
        onMarkAsReadClicked = {
            onMultiMarkAsReadClicked(selected.fastMap { it.chapter }, true)
        }.takeIf { selected.fastAny { !it.chapter.read } },
        onMarkAsUnreadClicked = {
            onMultiMarkAsReadClicked(selected.fastMap { it.chapter }, false)
        }.takeIf { selected.fastAny { it.chapter.read || it.chapter.lastPageRead > 0 } },
        onMarkPreviousAsReadClicked = {
            onMarkPreviousAsReadClicked(selected[0].chapter)
        }.takeIf { selected.size == 1 },
        onDownloadClicked = {
            onDownloadChapter!!(selected.toList(), ChapterDownloadAction.START)
        }.takeIf {
            onDownloadChapter != null && selected.fastAny { it.downloadState != Download.State.DOWNLOADED }
        },
        onDeleteClicked = {
            onMultiDeleteClicked(selected.fastMap { it.chapter })
        }.takeIf {
            selected.fastAny { it.downloadState == Download.State.DOWNLOADED }
        },
    )
}

private fun LazyListScope.sharedChapterItems(
    manga: Manga,
    chapters: List<ChapterList>,
    isAnyChapterSelected: Boolean,
    onChapterClicked: (Chapter) -> Unit,
    onDownloadChapter: ((List<ChapterList.Item>, ChapterDownloadAction) -> Unit)?,
    downloadProgressProvider: (chapterId: Long) -> Int,
    onChapterSelected: (ChapterList.Item, Boolean, Boolean) -> Unit,
) {
    items(
        items = chapters,
        key = { item ->
            when (item) {
                is ChapterList.MissingCount -> "missing-count-${item.id}"
                is ChapterList.Item -> "chapter-${item.id}"
            }
        },
        contentType = { MangaScreenItem.CHAPTER },
    ) { item ->
        val haptic = LocalHapticFeedback.current

        when (item) {
            is ChapterList.MissingCount -> {
                MissingChapterCountListItem(count = item.count)
            }
            is ChapterList.Item -> {
                MangaChapterListItem(
                    title = if (manga.displayMode == Manga.CHAPTER_DISPLAY_NUMBER) {
                        stringResource(
                            MR.strings.display_mode_chapter,
                            formatChapterNumber(item.chapter.chapterNumber),
                        )
                    } else {
                        item.chapter.name
                    },
                    date = chapterDateTimeText(item.chapter.dateUpload),
                    readProgress = item.chapter.lastPageRead
                        .takeIf { !item.chapter.read && it > 0L }
                        ?.let {
                            stringResource(
                                MR.strings.chapter_progress,
                                it + 1,
                            )
                        },
                    scanlator = item.chapter.scanlator.takeIf { !it.isNullOrBlank() },
                    read = item.chapter.read,
                    bookmark = false,
                    selected = item.selected,
                    downloadIndicatorEnabled = !isAnyChapterSelected && !manga.isLocal(),
                    downloadStateProvider = { item.downloadState },
                    downloadProgressProvider = { downloadProgressProvider(item.id) },
                    onLongClick = {
                        onChapterSelected(item, !item.selected, true)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onClick = {
                        onChapterItemClick(
                            chapterItem = item,
                            isAnyChapterSelected = isAnyChapterSelected,
                            onToggleSelection = { onChapterSelected(item, !item.selected, false) },
                            onChapterClicked = onChapterClicked,
                        )
                    },
                    onDownloadClick = if (onDownloadChapter != null) {
                        { onDownloadChapter(listOf(item), it) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

private fun onChapterItemClick(
    chapterItem: ChapterList.Item,
    isAnyChapterSelected: Boolean,
    onToggleSelection: (Boolean) -> Unit,
    onChapterClicked: (Chapter) -> Unit,
) {
    when {
        chapterItem.selected -> onToggleSelection(false)
        isAnyChapterSelected -> onToggleSelection(true)
        else -> onChapterClicked(chapterItem.chapter)
    }
}
