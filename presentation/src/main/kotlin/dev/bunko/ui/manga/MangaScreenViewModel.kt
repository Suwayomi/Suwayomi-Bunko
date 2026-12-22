/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.manga

import dev.bunko.ui.base.toastFailure
import dev.bunko.core.util.DateHandler
import dev.bunko.domain.category.interactor.CreateCategory
import dev.bunko.domain.category.interactor.GetCategories
import dev.bunko.domain.category.interactor.GetMangaCategories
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
import dev.bunko.domain.offline.OfflineChapters
import dev.bunko.domain.offline.model.OfflineState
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
import dev.bunko.core.lang.stateFrom
import kotlinx.coroutines.launch
import dev.bunko.ui.manga.accent.CoverAccents
import dev.bunko.ui.reader.ReaderProgressSync
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject
import dev.bunko.domain.category.interactor.UpdateMangasCategories

@OptIn(FlowPreview::class)
@Inject
class MangaScreenViewModel(
    private val dateHandler: DateHandler,
    private val getManga: GetManga,
    private val refreshMangaInteractor: RefreshManga,
    private val getChapters: GetChapters,
    private val refreshChapters: RefreshChapters,
    private val updateChapter: UpdateChapter,
    private val progressSync: ReaderProgressSync,
    private val queueChapterDownload: QueueChapterDownload,
    private val stopChapterDownload: StopChapterDownload,
    private val deleteChapterDownload: DeleteChapterDownload,
    private val getCategories: GetCategories,
    private val getMangaCategories: GetMangaCategories,
    private val updateMangasCategories: UpdateMangasCategories,
    private val createCategoryInteractor: CreateCategory,
    private val addMangaToLibrary: AddMangaToLibrary,
    private val removeMangaFromLibrary: RemoveMangaFromLibrary,
    private val getDuplicateLibraryManga: GetDuplicateLibraryManga,
    private val batchChapterDownload: BatchChapterDownload,
    private val offlineChapters: OfflineChapters,
    private val setChapterListOptions: SetChapterListOptions,
    private val getSourceList: GetSourceList,
    private val downloadService: DownloadService,
    val coverAccents: CoverAccents,
    trackingInteractor: Tracking,
    serverPreferences: ServerPreferences,
    uiPreferences: UiPreferences,
    libraryPreferences: LibraryPreferences,
    contextWrapper: ContextWrapper,
    @Assisted private val params: Params,
) : ViewModel(contextWrapper),
    MangaActions {
    private val _manga = MutableStateFlow<Manga?>(null)
    val manga = _manga.asStateFlow()

    private val _chapters = MutableStateFlow<ImmutableList<ChapterDownloadItem>>(persistentListOf())
    private val chapters = _chapters.asStateFlow()

    private val offlineStates = offlineChapters.states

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

    private val chapterOptionsCustomised = combine(chapterOptions, chapterDefaultsState) { options, default -> options != default }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    private val displayChapters = combine(chapters, chapterOptions, offlineStates) { chapters, options, offline ->
        chapters.applyChapterOptions(options, { it.chapter }) { offline[it.id] == OfflineState.Downloaded }
            .toImmutableList()
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    private val scanlators = chapters.map { items -> items.map { it.chapter }.scanlators().toImmutableList() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    // counted on the groups being read, other filters would open fake gaps
    private val missingChapterCount = combine(chapters, chapterOptions) { chapters, options ->
        chapters.map { it.chapter }.withoutExcludedScanlators(options).missingChapterCount()
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    private val resumeChapter = combine(chapters, chapterOptions) { chapters, options ->
        chapters.withoutExcludedScanlators(options) { it.chapter }
            .filter { !it.chapter.read }
            .minByOrNull { it.chapter.index }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val tracking = MangaTracking(
        scope = scope,
        tracking = trackingInteractor,
        mangaId = params.mangaId,
        serverUrl = { serverPreferences.serverUrl().get().toString() },
        onError = { toastFailure(it) },
    )

    private val selection = ChapterSelection()
    private val selectedIds = selection.ids
    private val selectedItems = combine(chapters, selection.ids) { chapters, selectedIds ->
        chapters.filter { it.chapter.id in selectedIds }.toImmutableList()
    }.stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    private val loadingManga = MutableStateFlow(true)
    private val loadingChapters = MutableStateFlow(true)
    private val refreshingChapters = MutableStateFlow(false)
    private val refreshingManga = MutableStateFlow(false)
    private val isLoading = combine(loadingManga, loadingChapters) { manga, chapters -> manga || chapters }
        .stateIn(scope, SharingStarted.Eagerly, true)
    private val isRefreshing = combine(refreshingManga, refreshingChapters) { manga, chapters -> manga || chapters }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val categories = getCategories.asFlow(true)
        .map { it.toImmutableList() }
        .catch {
            toastFailure(it)
            log.warn(it) { "Failed to get categories" }
        }
        .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    private val _mangaCategories = MutableStateFlow<ImmutableList<Category>>(persistentListOf())
    private val mangaCategories = _mangaCategories.asStateFlow()

    private val chooseCategoriesFlow = Channel<Unit>(Channel.BUFFERED)
    val chooseCategoriesRequests = chooseCategoriesFlow.receiveAsFlow()

    private val sourceMissingPrompt = Channel<Unit>(Channel.CONFLATED)
    val sourceMissingPrompts = sourceMissingPrompt.receiveAsFlow()

    private val _duplicates = MutableStateFlow<ImmutableList<Manga>>(persistentListOf())
    private val duplicates = _duplicates.asStateFlow()

    private val reloadManga = MutableSharedFlow<Unit>()
    private val reloadChapters = MutableSharedFlow<Unit>()

    private val dateTimeFormatter = uiPreferences.dateFormat().changes()
        .map {
            dateHandler.getDateFormat(it)
        }
        .stateIn(scope, SharingStarted.Eagerly, dateHandler.getDateFormat(uiPreferences.dateFormat().get()))

    val header = scope.stateFrom(manga, isLoading, isRefreshing, duplicates) {
        MangaHeaderState(manga.value, isLoading.value, isRefreshing.value, duplicates.value)
    }

    val chapterList = scope.stateFrom(
        chapters,
        displayChapters,
        chapterOptions,
        chapterOptionsCustomised,
        scanlators,
        missingChapterCount,
        resumeChapter,
        offlineStates,
        dateTimeFormatter,
    ) {
        ChapterListState(
            chapters = chapters.value,
            displayChapters = displayChapters.value,
            options = chapterOptions.value,
            optionsCustomised = chapterOptionsCustomised.value,
            scanlators = scanlators.value,
            missingCount = missingChapterCount.value,
            resumeChapter = resumeChapter.value,
            offlineStates = offlineStates.value,
            dateTimeFormatter = dateTimeFormatter.value,
        )
    }

    val selected = scope.stateFrom(selectedIds, selectedItems) { ChapterSelectionState(selectedIds.value, selectedItems.value) }

    val categoryChoice = scope.stateFrom(categories, mangaCategories) { CategoryChoice(categories.value, mangaCategories.value) }

    init {
        tracking.load()

        localOptions
            .drop(1)
            .filterNot { it == LocalOptions.Stored }
            .debounce(OPTIONS_SAVE_DELAY_MS)
            .onEach { local ->
                setChapterListOptions.await(params.mangaId, (local as? LocalOptions.Custom)?.options)
                    .onFailure { toastFailure(it) }
            }
            .launchIn(scope)

        combine(chapters, downloadService.registerWatch(params.mangaId)) { chapters, downloading ->
            val byChapter = downloading.associateBy { it.chapter.id }
            chapters.forEach { it.updateFrom(byChapter[it.chapter.id]) }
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
                toastFailure(it)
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
                toastFailure(it)
                log.warn(it) { "Error when getting chapters" }
                loadingChapters.value = false
            }
            .launchIn(scope)

        scope.launch {
            getMangaCategories.await(params.mangaId)
                .onSuccess { _mangaCategories.value = it.toImmutableList() }
                .onFailure { toastFailure(it) }
        }

        scope.launch {
            val manga = manga.filterNotNull().first()
            if (!manga.initialized) {
                refreshManga()
            }
        }

        scope.launch {
            manga.filterNotNull().first { it.source == null && it.inLibrary && isSourceMissing(it.sourceId) && manga.value?.inLibrary == true }
            sourceMissingPrompt.send(Unit)
        }
    }

    private suspend fun isSourceMissing(sourceId: Long) = getSourceList.await().getOrNull()?.none { it.id == sourceId } == true

    override fun loadManga() {
        scope.launch {
            reloadManga.emit(Unit)
        }
    }

    override fun loadChapters() {
        scope.launch {
            reloadChapters.emit(Unit)
        }
    }

    fun updateChapters(chapters: List<Chapter>) {
        _chapters.value = chapters.sortedByDescending { it.index }.toDownloadChapters()
    }

    override fun refreshManga() {
        scope.launch {
            refreshingManga.value = true
            refreshMangaInteractor.await(params.mangaId)
                .onSuccess { _manga.value = it }
                .onFailure { toastFailure(it) }
            refreshingManga.value = false
        }
        scope.launch {
            refreshingChapters.value = true
            refreshChapters.await(params.mangaId)
                .onSuccess { if (it.isNotEmpty()) updateChapters(progressSync.withPending(it)) }
                .onFailure { toastFailure(it) }
            refreshingChapters.value = false
        }
    }

    override fun setCategories() {
        scope.launch {
            manga.value ?: return@launch
            chooseCategoriesFlow.send(Unit)
        }
    }

    override fun toggleFavorite() {
        if (favoriteToggle?.isActive == true) return
        favoriteToggle = scope.launch {
            manga.value?.let { manga ->
                if (manga.inLibrary) {
                    _manga.value = manga.copy(inLibrary = false)
                    removeMangaFromLibrary.await(listOf(manga.id)).onFailure {
                        toastFailure(it)
                        _manga.value = manga
                    }
                } else {
                    val duplicates = getDuplicateLibraryManga.await(manga).getOrNull().orEmpty()
                    if (duplicates.isEmpty()) chooseCategoriesOrAdd() else _duplicates.value = duplicates.toImmutableList()
                }
            }
        }
    }

    private var favoriteToggle: Job? = null

    override fun addAnyway() {
        scope.launch { chooseCategoriesOrAdd() }
    }

    override fun dismissDuplicates() {
        _duplicates.value = persistentListOf()
    }

    private suspend fun chooseCategoriesOrAdd() {
        if (categories.value.isEmpty()) {
            addFavorite(emptyList(), emptyList())
        } else {
            chooseCategoriesFlow.send(Unit)
        }
    }

    override fun addFavorite(
        categories: List<Category>,
        oldCategories: List<Category>,
    ) {
        scope.launch {
            manga.value?.let { manga ->
                val pickedIds = categories.map { it.id }
                val oldIds = if (manga.inLibrary) oldCategories.map { it.id } else emptyList()
                if (!manga.inLibrary) {
                    _manga.value = manga.copy(inLibrary = true)
                    addMangaToLibrary.await(manga).onFailure {
                        toastFailure(it)
                        _manga.value = manga
                        return@launch
                    }
                }
                updateMangasCategories.await(listOf(manga.id), add = pickedIds - oldIds.toSet(), remove = oldIds - pickedIds.toSet())
                    .onFailure { toastFailure(it) }

                getMangaCategories.await(manga.id)
                    .onSuccess { _mangaCategories.value = it.toImmutableList() }
                    .onFailure { toastFailure(it) }
            }
        }
    }

    override suspend fun createCategory(name: String) = createCategoryInteractor.await(name).onFailure { toastFailure(it) }.getOrNull()

    private fun setRead(
        chapterIds: List<Long>,
        read: Boolean,
    ) {
        if (manga.value == null || chapterIds.isEmpty()) return
        editChapters(chapterIds) { it.copy(read = read) }
        selection.clear()
        scope.launch {
            progressSync.remove(chapterIds)
            updateChapter.await(chapterIds, listOf(params.mangaId), read = read).onFailure { resyncChapters(it) }
        }
    }

    override fun markRead(id: Long?) = setRead(pickedIds(id), true)

    override fun markUnread(id: Long?) = setRead(pickedIds(id), false)

    private fun setBookmarked(
        chapterIds: List<Long>,
        bookmark: Boolean,
    ) {
        if (manga.value == null) return
        editChapters(chapterIds) { it.copy(bookmarked = bookmark) }
        selection.clear()
        scope.launch {
            updateChapter.await(chapterIds, listOf(params.mangaId), bookmarked = bookmark).onFailure { resyncChapters(it) }
        }
    }

    override fun bookmarkChapter(id: Long?) = setBookmarked(pickedIds(id), true)

    override fun unBookmarkChapter(id: Long?) = setBookmarked(pickedIds(id), false)

    override fun markPreviousRead(index: Int) = setRead(chapters.value.filter { it.chapter.index <= index }.map { it.chapter.id }, true)

    private fun pickedIds(id: Long?) = listOfNotNull(id).ifEmpty { selection.ids.value.toList() }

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
        toastFailure(error)
        loadChapters()
    }

    override fun downloadChapter(chapterId: Long) {
        scope.launch { queueChapterDownload.await(chapterId).onFailure { toastFailure(it) } }
    }

    override fun deleteDownload(id: Long?) {
        val items = pickedChapters(id)
        if (items.isEmpty()) return
        items.forEach { it.setDownloaded(false) }
        if (id == null) selection.clear()
        scope.launch {
            deleteChapterDownload.await(items.map { it.chapter.id }, listOf(params.mangaId)).onFailure { resyncChapters(it) }
        }
    }

    override fun saveOffline(id: Long?) {
        val picked = pickedChapters(id).map { it.chapter }
        manga.value?.let { offlineChapters.download(it, picked) }
        if (id == null) selection.clear()
    }

    override fun removeOffline(id: Long?) {
        offlineChapters.delete(pickedChapters(id).map { it.chapter })
        if (id == null) selection.clear()
    }

    override fun saveUnreadOffline(count: Int?) {
        val fresh = distinctUnread(readableChapters().map { it.chapter }).filter { it.id !in offlineStates.value }
        manga.value?.let { offlineChapters.download(it, if (count == null) fresh else fresh.take(count)) }
    }

    override fun stopDownloadingChapter(chapterId: Long) {
        scope.launch {
            chapters.value.find { it.chapter.id == chapterId }
                ?.stopDownloading(stopChapterDownload)
        }
    }

    private val displayedIds get() = displayChapters.value.map { it.chapter.id }

    override fun selectAll() = selection.selectAll(displayedIds)

    override fun invertSelection() = selection.invert(displayedIds)

    override fun selectChapter(id: Long) = selection.select(id)

    override fun longPressChapter(id: Long) = selection.extendTo(id, displayedIds)

    override fun unselectChapter(id: Long) = selection.unselect(id)

    override fun clearSelection() = selection.clear()

    override fun setUnread(state: FilterState) = editOptions { it.copy(unread = state) }

    override fun setDownloaded(state: FilterState) = editOptions { it.copy(downloaded = state) }

    override fun setBookmarked(state: FilterState) = editOptions { it.copy(bookmarked = state) }

    override fun setScanlatorShown(
        scanlator: String,
        shown: Boolean,
    ) = editOptions {
        it.copy(excludedScanlators = if (shown) it.excludedScanlators - scanlator else it.excludedScanlators + scanlator)
    }

    override fun showAllScanlators() = editOptions { it.copy(excludedScanlators = emptySet()) }

    override fun setSort(sort: ChapterSort) =
        editOptions {
            if (it.sort == sort) it.copy(descending = !it.descending) else it.copy(sort = sort)
        }

    override fun setDisplay(display: ChapterDisplay) = editOptions { it.copy(display = display) }

    override fun setAsDefault() {
        chapterDefaults.set(chapterOptions.value.asDefault())
    }

    override fun reset() {
        localOptions.value = LocalOptions.FollowDefault
    }

    private fun editOptions(change: (ChapterListOptions) -> ChapterListOptions) {
        localOptions.value = LocalOptions.Custom(change(chapterOptions.value))
    }

    private fun readableChapters() = _chapters.value.withoutExcludedScanlators(chapterOptions.value) { it.chapter }

    override fun downloadChapters() {
        val selectedIds = selection.ids.value.toList()
        scope.launch {
            batchChapterDownload.await(selectedIds)
            selection.clear()
        }
    }

    override fun downloadNext(next: Int) = download(readableChapters().notDownloaded().filter { !it.chapter.read }.takeLast(next))

    override fun downloadUnread() = download(readableChapters().notDownloaded().filter { !it.chapter.read })

    override fun downloadAll() = download(_chapters.value.notDownloaded())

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
