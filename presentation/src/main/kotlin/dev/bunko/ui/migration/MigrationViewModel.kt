/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import dev.bunko.ui.base.toastFailure
import androidx.compose.runtime.Immutable
import dev.bunko.domain.chapter.interactor.GetChapters
import dev.bunko.domain.chapter.interactor.RefreshChapters
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.manga.interactor.GetManga
import dev.bunko.domain.manga.interactor.MigrateManga
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.source.service.CatalogPreferences
import dev.bunko.i18n.MR
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

@Inject
class MigrationViewModel(
    private val getManga: GetManga,
    private val getChapters: GetChapters,
    private val refreshChapters: RefreshChapters,
    private val migrateManga: MigrateManga,
    private val catalogPreferences: CatalogPreferences,
    contextWrapper: ContextWrapper,
    @Assisted private val params: Params,
) : ViewModel(contextWrapper) {
    private val _from = MutableStateFlow<Manga?>(null)
    val from = _from.asStateFlow()

    private val _fromChapters = MutableStateFlow<ChapterSummary>(ChapterSummary.Loading)
    val fromChapters = _fromChapters.asStateFlow()

    private val _target = MutableStateFlow<Manga?>(null)
    val target = _target.asStateFlow()

    private val _targetChapters = MutableStateFlow<ChapterSummary>(ChapterSummary.Loading)
    val targetChapters = _targetChapters.asStateFlow()
    private val loadedTargetSummaries = mutableMapOf<Long, ChapterSummary.Loaded>()
    private val targetChapterFetches = mutableMapOf<Long, Job>()

    val options = MigrationOptionPref.entries
        .map { MigrationOptionToggle(it, it.preference(catalogPreferences).asStateFlow()) }
        .toImmutableList()

    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    private val _finished = Channel<Manga>(Channel.BUFFERED)
    val finished = _finished.receiveAsFlow()

    init {
        scope.launch { _from.value = getManga.await(params.mangaId).onFailure { toastFailure(it) }.getOrNull() }
        scope.launch { _fromChapters.value = ChapterSummary.of(getChapters.await(params.mangaId).getOrNull()) }
        params.targetId?.let { targetId ->
            scope.launch {
                val target = getManga.await(targetId).onFailure { toastFailure(it) }.getOrNull()
                if (target != null && _target.value == null) selectTarget(target)
            }
        }
    }

    fun selectTarget(manga: Manga?) {
        _target.value = manga
        if (manga == null) return
        val cached = loadedTargetSummaries[manga.id]
        _targetChapters.value = cached ?: ChapterSummary.Loading
        if (cached != null || targetChapterFetches[manga.id]?.isActive == true) return
        targetChapterFetches[manga.id] = scope.launch {
            val chapters = (if (manga.id == params.mangaId) getChapters.await(manga.id) else refreshChapters.await(manga.id)).getOrNull()
            val summary = ChapterSummary.of(chapters)
            if (summary is ChapterSummary.Loaded) loadedTargetSummaries[manga.id] = summary
            if (_target.value?.id == manga.id) _targetChapters.value = summary
        }
    }

    fun migrate(
        target: Manga,
        replace: Boolean,
    ) {
        if (target.id == params.mangaId) {
            toast(MR.strings.migrate_same_entry.toPlatformString())
            return
        }
        if (_running.value) return
        _running.value = true
        scope.launch {
            targetChapterFetches[target.id]?.join()
            val from = _from.value ?: getManga.await(params.mangaId).getOrNull()
            if (from == null) {
                toast(MR.strings.migrate_failed.toPlatformString())
                _running.value = false
                return@launch
            }
            val options = catalogPreferences.migrationOptions()
            migrateManga.await(from, target, options, replace)
                .onSuccess {
                    toast((if (replace) MR.strings.migrate_done else MR.strings.migrate_copied).toPlatformString(target.title))
                    _target.value = null
                    _finished.send(target)
                }
                .onFailure { toastFailure(it, MR.strings.migrate_failed_reason) }
            _running.value = false
        }
    }

    data class Params(
        val mangaId: Long,
        val targetId: Long? = null,
    )
}

@Immutable
sealed interface ChapterSummary {
    data object Loading : ChapterSummary

    data object Failed : ChapterSummary

    data class Loaded(
        val count: Int,
        val latestNumber: Float?,
        val latestUpload: Long?,
    ) : ChapterSummary

    companion object {
        fun of(chapters: List<Chapter>?): ChapterSummary =
            if (chapters == null) {
                Failed
            } else {
                Loaded(
                    count = chapters.size,
                    latestNumber = chapters.filter { it.chapterNumber >= 0f }.maxOfOrNull { it.chapterNumber },
                    latestUpload = chapters.maxOfOrNull { it.uploadDate }?.takeIf { it > 0 },
                )
            }
    }
}
