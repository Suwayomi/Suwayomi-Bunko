/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.manga.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FlipToBack
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.manga.model.Manga
import dev.bunko.i18n.MR
import dev.bunko.ui.base.category.CategorySelectDialog
import dev.bunko.ui.base.chapter.ChapterDownloadItem
import dev.bunko.domain.offline.model.OfflineState
import dev.bunko.ui.base.chapter.ChapterDownloadState
import dev.bunko.ui.base.navigation.Action
import dev.bunko.ui.base.navigation.ActionGroup
import dev.bunko.ui.base.navigation.ActionItem
import androidx.activity.compose.BackHandler
import dev.bunko.ui.base.navigation.OverflowMode
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.uicore.components.bottomBars
import dev.bunko.ui.manga.tracking.MangaTracking
import dev.bunko.ui.manga.tracking.TrackingSheet
import dev.bunko.ui.settings.SettingsTrackingScreen
import dev.bunko.ui.reader.rememberReaderLauncher
import dev.bunko.uicore.components.BottomActionItem
import dev.bunko.uicore.components.BottomActionMenu
import dev.bunko.uicore.components.ErrorScreen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import dev.bunko.uicore.theme.BunkoMotion
import dev.bunko.uicore.components.RefreshBox
import dev.bunko.uicore.components.VerticalScrollbar
import dev.bunko.uicore.components.rememberScrollbarAdapter
import dev.bunko.uicore.icons.BunkoAssets
import dev.bunko.uicore.icons.bunkoassets.DonePrev
import dev.bunko.uicore.resources.stringResource
import cafe.adriel.voyager.navigator.LocalNavigator
import dev.bunko.ui.manga.CategoryChoice
import dev.bunko.ui.manga.ChapterListState
import dev.bunko.ui.manga.ChapterSelectionState
import dev.bunko.ui.manga.MangaActions
import dev.bunko.ui.manga.MangaHeaderState
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.migration.DuplicateMangaDialog
import dev.bunko.ui.migration.MigrationSearchScreen
import androidx.compose.material.icons.rounded.SwapHoriz
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlin.time.Instant
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogMessage
import dev.bunko.ui.base.dialog.rememberDialogState
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.chapter.model.ChapterSort
import dev.bunko.domain.chapter.model.chapterGap
import dev.bunko.domain.library.model.FilterState

@Composable
fun MangaScreenContent(
    header: MangaHeaderState,
    chapterList: ChapterListState,
    selection: ChapterSelectionState,
    categories: CategoryChoice,
    chooseCategoriesRequests: Flow<Unit>,
    sourceMissingPrompts: Flow<Unit>,
    tracking: MangaTracking,
    actions: MangaActions,
    onCoverBitmap: (Bitmap) -> Unit,
) {
    val manga = header.manga
    var trackingOpen by rememberSaveable { mutableStateOf(false) }
    val trackedCount by tracking.activeCount.collectAsStateWithLifecycle()
    val categoryDialogState = rememberDialogState()
    LaunchedEffect(Unit) {
        chooseCategoriesRequests.collect {
            categoryDialogState.show()
        }
    }
    val navigator = LocalNavigator.current
    val migrate: (() -> Unit)? = manga?.let { { navigator?.push(MigrationSearchScreen(it.id, it.title)) } }
    val readerLauncher = rememberReaderLauncher()

    BackHandler(selection.inActionMode) {
        actions.clearSelection()
    }

    var chapterSheetOpen by rememberSaveable { mutableStateOf(false) }
    val deleteDialogState = rememberDialogState()
    val sourceMissingDialogState = rememberDialogState()
    LaunchedEffect(Unit) {
        sourceMissingPrompts.collect {
            snapshotFlow { categoryDialogState.isShowing || deleteDialogState.isShowing }.first { !it }
            sourceMissingDialogState.show()
        }
    }
    val uriHandler = LocalUriHandler.current
    val hasStarted = remember(chapterList.chapters) {
        chapterList.chapters.any { it.chapter.read || it.chapter.lastPageRead > 0 }
    }

    val listState = rememberLazyListState()
    val fadeDistance = with(LocalDensity.current) { TitleFadeDistance.toPx() }
    val titleFade = remember(listState, fadeDistance) {
        {
            if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / fadeDistance).coerceIn(0f, 1f)
        }
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier
            .onKeyEvent {
                if (selection.inActionMode && it.type == KeyEventType.KeyUp && it.key == Key.Escape) {
                    actions.clearSelection()
                    true
                } else {
                    false
                }
            }
            .windowInsetsPadding(
                WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal),
            ),
        topBar = {
            Toolbar(
                name = if (selection.inActionMode) selection.items.size.toString() else manga?.title.orEmpty(),
                isActionMode = selection.inActionMode,
                containerColor = if (selection.inActionMode) null else MaterialTheme.colorScheme.primaryContainer,
                fadeIn = if (selection.inActionMode) null else titleFade,
                actions = {
                    if (selection.inActionMode) {
                        getActionModeActionItems(
                            selectAll = actions::selectAll,
                            invertSelection = actions::invertSelection,
                        )
                    } else {
                        getActionItems(
                            refreshManga = actions::refreshManga,
                            refreshMangaEnabled = !header.isLoading && !header.isRefreshing,
                            downloadNext = actions::downloadNext,
                            downloadUnread = actions::downloadUnread,
                            downloadAll = actions::downloadAll,
                            saveUnreadOffline = actions::saveUnreadOffline,
                            migrate = migrate,
                        )
                    }
                },
                onClose = {
                    if (selection.inActionMode) {
                        actions.clearSelection()
                    } else {
                        navigator?.pop()
                    }
                },
                closeIcon = if (selection.inActionMode) Icons.Rounded.Close else null,
            )
        },
        bottomBar = {
            BottomActionMenu(
                visible = selection.inActionMode,
                items = getBottomActionItems(
                    selectedItems = selection.items,
                    markRead = { actions.markRead(null) },
                    markUnread = { actions.markUnread(null) },
                    bookmarkChapter = { actions.bookmarkChapter(null) },
                    unBookmarkChapter = { actions.unBookmarkChapter(null) },
                    markPreviousAsRead = actions::markPreviousRead,
                    deleteChapter = deleteDialogState::show,
                    downloadChapters = actions::downloadChapters,
                    offlineStates = chapterList.offlineStates,
                    saveOffline = { actions.saveOffline(null) },
                    removeOffline = { actions.removeOffline(null) },
                ),
            )
        },
    ) { padding ->
        RefreshBox(
            isRefreshing = header.isRefreshing,
            onRefresh = actions::refreshManga,
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
            indicatorTopPadding = padding.calculateTopPadding(),
        ) {
            manga.let { manga ->
                if (manga != null) {
                    Box {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            state = listState,
                            contentPadding = WindowInsets.bottomBars.add(WindowInsets(bottom = 88.dp)).asPaddingValues(),
                        ) {
                            item(key = "manga-header") {
                                MangaItem(
                                    manga = manga,
                                    categoriesVisible = manga.inLibrary,
                                    favoriteEnabled = true,
                                    onToggleFavorite = actions::toggleFavorite,
                                    onEditCategories = actions::setCategories,
                                    onCoverBitmap = onCoverBitmap,
                                    topInset = padding.calculateTopPadding(),
                                    onOpenInBrowser = manga.realUrl?.let { url -> { uriHandler.openUri(url) } },
                                    trackedCount = trackedCount,
                                    onOpenTracking = {
                                        tracking.load()
                                        trackingOpen = true
                                    },
                                )
                            }
                            if (chapterList.chapters.isNotEmpty()) {
                                item(key = "chapter-header") {
                                    ChapterHeader(
                                        shownCount = chapterList.displayChapters.size,
                                        totalCount = chapterList.chapters.size,
                                        missingCount = chapterList.missingCount,
                                        customised = chapterList.optionsCustomised,
                                        onOpenSettings = { chapterSheetOpen = true },
                                        enabled = !selection.inActionMode,
                                    )
                                }
                                val showGaps = chapterList.options.showsGaps()
                                chapterList.displayChapters.forEachIndexed { index, chapter ->
                                    val gap = if (showGaps && index > 0) gapBetween(chapterList.displayChapters[index - 1].chapter, chapter.chapter) else 0
                                    if (gap > 0) {
                                        item(key = "gap-${chapter.chapter.id}", contentType = "gap") {
                                            MissingChaptersRow(gap)
                                        }
                                    }
                                    val selected = chapter.chapter.id in selection.ids
                                    item(key = chapter.chapter.id, contentType = "chapter") {
                                        ChapterItem(
                                            chapter,
                                            chapterList.dateTimeFormatter,
                                            selected = selected,
                                            onClick = if (selection.inActionMode) {
                                                {
                                                    if (selected) {
                                                        actions.unselectChapter(it)
                                                    } else {
                                                        actions.selectChapter(it)
                                                    }
                                                }
                                            } else {
                                                { readerLauncher.launch(it, manga.id) }
                                            },
                                            onClickDownload = actions::downloadChapter,
                                            onClickDeleteChapter = actions::deleteDownload,
                                            onClickStopDownload = actions::stopDownloadingChapter,
                                            offlineState = chapterList.offlineStates[chapter.chapter.id],
                                            onSaveOffline = actions::saveOffline,
                                            onRemoveOffline = actions::removeOffline,
                                            onLongClick = { if (selection.inActionMode) actions.longPressChapter(it) else actions.selectChapter(it) },
                                            onUnselectChapter = actions::unselectChapter,
                                            display = chapterList.options.display,
                                        )
                                    }
                                }
                            } else if (header.isLoading) {
                                item(key = "chapter-skeleton", contentType = "skeleton") {
                                    ChapterListSkeleton()
                                }
                            } else {
                                item {
                                    ErrorScreen(
                                        stringResource(MR.strings.no_chapters_found),
                                        Modifier.height(400.dp).fillMaxWidth(),
                                        retry = actions::loadChapters,
                                    )
                                }
                            }
                        }
                        VerticalScrollbar(
                            modifier = Modifier.align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .windowInsetsPadding(
                                    WindowInsets.bottomBars,
                                ),
                            adapter = rememberScrollbarAdapter(listState),
                        )
                        val isAtTop by remember {
                            derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
                        }
                        if (chapterList.resumeChapter != null && !selection.inActionMode) {
                            ExtendedFloatingActionButton(
                                onClick = { readerLauncher.launch(chapterList.resumeChapter.chapter.id, manga.id) },
                                expanded = isAtTop,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                icon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                                text = {
                                    Text(
                                        stringResource(
                                            if (hasStarted) MR.strings.action_resume else MR.strings.action_start,
                                        ),
                                    )
                                },
                                modifier = Modifier.align(Alignment.BottomEnd)
                                    .windowInsetsPadding(
                                        WindowInsets.bottomBars,
                                    )
                                    .padding(16.dp),
                            )
                        }
                    }
                } else if (!header.isLoading) {
                    ErrorScreen(stringResource(MR.strings.failed_manga_fetch), retry = actions::loadManga)
                }
            }
            AnimatedVisibility(
                visible = header.isLoading && manga == null,
                enter = fadeIn(tween(BunkoMotion.MEDIUM_MS)),
                exit = fadeOut(tween(BunkoMotion.MEDIUM_MS)),
            ) {
                MangaScreenSkeleton(topInset = padding.calculateTopPadding())
            }
        }
    }
    CategorySelectDialog(categoryDialogState, categories.available, categories.current, { actions.createCategory(it) }, actions::addFavorite)
    DuplicateMangaDialog(
        title = manga?.title.orEmpty(),
        duplicates = header.duplicates,
        onAddAnyway = actions::addAnyway,
        onMigrate = { duplicate -> manga?.let { navigator?.push(MigrationSearchScreen(duplicate.id, duplicate.title, it.id)) } },
        onOpen = { navigator?.push(MangaScreen(it.id)) },
        onDismiss = actions::dismissDuplicates,
    )
    AppDialog(
        state = deleteDialogState,
        title = null,
        confirm = DialogButton(stringResource(MR.strings.action_delete)) { actions.deleteDownload(null) },
        dismissText = stringResource(MR.strings.action_cancel),
    ) {
        DialogMessage(stringResource(MR.plurals.delete_downloads_confirm, selection.items.size, selection.items.size))
    }
    if (manga != null && migrate != null) {
        AppDialog(
            state = sourceMissingDialogState,
            title = stringResource(MR.strings.migrate_source_missing),
            confirm = DialogButton(stringResource(MR.strings.action_migrate), onClick = migrate),
            dismissText = stringResource(MR.strings.migrate_not_now),
        ) {
            DialogMessage(stringResource(MR.strings.migrate_source_missing_prompt, manga.title))
        }
    }
    if (chapterSheetOpen) {
        ChapterSettingsSheet(
            options = chapterList.options,
            scanlators = chapterList.scanlators,
            actions = actions,
            onDismiss = { chapterSheetOpen = false },
        )
    }
    if (trackingOpen && manga != null) {
        TrackingSheet(
            state = tracking.state.collectAsStateWithLifecycle().value,
            search = tracking.search.collectAsStateWithLifecycle().value,
            mangaTitle = manga.title,
            onDismiss = {
                tracking.closeSearch()
                trackingOpen = false
            },
            onRetry = tracking::load,
            onOpenSettings = {
                trackingOpen = false
                navigator?.push(SettingsTrackingScreen())
            },
            onOpenSearch = tracking::openSearch,
            onSearch = tracking::search,
            onCloseSearch = tracking::closeSearch,
            onBind = tracking::bind,
            onUpdate = tracking::update,
            onUnbind = tracking::unbind,
        )
    }
}

@Composable
@Stable
private fun getActionItems(
    refreshManga: () -> Unit,
    refreshMangaEnabled: Boolean,
    downloadNext: (Int) -> Unit,
    downloadUnread: () -> Unit,
    downloadAll: () -> Unit,
    saveUnreadOffline: (Int?) -> Unit,
    migrate: (() -> Unit)?,
): ImmutableList<Action> =
    listOf(
        ActionItem(
            name = stringResource(MR.strings.action_refresh_manga),
            icon = Icons.Rounded.Refresh,
            overflowMode = OverflowMode.NEVER_OVERFLOW,
            doAction = refreshManga,
            enabled = refreshMangaEnabled,
        ),
        ActionGroup(
            name = stringResource(MR.strings.action_download),
            icon = Icons.Rounded.Download,
            actions = listOf(
                ActionItem(
                    name = stringResource(MR.strings.download_1),
                    doAction = { downloadNext(1) },
                ),
                ActionItem(
                    name = stringResource(MR.strings.download_5),
                    doAction = { downloadNext(5) },
                ),
                ActionItem(
                    name = stringResource(MR.strings.download_10),
                    doAction = { downloadNext(10) },
                ),
                ActionItem(
                    name = stringResource(MR.strings.download_unread),
                    doAction = downloadUnread,
                ),
                ActionItem(
                    name = stringResource(MR.strings.download_all),
                    doAction = downloadAll,
                ),
                ActionItem(
                    name = stringResource(MR.strings.offline_save_next_5),
                    doAction = { saveUnreadOffline(5) },
                ),
                ActionItem(
                    name = stringResource(MR.strings.offline_save_next_10),
                    doAction = { saveUnreadOffline(10) },
                ),
                ActionItem(
                    name = stringResource(MR.strings.offline_save_unread),
                    doAction = { saveUnreadOffline(null) },
                ),
            ).toImmutableList(),
        ),
        ActionItem(
            name = stringResource(MR.strings.action_migrate),
            icon = Icons.Rounded.SwapHoriz,
            overflowMode = OverflowMode.ALWAYS_OVERFLOW,
            doAction = { migrate?.invoke() },
            enabled = migrate != null,
        ),
    ).toImmutableList()

@Composable
@Stable
private fun getActionModeActionItems(
    selectAll: () -> Unit,
    invertSelection: () -> Unit,
): ImmutableList<ActionItem> =
    listOf(
        ActionItem(
            name = stringResource(MR.strings.action_select_all),
            icon = Icons.Rounded.SelectAll,
            doAction = selectAll,
        ),
        ActionItem(
            name = stringResource(MR.strings.action_select_inverse),
            icon = Icons.Rounded.FlipToBack,
            doAction = invertSelection,
        ),
    ).toImmutableList()

@Composable
@Stable
private fun getBottomActionItems(
    selectedItems: ImmutableList<ChapterDownloadItem>,
    markRead: () -> Unit,
    markUnread: () -> Unit,
    bookmarkChapter: () -> Unit,
    unBookmarkChapter: () -> Unit,
    markPreviousAsRead: (Int) -> Unit,
    deleteChapter: () -> Unit,
    downloadChapters: () -> Unit,
    offlineStates: Map<Long, OfflineState>,
    saveOffline: () -> Unit,
    removeOffline: () -> Unit,
): ImmutableList<BottomActionItem> =
    listOfNotNull(
        BottomActionItem(
            name = stringResource(MR.strings.action_bookmark),
            icon = Icons.Rounded.BookmarkAdd,
            onClick = bookmarkChapter,
        ).takeIf { selectedItems.fastAny { !it.chapter.bookmarked } },
        BottomActionItem(
            name = stringResource(MR.strings.action_remove_bookmark),
            icon = Icons.Rounded.BookmarkRemove,
            onClick = unBookmarkChapter,
        ).takeIf { selectedItems.fastAny { it.chapter.bookmarked } },
        BottomActionItem(
            name = stringResource(MR.strings.action_mark_as_read),
            icon = Icons.Rounded.DoneAll,
            onClick = markRead,
        ).takeIf { selectedItems.fastAny { !it.chapter.read } },
        BottomActionItem(
            name = stringResource(MR.strings.action_mark_as_unread),
            icon = Icons.Rounded.RemoveDone,
            onClick = markUnread,
        ).takeIf { selectedItems.fastAny { it.chapter.read } },
        BottomActionItem(
            name = stringResource(MR.strings.action_mark_previous_read),
            icon = BunkoAssets.DonePrev,
            onClick = { markPreviousAsRead(selectedItems.first().chapter.index) },
        ).takeIf { selectedItems.size == 1 },
        BottomActionItem(
            name = stringResource(MR.strings.action_download),
            icon = Icons.Rounded.Download,
            onClick = downloadChapters,
        ).takeIf { selectedItems.fastAny { it.downloadState.value == ChapterDownloadState.NotDownloaded } },
        BottomActionItem(
            name = stringResource(MR.strings.action_delete),
            icon = Icons.Rounded.Delete,
            onClick = deleteChapter,
        ).takeIf { selectedItems.fastAny { it.downloadState.value == ChapterDownloadState.Downloaded } },
        BottomActionItem(
            name = stringResource(MR.strings.offline_save),
            icon = Icons.Rounded.PhoneAndroid,
            onClick = saveOffline,
        ).takeIf { selectedItems.fastAny { it.chapter.id !in offlineStates } },
        BottomActionItem(
            name = stringResource(MR.strings.offline_remove),
            icon = Icons.Rounded.PhoneAndroid,
            onClick = removeOffline,
        ).takeIf { selectedItems.fastAny { it.chapter.id in offlineStates } },
    ).toImmutableList()

private val TitleFadeDistance = 80.dp

// gaps only mean something when the list is in reading order and nothing besides scanlators is hidden
private fun ChapterListOptions.showsGaps(): Boolean =
    (sort == ChapterSort.SOURCE || sort == ChapterSort.NUMBER) &&
        unread == FilterState.IGNORED &&
        downloaded == FilterState.IGNORED &&
        bookmarked == FilterState.IGNORED

private fun gapBetween(
    previous: Chapter,
    current: Chapter,
): Int = if (previous.chapterNumber >= current.chapterNumber) chapterGap(previous, current) else chapterGap(current, previous)
