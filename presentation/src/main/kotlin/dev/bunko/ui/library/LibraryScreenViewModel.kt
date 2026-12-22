/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library

import dev.bunko.ui.base.toastFailure
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import dev.bunko.domain.offline.OfflineChapters
import dev.bunko.ui.manga.accent.CoverAccents
import androidx.compose.runtime.Stable
import java.util.Locale
import dev.bunko.core.prefs.getAsFlow
import dev.bunko.domain.category.interactor.CreateCategory
import dev.bunko.domain.category.interactor.GetCategories
import dev.bunko.domain.category.interactor.withoutDefault
import dev.bunko.domain.category.interactor.GetMangaListFromCategory
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.chapter.interactor.DeleteChapterDownload
import dev.bunko.domain.chapter.interactor.GetChapters
import dev.bunko.domain.library.interactor.RemoveMangaFromLibrary
import dev.bunko.domain.library.model.FilterState
import dev.bunko.domain.library.service.LibraryPreferences
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.model.MangaStatus
import dev.bunko.domain.updates.interactor.UpdateCategory
import dev.bunko.domain.updates.interactor.StopUpdate
import dev.bunko.domain.updates.interactor.UpdateLibrary
import dev.bunko.i18n.MR
import androidx.lifecycle.SavedStateHandle
import dev.bunko.ui.base.state.getStateFlow
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import com.diamondedge.logging.logging
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import dev.bunko.core.lang.stateFrom
import dev.bunko.ui.library.components.LibraryBadges
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

@Stable
sealed class LibraryState {
    @Stable
    data object Loading : LibraryState()

    @Stable
    data object Empty : LibraryState()

    @Stable
    data class Failed(
        val e: Throwable,
    ) : LibraryState()

    @Stable
    data class Loaded(
        val categories: ImmutableList<Category>,
    ) : LibraryState()
}

@Stable
sealed class CategoryState {
    @Stable
    data object Loading : CategoryState()

    @Stable
    data class Failed(
        val e: Throwable,
    ) : CategoryState()

    @Stable
    data class Loaded(
        val items: StateFlow<ImmutableList<Manga>>,
        val unfilteredItems: MutableStateFlow<ImmutableList<Manga>>,
    ) : CategoryState()
}

private typealias LibraryMap = MutableMap<Long, MutableStateFlow<CategoryState>>

private data class Library(
    val categories: MutableStateFlow<LibraryState>,
    val mangaMap: LibraryMap,
)

private val UNLISTED_CATEGORY: StateFlow<CategoryState> = MutableStateFlow(CategoryState.Loading)

private fun LibraryMap.getManga(id: Long) =
    getOrPut(id) {
        MutableStateFlow(CategoryState.Loading)
    }

private fun LibraryMap.setError(
    id: Long,
    e: Throwable,
) {
    getManga(id).value = CategoryState.Failed(e)
}

private fun LibraryMap.setManga(
    id: Long,
    manga: ImmutableList<Manga>,
    getItemsFlow: (StateFlow<List<Manga>>) -> StateFlow<ImmutableList<Manga>>,
) {
    val flow = getManga(id)
    when (val state = flow.value) {
        is CategoryState.Loaded -> state.unfilteredItems.value = manga

        else -> {
            val unfilteredItems = MutableStateFlow(manga)
            flow.value = CategoryState.Loaded(getItemsFlow(unfilteredItems), unfilteredItems)
        }
    }
}

@Inject
class LibraryScreenViewModel(
    private val getCategories: GetCategories,
    private val getMangaListFromCategory: GetMangaListFromCategory,
    private val removeMangaFromLibrary: RemoveMangaFromLibrary,
    private val getChapters: GetChapters,
    private val deleteChapterDownload: DeleteChapterDownload,
    private val updateLibrary: UpdateLibrary,
    private val updateCategory: UpdateCategory,
    private val stopUpdate: StopUpdate,
    private val offlineChapters: OfflineChapters,
    private val coverAccents: CoverAccents,
    private val batchActions: LibraryBatchActions,
    private val createCategory: CreateCategory,
    libraryResume: LibraryResume,
    libraryPreferences: LibraryPreferences,
    contextWrapper: ContextWrapper,
    @Assisted private val savedStateHandle: SavedStateHandle,
) : ViewModel(contextWrapper),
    LibraryModelActions {
    private val library = Library(MutableStateFlow(LibraryState.Loading), mutableMapOf())
    val categories = library.categories.asStateFlow()

    private val lastUsedCategory = libraryPreferences.lastUsedCategory()
    private val _selectedCategoryIndex by savedStateHandle.getStateFlow { lastUsedCategory.get() }
    val selectedCategoryIndex = _selectedCategoryIndex.asStateFlow()

    private val _showingMenu by savedStateHandle.getStateFlow { false }
    private val showingMenu = _showingMenu.asStateFlow()

    private val displayMode = libraryPreferences.displayMode().stateIn(scope)
    private val gridColumns = libraryPreferences.gridColumns().stateIn(scope)
    private val gridColumnsLandscape = libraryPreferences.gridColumnsLandscape().stateIn(scope)
    private val gridSize = libraryPreferences.gridSize().stateIn(scope)
    private val unreadBadge = libraryPreferences.unreadBadge().stateIn(scope)
    private val downloadBadge = libraryPreferences.downloadBadge().stateIn(scope)
    private val languageBadge = libraryPreferences.languageBadge().stateIn(scope)
    private val localBadge = libraryPreferences.localBadge().stateIn(scope)

    val layout = scope.stateFrom(
        displayMode,
        gridColumns,
        gridColumnsLandscape,
        gridSize,
        unreadBadge,
        downloadBadge,
        languageBadge,
        localBadge,
    ) {
        LibraryLayout(
            displayMode = displayMode.value,
            gridColumns = gridColumns.value,
            gridColumnsLandscape = gridColumnsLandscape.value,
            gridSize = gridSize.value,
            badges = LibraryBadges(unreadBadge.value, downloadBadge.value, languageBadge.value, localBadge.value),
        )
    }

    private val showResume = libraryPreferences.showContinueReading().stateIn(scope)
    val resume = combine(libraryResume.entry, showResume) { entry, show -> entry.takeIf { show } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), libraryResume.latest.takeIf { showResume.value })

    private val sortMode = libraryPreferences.sortMode().stateIn(scope)
    private val sortAscending = libraryPreferences.sortAscending().stateIn(scope)

    private val filters = combine(
        listOf(
            libraryPreferences.filterDownloaded().getAsFlow(),
            libraryPreferences.filterUnread().getAsFlow(),
            libraryPreferences.filterCompleted().getAsFlow(),
            libraryPreferences.filterStarted().getAsFlow(),
            libraryPreferences.filterBookmarked().getAsFlow(),
        ),
    ) { it.toList() }.shareIn(scope, SharingStarted.Eagerly, replay = 1)

    private val hasActiveFilters = filters.map { states -> states.any { it != FilterState.IGNORED } }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val filter: SharedFlow<(Manga) -> Boolean> = filters.map { (downloaded, unread, completed, started, bookmarked) ->
        { manga: Manga ->
            downloaded.matches((manga.downloadCount ?: 0) > 0) &&
                unread.matches((manga.unreadCount ?: 0) > 0) &&
                completed.matches(manga.status == MangaStatus.COMPLETED) &&
                started.matches(manga.isStarted()) &&
                bookmarked.matches((manga.bookmarkCount ?: 0) > 0)
        }
    }.shareIn(scope, SharingStarted.Eagerly, replay = 1)

    private val onDeviceOnlyPreference = libraryPreferences.onDeviceOnly()
    private val onDeviceOnly = onDeviceOnlyPreference.stateIn(scope)

    private val onDeviceIds: SharedFlow<Set<Long>?> = combine(onDeviceOnly, offlineChapters.downloadedIds) { on, _ -> on }
        .mapLatest { on ->
            if (on) withContext(Dispatchers.IO) { offlineChapters.store.all().map { it.chapter.mangaId }.toSet() } else null
        }
        .shareIn(scope, SharingStarted.Eagerly, replay = 1)

    private val _query by savedStateHandle.getStateFlow { "" }
    private val query = _query.asStateFlow()

    private val order: SharedFlow<LibraryOrder> = combine(sortMode, sortAscending) { sortMode, ascending ->
        libraryOrder(sortMode, ascending, Locale.getDefault())
    }.shareIn(scope, SharingStarted.Eagerly, replay = 1)

    private val categoryJobs = mutableMapOf<Long, Job>()

    private val serverCategories: SharedFlow<Result<List<Category>>> = getCategories.asFlow(cacheFirst = true)
        .map { Result.success(it) }
        .catch { emit(Result.failure(it)) }
        .shareIn(scope, SharingStarted.Eagerly, replay = 1)

    val editableCategories = serverCategories
        .mapNotNull { it.getOrNull()?.withoutDefault()?.toImmutableList() }
        .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    init {
        getLibrary()
    }

    private fun getLibrary() {
        library.categories.value = LibraryState.Loading
        serverCategories
            .onEach { result ->
                val categories = result.getOrElse {
                    library.categories.value = LibraryState.Failed(it)
                    log.warn(it) { "Failed to get categories" }
                    return@onEach
                }
                if (categories.isEmpty()) {
                    library.categories.value = LibraryState.Empty
                    return@onEach
                }
                categories.forEach { library.mangaMap.getManga(it.id) }
                library.categories.value = LibraryState.Loaded(
                    categories.sortedBy { it.order }
                        .map { it.copy(size = shownCount(it.id) ?: 0) }
                        .toImmutableList(),
                )
                val ids = categories.mapTo(HashSet()) { it.id }
                categoryJobs.keys.filterNot { it in ids }.forEach { categoryJobs.remove(it)?.cancel() }
                categories.filterNot { it.id in categoryJobs }.forEach { category ->
                    categoryJobs[category.id] = watchCategory(category)
                }
            }
            .launchIn(scope)
    }

    private fun watchCategory(category: Category): Job =
        getMangaListFromCategory.asFlow(category, holdsManga = { ids -> ids.any { it in shownIds(category.id) } }, cacheFirst = true)
            .onEach {
                library.mangaMap.setManga(
                    id = category.id,
                    manga = it.toImmutableList(),
                    getItemsFlow = ::getMangaItemsFlow,
                )
                syncCount(category.id, it.size)
                coverAccents.precache(it)
            }
            .catch {
                log.warn(it) { "Failed to get manga list from category ${category.name}" }
                library.mangaMap.setError(category.id, it)
            }
            .launchIn(scope)

    private fun syncCount(
        categoryId: Long,
        size: Int,
    ) {
        val state = library.categories.value as? LibraryState.Loaded ?: return
        if (state.categories.none { it.id == categoryId && it.size != size }) return
        library.categories.value = LibraryState.Loaded(
            state.categories.map { if (it.id == categoryId) it.copy(size = size) else it }.toImmutableList(),
        )
    }

    private fun shownCount(categoryId: Long): Int? =
        (library.mangaMap[categoryId]?.value as? CategoryState.Loaded)?.unfilteredItems?.value?.size

    private fun shownIds(categoryId: Long): List<Long> =
        (library.mangaMap[categoryId]?.value as? CategoryState.Loaded)?.unfilteredItems?.value?.map { it.id }.orEmpty()

    override fun setSelectedPage(page: Int) {
        _selectedCategoryIndex.value = page
        lastUsedCategory.set(page)
    }

    override fun setShowingMenu(showingMenu: Boolean) {
        _showingMenu.value = showingMenu
    }

    private fun getMangaItemsFlow(unfilteredItemsFlow: StateFlow<List<Manga>>): StateFlow<ImmutableList<Manga>> =
        combine(unfilteredItemsFlow, query, filter, onDeviceIds, order) { items, query, filter, onDevice, order ->
            Shown(items, query, filter, onDevice, order)
        }.mapLatest { shown ->
            shown.order.sort(
                shown.items.matching(shown.query).filter { shown.filter(it) && (shown.onDevice == null || it.id in shown.onDevice) },
            ).toImmutableList()
        }.flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    private class Shown(
        val items: List<Manga>,
        val query: String,
        val filter: (Manga) -> Boolean,
        val onDevice: Set<Long>?,
        val order: LibraryOrder,
    )

    fun getLibraryForCategoryId(id: Long): StateFlow<CategoryState> = library.mangaMap[id] ?: UNLISTED_CATEGORY

    private fun shownSnapshot() =
        library.mangaMap.mapValues { (_, state) -> (state.value as? CategoryState.Loaded)?.unfilteredItems?.value }

    private fun restore(before: Map<Long, ImmutableList<Manga>?>) =
        before.forEach { (id, items) -> if (items != null) setShown(id, items) }

    override fun removeManga(mangaIds: Set<Long>) {
        if (mangaIds.isEmpty()) return
        val before = shownSnapshot()
        before.forEach { (id, items) ->
            if (items != null) setShown(id, items.filterNot { it.id in mangaIds }.toImmutableList())
        }
        scope.launch {
            removeMangaFromLibrary.await(mangaIds.toList()).onFailure {
                toastFailure(it)
                restore(before)
            }
        }
    }

    override fun deleteDownloads(mangaIds: Set<Long>) {
        if (mangaIds.isEmpty()) return
        val before = shownSnapshot()
        before.forEach { (id, items) ->
            if (items != null) {
                setShown(id, items.map { if (it.id in mangaIds) it.copy(downloadCount = 0) else it }.toImmutableList())
            }
        }
        scope.launch {
            var failed = false
            val unlisted = mutableSetOf<Long>()
            val downloaded = getChapters.awaitEach(mangaIds).flatMap { (id, chapters) ->
                chapters.onFailure { unlisted += id }.getOrNull().orEmpty()
            }.filter { it.downloaded }
            if (unlisted.isNotEmpty()) toast(MR.strings.library_delete_downloads_incomplete.toPlatformString())
            if (downloaded.isNotEmpty()) {
                deleteChapterDownload.await(downloaded.map { it.id }, downloaded.map { it.mangaId }.distinct()).onFailure {
                    failed = true
                    toastFailure(it)
                }
            }
            val offline = withContext(Dispatchers.IO) { offlineChapters.store.all().map { it.chapter } }
                .filter { it.mangaId in mangaIds }
            offlineChapters.delete(offline)
            if (failed) restore(before) else restoreBadges(before, unlisted)
        }
    }

    private fun restoreBadges(
        before: Map<Long, ImmutableList<Manga>?>,
        mangaIds: Set<Long>,
    ) {
        if (mangaIds.isEmpty()) return
        before.forEach { (id, items) ->
            val original = items?.filter { it.id in mangaIds }?.associateBy { it.id } ?: return@forEach
            val shown = shownIds(id).toSet()
            val current = (library.mangaMap[id]?.value as? CategoryState.Loaded)?.unfilteredItems?.value ?: return@forEach
            if (shown.none { it in original }) return@forEach
            setShown(id, current.map { original[it.id] ?: it }.toImmutableList())
        }
    }

    private fun setShown(
        categoryId: Long,
        items: ImmutableList<Manga>,
    ) {
        (library.mangaMap[categoryId]?.value as? CategoryState.Loaded)?.unfilteredItems?.value = items
        syncCount(categoryId, items.size)
    }

    override fun toggleOnDeviceOnly() {
        onDeviceOnlyPreference.set(!onDeviceOnlyPreference.get())
    }

    override fun updateQuery(query: String) {
        _query.value = query
    }

    override fun updateLibrary() {
        scope.launch { updateLibrary.await().onFailure { toastFailure(it) } }
    }

    override fun stopUpdate() {
        scope.launch { stopUpdate.await().onFailure { toastFailure(it) } }
    }

    fun updateCategory(category: Category) {
        scope.launch { updateCategory.await(category).onFailure { toastFailure(it) } }
    }

    private val _isRefreshing = MutableStateFlow(false)
    private val isRefreshing = _isRefreshing.asStateFlow()

    /** Starts a server update of the shown category; the spinner only covers queueing it. */
    override fun refreshCategory(index: Int) {
        val category = (categories.value as? LibraryState.Loaded)?.categories?.getOrNull(index) ?: return
        scope.launch {
            _isRefreshing.value = true
            updateCategory.await(category).onFailure { toastFailure(it) }
            _isRefreshing.value = false
        }
    }

    override fun setRead(
        mangaIds: Set<Long>,
        read: Boolean,
    ) {
        scope.launch { batchActions.setRead(mangaIds, read, onError = { toastFailure(it) }) }
    }

    override fun downloadUnread(mangaIds: Set<Long>) {
        scope.launch { batchActions.downloadUnread(mangaIds, onError = { toastFailure(it) }) }
    }

    override suspend fun categoriesOf(mangaIds: Set<Long>) =
        batchActions.sharedCategories(mangaIds, onError = { toastFailure(it) })?.toImmutableList()

    override fun setCategories(
        mangaIds: Set<Long>,
        picked: List<Category>,
        old: List<Category>,
    ) {
        scope.launch { batchActions.setCategories(mangaIds, picked, old, onError = { toastFailure(it) }) }
    }

    override suspend fun createCategory(name: String) = createCategory.await(name).onFailure { toastFailure(it) }.getOrNull()

    val controls = scope.stateFrom(query, onDeviceOnly, hasActiveFilters, isRefreshing, showingMenu) {
        LibraryControls(query.value, onDeviceOnly.value, hasActiveFilters.value, isRefreshing.value, showingMenu.value)
    }

    private companion object {
        private val log = logging()
    }
}

private fun FilterState.matches(value: Boolean): Boolean =
    when (this) {
        FilterState.INCLUDED -> value
        FilterState.EXCLUDED -> !value
        FilterState.IGNORED -> true
    }

private fun Manga.isStarted(): Boolean =
    (chapterCount ?: 0) > (unreadCount ?: 0) || (lastReadAt ?: 0) > 0
