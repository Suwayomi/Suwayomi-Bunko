/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.compose.runtime.Immutable
import dev.bunko.domain.chapter.interactor.GetChapters
import dev.bunko.domain.library.interactor.GetLibraryManga
import dev.bunko.domain.manga.interactor.FindMigrationMatch
import dev.bunko.domain.manga.interactor.GetManga
import dev.bunko.domain.manga.interactor.MigrateManga
import dev.bunko.domain.manga.interactor.MigrationMatch
import dev.bunko.domain.manga.interactor.MigrationOptions
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.source.interactor.GetSourceList
import dev.bunko.domain.source.service.CatalogPreferences
import dev.bunko.i18n.MR
import dev.bunko.ui.base.userMessage
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

@Immutable
sealed interface MigrationMatchState {
    data object Searching : MigrationMatchState

    data object NotFound : MigrationMatchState

    data class Found(
        val manga: Manga,
        val sourceName: String?,
        val chapters: ChapterSummary,
    ) : MigrationMatchState
}

@Immutable
data class MigrationEntry(
    val manga: Manga,
    val sourceName: String?,
    val chapters: ChapterSummary,
    val match: MigrationMatchState,
)

@Immutable
sealed interface MigrationListState {
    data object Loading : MigrationListState

    data class Loaded(
        val entries: ImmutableList<MigrationEntry>,
        val searched: Int,
        val total: Int,
    ) : MigrationListState {
        val searching: Boolean get() = searched < total
        val matched: List<MigrationEntry> get() = entries.filter { it.match is MigrationMatchState.Found }
    }
}

@Immutable
data class MigrationProgress(
    val done: Int,
    val total: Int,
)

@Inject
class MigrationListViewModel(
    private val getLibraryManga: GetLibraryManga,
    private val getManga: GetManga,
    private val getChapters: GetChapters,
    private val getSourceList: GetSourceList,
    private val findMigrationMatch: FindMigrationMatch,
    private val migrateManga: MigrateManga,
    private val catalogPreferences: CatalogPreferences,
    contextWrapper: ContextWrapper,
    @Assisted private val params: Params,
) : ViewModel(contextWrapper) {
    private val entries = MutableStateFlow<ImmutableList<MigrationEntry>?>(null)

    val state: StateFlow<MigrationListState> = combine(
        entries,
        catalogPreferences.migrationHideUnmatched().stateIn(scope),
        catalogPreferences.migrationHideNotNewer().stateIn(scope),
    ) { entries, hideUnmatched, hideNotNewer ->
        if (entries == null) {
            MigrationListState.Loading
        } else {
            MigrationListState.Loaded(
                entries = entries.filterNot { it.isHidden(hideUnmatched, hideNotNewer) }.toImmutableList(),
                searched = entries.count { it.match !is MigrationMatchState.Searching },
                total = entries.size,
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, MigrationListState.Loading)

    private val _progress = MutableStateFlow<MigrationProgress?>(null)
    val progress = _progress.asStateFlow()

    private val _finished = MutableSharedFlow<Unit>()
    val finished = _finished.asSharedFlow()

    private val searches = mutableMapOf<Long, Job>()
    private val searchPermits = Semaphore(CONCURRENT_ENTRIES)
    private var sourceNames = emptyMap<Long, String>()
    private var manualSearch: Long? = null

    init {
        scope.launch {
            sourceNames = getSourceList.await().orEmpty().associate { it.id to it.displayName }
            val library = getLibraryManga.await().orEmpty().associateBy { it.id }
            val manga = params.mangaIds.distinct()
                .mapNotNull { library[it] ?: getManga.await(it) }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            entries.value = manga.map { MigrationEntry(it, sourceNames[it.sourceId], ChapterSummary.Loading, MigrationMatchState.Searching) }
                .toImmutableList()
            manga.forEach { searches[it.id] = search(it) }
        }
    }

    private fun search(manga: Manga) = scope.launch {
        searchPermits.withPermit {
            val chapters = ChapterSummary.of(getChapters.await(manga.id))
            update(manga.id) { it.copy(chapters = chapters) }
            val match = findMigrationMatch.await(
                manga = manga,
                sourceIds = params.sourceIds,
                keywords = catalogPreferences.migrationKeywords().get(),
                byChapterNumber = catalogPreferences.migrationByChapterNumber().get(),
            )
            update(manga.id) { it.copy(match = match?.toState() ?: MigrationMatchState.NotFound) }
        }
    }

    fun searchManually(mangaId: Long) {
        manualSearch = mangaId
    }

    fun onShown() {
        val mangaId = manualSearch ?: return
        manualSearch = null
        scope.launch {
            val manga = getManga.await(mangaId) ?: return@launch
            if (!manga.inLibrary) {
                remove(mangaId)
            } else {
                val chapters = ChapterSummary.of(getChapters.await(mangaId))
                update(mangaId) { it.copy(manga = manga, chapters = chapters) }
            }
        }
    }

    fun skip(mangaId: Long) {
        scope.launch { remove(mangaId) }
    }

    fun migrateNow(
        mangaId: Long,
        replace: Boolean,
    ) {
        val entry = entries.value?.find { it.manga.id == mangaId } ?: return
        val target = (entry.match as? MigrationMatchState.Found)?.manga ?: return
        if (_progress.value != null) return
        _progress.value = MigrationProgress(0, 1)
        scope.launch {
            migrateManga.await(entry.manga, target, options(), replace)
                .onSuccess {
                    toast((if (replace) MR.strings.migrate_done else MR.strings.migrate_copied).toPlatformString(target.title))
                    remove(mangaId)
                }
                .onFailure { toast(MR.strings.migrate_failed_reason.toPlatformString(it.userMessage.toPlatformString())) }
            _progress.value = null
        }
    }

    fun migrateAll(replace: Boolean) {
        val pairs = (state.value as? MigrationListState.Loaded)?.matched.orEmpty()
            .mapNotNull { entry -> (entry.match as? MigrationMatchState.Found)?.let { entry.manga to it.manga } }
        if (pairs.isEmpty() || _progress.value != null) return
        _progress.value = MigrationProgress(0, pairs.size)
        scope.launch {
            val options = options()
            var failed = 0
            pairs.forEachIndexed { index, (from, to) ->
                migrateManga.await(from, to, options, replace).onFailure { failed++ }
                _progress.value = MigrationProgress(index + 1, pairs.size)
            }
            val summary = if (replace) MR.strings.migrate_summary else MR.strings.migrate_copy_summary
            toast(summary.toPlatformString(pairs.size - failed, failed))
            _progress.value = null
            _finished.emit(Unit)
        }
    }

    private suspend fun remove(mangaId: Long) {
        searches.remove(mangaId)?.cancel()
        val left = entries.updateAndGet { list -> list?.filterNot { it.manga.id == mangaId }?.toImmutableList() }
        if (left.isNullOrEmpty()) _finished.emit(Unit)
    }

    private fun update(
        mangaId: Long,
        transform: (MigrationEntry) -> MigrationEntry,
    ) {
        entries.update { list -> list?.map { if (it.manga.id == mangaId) transform(it) else it }?.toImmutableList() }
    }

    private fun options() = MigrationOptions(
        chapters = catalogPreferences.migrateChapters().get(),
        categories = catalogPreferences.migrateCategories().get(),
        tracking = catalogPreferences.migrateTracking().get(),
        entrySettings = catalogPreferences.migrateEntrySettings().get(),
        deleteDownloads = catalogPreferences.migrateDeleteDownloads().get(),
    )

    private fun MigrationMatch.toState() = MigrationMatchState.Found(
        manga = manga,
        sourceName = sourceNames[manga.sourceId] ?: manga.source?.displayName,
        chapters = ChapterSummary.Loaded(count = chapterCount, latestNumber = latestChapter, latestUpload = latestUpload),
    )

    data class Params(
        val mangaIds: List<Long>,
        val sourceIds: List<Long>,
    )

    private companion object {
        private const val CONCURRENT_ENTRIES = 2
    }
}

private fun MigrationEntry.isHidden(
    hideUnmatched: Boolean,
    hideNotNewer: Boolean,
): Boolean = when (val match = match) {
    MigrationMatchState.Searching -> false
    MigrationMatchState.NotFound -> hideUnmatched
    is MigrationMatchState.Found -> hideNotNewer && !match.chapters.isAheadOf(chapters)
}

private fun ChapterSummary.isAheadOf(other: ChapterSummary): Boolean {
    val target = this as? ChapterSummary.Loaded ?: return true
    val current = other as? ChapterSummary.Loaded ?: return true
    val targetLatest = target.latestNumber
    val currentLatest = current.latestNumber
    return if (targetLatest != null && currentLatest != null) targetLatest > currentLatest else target.count > current.count
}
