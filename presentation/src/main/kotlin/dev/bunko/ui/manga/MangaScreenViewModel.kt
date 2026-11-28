/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.manga

import dev.bunko.ui.base.userMessage
import dev.bunko.core.util.DateHandler
import dev.bunko.domain.category.interactor.AddMangaToCategory
import dev.bunko.domain.category.interactor.CreateCategory
import dev.bunko.domain.category.interactor.GetCategories
import dev.bunko.domain.category.interactor.GetMangaCategories
import dev.bunko.domain.category.interactor.RemoveMangaFromCategory
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.chapter.interactor.DeleteChapterDownload
import dev.bunko.domain.chapter.interactor.GetChapters
import dev.bunko.domain.chapter.interactor.RefreshChapters
import dev.bunko.domain.chapter.interactor.UpdateChapter
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.model.ChapterDisplay
import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.chapter.model.ChapterSort
import dev.bunko.domain.chapter.model.applyChapterOptions
import dev.bunko.domain.chapter.model.missingChapterCount
import dev.bunko.domain.chapter.model.scanlators
import dev.bunko.domain.chapter.model.withoutExcludedScanlators
import dev.bunko.domain.library.model.FilterState
import dev.bunko.domain.download.interactor.BatchChapterDownload
import dev.bunko.domain.download.interactor.QueueChapterDownload
import dev.bunko.domain.download.interactor.StopChapterDownload
import dev.bunko.domain.download.service.DownloadService
import dev.bunko.domain.library.interactor.AddMangaToLibrary
import dev.bunko.domain.library.interactor.RemoveMangaFromLibrary
import dev.bunko.domain.library.service.LibraryPreferences
import dev.bunko.domain.manga.interactor.GetDuplicateLibraryManga
import dev.bunko.domain.manga.interactor.GetManga
import dev.bunko.domain.manga.interactor.RefreshManga
import dev.bunko.domain.manga.interactor.SetChapterListOptions
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.source.interactor.GetSourceList
import dev.bunko.domain.track.interactor.Tracking
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.ui.base.chapter.ChapterDownloadItem
import dev.bunko.ui.base.chapter.ChapterDownloadState
import dev.bunko.ui.base.chapter.ChapterSelection
import dev.bunko.ui.base.model.StableHolder
import dev.bunko.ui.base.offline.OfflineChapters
import dev.bunko.ui.base.offline.OfflineState
import dev.bunko.ui.manga.tracking.MangaTracking
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import com.diamondedge.logging.logging
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import dev.bunko.ui.manga.accent.CoverAccents
import dev.bunko.ui.reader.ReaderProgressSync
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

@OptIn(FlowPreview::class)
@Inject
class MangaScreenViewModel(
    private val dateHandler: DateHandler,
    private val getManga: GetManga,
    private val refreshManga: RefreshManga,
    private val getChapters: GetChapters,
    private val refreshChapters: RefreshChapters,
    private val updateChapter: UpdateChapter,
    private val progressSync: ReaderProgressSync,
    private val queueChapterDownload: QueueChapterDownload,
    private val stopChapterDownload: StopChapterDownload,
    private val deleteChapterDownload: DeleteChapterDownload,
    private val getCategories: GetCategories,
    private val getMangaCategories: GetMangaCategories,
    private val addMangaToCategory: AddMangaToCategory,
    private val createCategory: CreateCategory,
    private val removeMangaFromCategory: RemoveMangaFromCategory,
    private val addMangaToLibrary: AddMangaToLibrary,
    private val removeMangaFromLibrary: RemoveMangaFromLibrary,
    private val getDuplicateLibraryManga: GetDuplicateLibraryManga,
    private val batchChapterDownload: BatchChapterDownload,
    private val offlineChapters: OfflineChapters,
    private val setChapterListOptions: SetChapterListOptions,
    private val getSourceList: GetSourceList,
    val coverAccents: CoverAccents,
    trackingInteractor: Tracking,
    serverPreferences: ServerPreferences,
    uiPreferences: UiPreferences,
    libraryPreferences: LibraryPreferences,
    contextWrapper: ContextWrapper,
    @Assisted private val params: Params,
) : ViewModel(contextWrapper) {
    private val _manga = MutableStateFlow<Manga?>(null)
    val manga = _manga.asStateFlow()

    private val _chapters = MutableStateFlow<ImmutableList<ChapterDownloadItem>>(persistentListOf())
    val chapters = _chapters.asStateFlow()

    val offlineStates = offlineChapters.states

    private val chapterDefaults = libraryPreferences.chapterListDefaults()

    // changes() only fires on writes; combine needs a current value or it never emits
    private val chapterDefaultsState = chapterDefaults.stateIn(scope)
    private val localOptions = MutableStateFlow<LocalOptions>(LocalOptions.Stored)

    val chapterOptions = combine(manga, localOptions, chapterDefaultsState) { manga, local, default ->
        when (local) {
            LocalOptions.Stored -> manga?.meta?.chapterOptions ?: default
            LocalOptions.FollowDefault -> default
            is LocalOptions.Custom -> local.options
        }
    }.stateIn(scope, SharingStarted.Eagerly, chapterDefaults.get())

    val chapterOptionsCustomised = combine(chapterOptions, chapterDefaultsState) { options, default -> options != default }
        .stateIn(scope, SharingStarted.Eagerly, false)

    val displayChapters = combine(chapters, chapterOptions, offlineStates) { chapters, options, offline ->
        chapters.applyChapterOptions(options, { it.chapter }) { offline[it.id] == OfflineState.Downloaded }
            .toImmutableList()
    }.stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    val scanlators = chapters.map { items -> items.map { it.chapter }.scanlators().toImmutableList() }
        .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    // counted on the groups being read, other filters would open fake gaps
    val missingChapterCount = combine(chapters, chapterOptions) { chapters, options ->
        chapters.map { it.chapter }.withoutExcludedScanlators(options).missingChapterCount()
    }.stateIn(scope, SharingStarted.Eagerly, 0)

    val resumeChapter = combine(chapters, chapterOptions) { chapters, options ->
        chapters.withoutExcludedScanlators(options) { it.chapter }
            .filter { !it.chapter.read }
            .minByOrNull { it.chapter.index }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val tracking = MangaTracking(
        scope = scope,
        tracking = trackingInteractor,
        mangaId = params.mangaId,
        serverUrl = { serverPreferences.serverUrl().get().toString() },
        onError = { toast(it.userMessage.toPlatformString()) },
    )

    private val selection = ChapterSelection()
    val selectedItems = combine(chapters, selection.ids) { chapters, selectedIds ->
        chapters.filter { it.isSelected(selectedIds) }.toImmutableList()
    }.stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    private val loadingManga = MutableStateFlow(true)
    private val loadingChapters = MutableStateFlow(true)
    private val refreshingChapters = MutableStateFlow(false)
    private val refreshingManga = MutableStateFlow(false)
    val isLoading = combine(loadingManga, loadingChapters) { manga, chapters -> manga || chapters }
        .stateIn(scope, SharingStarted.Eagerly, true)
    val isRefreshing = combine(refreshingManga, refreshingChapters) { manga, chapters -> manga || chapters }
        .stateIn(scope, SharingStarted.Eagerly, false)

    val categories = getCategories.asFlow(true)
        .map { it.toImmutableList() }
        .catch {
            toast(it.userMessage.toPlatformString())
            log.warn(it) { "Failed to get categories" }
        }
        .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    private val _mangaCategories = MutableStateFlow<ImmutableList<Category>>(persistentListOf())
    val mangaCategories = _mangaCategories.asStateFlow()

    val inActionMode = selection.ids.map { it.isNotEmpty() }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val chooseCategoriesFlow = MutableSharedFlow<Unit>()
    val chooseCategoriesFlowHolder = StableHolder(chooseCategoriesFlow.asSharedFlow())

    private val sourceMissingPrompt = Channel<Unit>(Channel.CONFLATED)
    val sourceMissingPromptHolder = StableHolder(sourceMissingPrompt.receiveAsFlow())

    private val _duplicates = MutableStateFlow<ImmutableList<Manga>>(persistentListOf())
    val duplicates = _duplicates.asStateFlow()

    private val reloadManga = MutableSharedFlow<Unit>()
    private val reloadChapters = MutableSharedFlow<Unit>()

    val dateTimeFormatter = uiPreferences.dateFormat().changes()
        .map {
            dateHandler.getDateFormat(it)
        }
        .stateIn(scope, SharingStarted.Eagerly, dateHandler.getDateFormat(uiPreferences.dateFormat().get()))

    init {
        tracking.load()

        localOptions
            .drop(1)
            .filterNot { it == LocalOptions.Stored }
            .debounce(OPTIONS_SAVE_DELAY_MS)
            .onEach { local ->
                setChapterListOptions.await(
                    params.mangaId,
                    (local as? LocalOptions.Custom)?.options,
                    onError = { toast(it.userMessage.toPlatformString()) },
                )
            }
            .launchIn(scope)

        combine(chapters, DownloadService.registerWatch(params.mangaId)) { chapters, downloading ->
            chapters.forEach { it.updateFrom(downloading) }
        }.launchIn(scope)

        var firstMangaLoad = true
        reloadManga.onStart { emit(Unit) }.flatMapLatest {
            loadingManga.value = true
            getManga.asFlow(params.mangaId, cacheFirst = firstMangaLoad).also { firstMangaLoad = false }
        }
            .onEach {
                _manga.value = it
                loadingManga.value = false
            }
            .catch {
                toast(it.userMessage.toPlatformString())
                log.warn(it) { "Error when loading manga" }
                loadingManga.value = false
            }
            .launchIn(scope)

        reloadChapters.onStart { emit(Unit) }.flatMapLatest {
            loadingChapters.value = true
            getChapters.asFlow(params.mangaId)
        }
            .map { progressSync.withPending(it) }
            .onEach {
                updateChapters(it)
                loadingChapters.value = false
            }
            .catch {
                toast(it.userMessage.toPlatformString())
                log.warn(it) { "Error when getting chapters" }
                loadingChapters.value = false
            }
            .launchIn(scope)

        scope.launch {
            val mangaCategories = getMangaCategories.await(params.mangaId, onError = { toast(it.userMessage.toPlatformString()) })
            if (mangaCategories != null) {
                _mangaCategories.value = mangaCategories.toImmutableList()
            }
        }

        scope.launch {
            val manga = manga.first { it != null }!!
            if (!manga.initialized) {
                refreshManga()
            }
        }

        scope.launch {
            manga.filterNotNull().first { it.source == null && it.inLibrary && isSourceMissing(it.sourceId) && manga.value?.inLibrary == true }
            sourceMissingPrompt.send(Unit)
        }
    }

    private suspend fun isSourceMissing(sourceId: Long) = getSourceList.await()?.none { it.id == sourceId } == true

    fun loadManga() {
        scope.launch {
            reloadManga.emit(Unit)
        }
    }

    fun loadChapters() {
        scope.launch {
            reloadChapters.emit(Unit)
        }
    }

    fun updateChapters(chapters: List<Chapter>) {
        _chapters.value = chapters.sortedByDescending { it.index }.toDownloadChapters()
    }

    fun refreshManga() {
        scope.launch {
            refreshingManga.value = true
            val manga = refreshManga.await(
                params.mangaId,
                onError = {
                    log.warn(it) { "Error when refreshing manga" }
                    toast(it.userMessage.toPlatformString())
                },
            )
            if (manga != null) {
                _manga.value = manga
            }
            refreshingManga.value = false
        }
        scope.launch {
            refreshingChapters.value = true
            val chapters = refreshChapters.await(
                params.mangaId,
                onError = {
                    log.warn(it) { "Error when refreshing chapters" }
                    toast(it.userMessage.toPlatformString())
                },
            )
            if (!chapters.isNullOrEmpty()) {
                updateChapters(progressSync.withPending(chapters))
            }
            refreshingChapters.value = false
        }
    }

    fun setCategories() {
        scope.launch {
            manga.value ?: return@launch
            chooseCategoriesFlow.emit(Unit)
        }
    }

    fun toggleFavorite() {
        if (favoriteToggle?.isActive == true) return
        favoriteToggle = scope.launch {
            manga.value?.let { manga ->
                if (manga.inLibrary) {
                    _manga.value = manga.copy(inLibrary = false)
                    val removed = removeMangaFromLibrary.await(listOf(manga.id), onError = { toast(it.userMessage.toPlatformString()) })
                    if (!removed) _manga.value = manga
                } else {
                    val duplicates = getDuplicateLibraryManga.await(manga)
                    if (duplicates.isEmpty()) chooseCategoriesOrAdd() else _duplicates.value = duplicates.toImmutableList()
                }
            }
        }
    }

    private var favoriteToggle: Job? = null

    fun addAnyway() {
        scope.launch { chooseCategoriesOrAdd() }
    }

    fun dismissDuplicates() {
        _duplicates.value = persistentListOf()
    }

    private suspend fun chooseCategoriesOrAdd() {
        if (categories.value.isEmpty()) {
            addFavorite(emptyList(), emptyList())
        } else {
            chooseCategoriesFlow.emit(Unit)
        }
    }

    fun addFavorite(
        categories: List<Category>,
        oldCategories: List<Category>,
    ) {
        scope.launch {
            manga.value?.let { manga ->
                if (manga.inLibrary) {
                    if (oldCategories.isEmpty()) {
                        removeMangaFromCategory.await(manga.id, 0, onError = { toast(it.userMessage.toPlatformString()) })
                    } else {
                        oldCategories.filterNot { old -> categories.any { it.id == old.id } }.forEach {
                            removeMangaFromCategory.await(manga, it, onError = { toast(it.userMessage.toPlatformString()) })
                        }
                    }
                } else {
                    _manga.value = manga.copy(inLibrary = true)
                    val added = addMangaToLibrary.await(manga, onError = { toast(it.userMessage.toPlatformString()) }) != null
                    if (!added) {
                        _manga.value = manga
                        return@launch
                    }
                }
                if (categories.isEmpty()) {
                    addMangaToCategory.await(manga.id, 0, onError = { toast(it.userMessage.toPlatformString()) })
                } else {
                    categories.filterNot { new -> oldCategories.any { it.id == new.id } }.forEach {
                        addMangaToCategory.await(manga, it, onError = { toast(it.userMessage.toPlatformString()) })
                    }
                }

                val mangaCategories = getMangaCategories.await(manga.id, onError = { toast(it.userMessage.toPlatformString()) })
                if (mangaCategories != null) {
                    _mangaCategories.value = mangaCategories.toImmutableList()
                }
            }
        }
    }

    suspend fun createCategory(name: String) = createCategory.await(name, onError = { toast(it.userMessage.toPlatformString()) })

    private fun setRead(
        chapterIds: List<Long>,
        read: Boolean,
    ) {
        if (manga.value == null || chapterIds.isEmpty()) return
        editChapters(chapterIds) { it.copy(read = read) }
        selection.clear()
        scope.launch {
            progressSync.remove(chapterIds)
            updateChapter.await(chapterIds, listOf(params.mangaId), read = read, onError = ::resyncChapters)
        }
    }

    fun markRead(id: Long?) = setRead(pickedIds(id), true)

    fun markUnread(id: Long?) = setRead(pickedIds(id), false)

    private fun setBookmarked(
        chapterIds: List<Long>,
        bookmark: Boolean,
    ) {
        if (manga.value == null) return
        editChapters(chapterIds) { it.copy(bookmarked = bookmark) }
        selection.clear()
        scope.launch {
            updateChapter.await(chapterIds, listOf(params.mangaId), bookmarked = bookmark, onError = ::resyncChapters)
        }
    }

    fun bookmarkChapter(id: Long?) = setBookmarked(pickedIds(id), true)

    fun unBookmarkChapter(id: Long?) = setBookmarked(pickedIds(id), false)

    fun markPreviousRead(index: Int) = setRead(chapters.value.filter { it.chapter.index <= index }.map { it.chapter.id }, true)

    private fun pickedIds(id: Long?) = listOfNotNull(id).ifEmpty { selection.ids.value }

    private fun pickedChapters(id: Long?) =
        if (id == null) selectedItems.value else listOfNotNull(chapters.value.find { it.chapter.id == id })

    private fun editChapters(
        ids: List<Long>,
        change: (Chapter) -> Chapter,
    ) {
        val idSet = ids.toHashSet()
        _chapters.value = _chapters.value.map { item ->
            if (item.chapter.id in idSet) item.withChapter(change(item.chapter)) else item
        }.toImmutableList()
    }

    private suspend fun resyncChapters(error: Throwable) {
        toast(error.userMessage.toPlatformString())
        loadChapters()
    }

    fun downloadChapter(chapterId: Long) {
        scope.launch { queueChapterDownload.await(chapterId, onError = { toast(it.userMessage.toPlatformString()) }) }
    }

    fun deleteDownload(id: Long?) {
        val items = pickedChapters(id)
        if (items.isEmpty()) return
        items.forEach { it.setDownloaded(false) }
        if (id == null) selection.clear()
        scope.launch {
            deleteChapterDownload.await(items.map { it.chapter.id }, listOf(params.mangaId), onError = ::resyncChapters)
        }
    }

    fun saveOffline(id: Long?) {
        val picked = pickedChapters(id).map { it.chapter }
        manga.value?.let { offlineChapters.download(it, picked) }
        if (id == null) selection.clear()
    }

    fun removeOffline(id: Long?) {
        offlineChapters.delete(pickedChapters(id).map { it.chapter })
        if (id == null) selection.clear()
    }

    fun saveUnreadOffline(count: Int?) {
        val fresh = distinctUnread(readableChapters().map { it.chapter }).filter { it.id !in offlineStates.value }
        manga.value?.let { offlineChapters.download(it, if (count == null) fresh else fresh.take(count)) }
    }

    fun stopDownloadingChapter(chapterId: Long) {
        scope.launch {
            chapters.value.find { it.chapter.id == chapterId }
                ?.stopDownloading(stopChapterDownload)
        }
    }

    private val displayedIds get() = displayChapters.value.map { it.chapter.id }

    fun selectAll() = selection.selectAll(displayedIds)

    fun invertSelection() = selection.invert(displayedIds)

    fun selectChapter(id: Long) = selection.select(id)

    fun longPressChapter(id: Long) = selection.extendTo(id, displayedIds)

    fun unselectChapter(id: Long) = selection.unselect(id)

    fun clearSelection() = selection.clear()

    fun setUnreadFilter(state: FilterState) = editOptions { it.copy(unread = state) }

    fun setDownloadedFilter(state: FilterState) = editOptions { it.copy(downloaded = state) }

    fun setBookmarkedFilter(state: FilterState) = editOptions { it.copy(bookmarked = state) }

    fun setScanlatorShown(
        scanlator: String,
        shown: Boolean,
    ) = editOptions {
        it.copy(excludedScanlators = if (shown) it.excludedScanlators - scanlator else it.excludedScanlators + scanlator)
    }

    fun showAllScanlators() = editOptions { it.copy(excludedScanlators = emptySet()) }

    fun setSort(sort: ChapterSort) =
        editOptions {
            if (it.sort == sort) it.copy(descending = !it.descending) else it.copy(sort = sort)
        }

    fun setDisplay(display: ChapterDisplay) = editOptions { it.copy(display = display) }

    fun setOptionsAsDefault() {
        chapterDefaults.set(chapterOptions.value.asDefault())
    }

    fun resetOptions() {
        localOptions.value = LocalOptions.FollowDefault
    }

    private fun editOptions(change: (ChapterListOptions) -> ChapterListOptions) {
        localOptions.value = LocalOptions.Custom(change(chapterOptions.value))
    }

    private fun readableChapters() = _chapters.value.withoutExcludedScanlators(chapterOptions.value) { it.chapter }

    fun downloadChapters() {
        val selectedIds = selection.ids.value
        scope.launch {
            batchChapterDownload.await(selectedIds)
            selection.clear()
        }
    }

    fun downloadNext(next: Int) = download(readableChapters().notDownloaded().filter { !it.chapter.read }.takeLast(next))

    fun downloadUnread() = download(readableChapters().notDownloaded().filter { !it.chapter.read })

    fun downloadAll() = download(_chapters.value.notDownloaded())

    private fun download(items: List<ChapterDownloadItem>) {
        scope.launch { batchChapterDownload.await(items.map { it.chapter.id }) }
    }

    private fun List<ChapterDownloadItem>.notDownloaded() = filter { it.downloadState.value == ChapterDownloadState.NotDownloaded }

    private fun List<Chapter>.toDownloadChapters() = map { ChapterDownloadItem(null, it) }.toImmutableList()

    data class Params(
        val mangaId: Long,
    )

    // edits made on this screen win over the stored meta for the rest of the visit
    private sealed interface LocalOptions {
        data object Stored : LocalOptions

        data object FollowDefault : LocalOptions

        data class Custom(
            val options: ChapterListOptions,
        ) : LocalOptions
    }

    private companion object {
        private val log = logging()
        private const val OPTIONS_SAVE_DELAY_MS = 400L
    }
}
