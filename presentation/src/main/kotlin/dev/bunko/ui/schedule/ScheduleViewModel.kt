/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.schedule

import androidx.compose.runtime.Immutable
import com.diamondedge.logging.logging
import dev.bunko.domain.category.interactor.GetCategories
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.schedule.GetRecentReleases
import dev.bunko.domain.schedule.GetReleaseSchedule
import dev.bunko.ui.base.LoadState
import dev.bunko.ui.base.today
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import dev.bunko.core.di.AppScope
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.StringResource
import me.tatarka.inject.annotations.Inject
import kotlin.time.Clock

@Inject
class ScheduleViewModel(
    getReleaseSchedule: GetReleaseSchedule,
    getRecentReleases: GetRecentReleases,
    private val getCategories: GetCategories,
    private val tabMemory: ScheduleTabMemory,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    var lastTab: ScheduleTab
        get() = tabMemory.last
        set(value) {
            tabMemory.last = value
        }

    private val sharedCategories = SharedFetch(scope) { getCategories.await().getOrNull() }

    private suspend fun categories(): List<Category> = sharedCategories.get().orEmpty()

    val upcoming by lazy { ReleaseFeedModel(UpcomingFeed(getReleaseSchedule), ::categories, scope) }

    val recent by lazy { ReleaseFeedModel(RecentFeed(getRecentReleases), ::categories, scope) }
}

internal class SharedFetch<T : Any>(
    private val scope: CoroutineScope,
    private val fetch: suspend () -> T?,
) {
    private val lock = Mutex()
    private var pending: Deferred<T?>? = null

    suspend fun get(): T? {
        val current = lock.withLock { pending ?: scope.async { fetch() }.also { pending = it } }
        val value = current.await()
        if (value == null) lock.withLock { if (pending === current) pending = null }
        return value
    }
}

@Immutable
data class FeedContent<S, G>(
    val sections: List<FeedSection<S, G>>,
    val total: Int,
    val categories: List<CategoryChip>,
    val selectedCategory: Long?,
    val week: List<WeekDay>,
    val selectedDay: LocalDate?,
    val expanded: Set<G>,
    val now: Long,
)

class ReleaseFeedModel<S, G>(
    private val feed: ReleaseFeed<S, G>,
    private val categories: suspend () -> List<Category>,
    private val scope: CoroutineScope,
    presentOn: CoroutineDispatcher = Dispatchers.Default,
) where G : Enum<G>, G : FeedGroup {
    private class Source<S>(
        val series: List<S>,
        val categories: List<Category>,
    )

    private val source = MutableStateFlow<LoadState<Source<S>>>(LoadState.Loading)
    private val selectedCategory = MutableStateFlow<Long?>(null)
    private val selectedDay = MutableStateFlow<LocalDate?>(null)
    private val expanded = MutableStateFlow(feed.expanded)

    val state: StateFlow<LoadState<FeedContent<S, G>>> = combine(source, selectedCategory, selectedDay, expanded, ::present)
        .flowOn(presentOn)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), LoadState.Loading)

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()

    init {
        scope.launch { fetch(refresh = false) }
    }

    fun load() {
        source.value = LoadState.Loading
        scope.launch { fetch(refresh = false) }
    }

    fun refresh() {
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        scope.launch {
            fetch(refresh = true)
            _isRefreshing.value = false
        }
    }

    private suspend fun fetch(refresh: Boolean) =
        coroutineScope {
            val categories = async { categories() }
            val now = Clock.System.now().toEpochMilliseconds()
            feed.fetch(refresh, now)
                .onSuccess { source.value = LoadState.Loaded(Source(it, categories.await())) }
                .onFailure {
                    log.warn(it) { "Release feed failed to load" }
                    source.value = LoadState.failed(it)
                }
        }

    fun mangaId(series: S): Long = feed.mangaId(series)

    fun selectCategory(id: Long?) {
        selectedCategory.value = id
    }

    fun selectDay(day: LocalDate) {
        selectedDay.value = day.takeUnless { it == selectedDay.value }
    }

    fun toggle(group: G) {
        expanded.value = if (group in expanded.value) expanded.value - group else expanded.value + group
    }

    private fun present(
        source: LoadState<Source<S>>,
        category: Long?,
        day: LocalDate?,
        expanded: Set<G>,
    ): LoadState<FeedContent<S, G>> =
        when (source) {
            LoadState.Loading -> LoadState.Loading
            is LoadState.Failed -> source
            is LoadState.Loaded -> {
                val now = Clock.System.now().toEpochMilliseconds()
                val series = source.value.series
                val inCategory = if (category == null) series else series.filter { category in feed.categoryIds(it) }
                val shown = if (day == null) inCategory else inCategory.filter { feed.isOn(it, day) }
                LoadState.Loaded(
                    FeedContent(
                        sections = feed.sections(shown, now),
                        total = series.size,
                        categories = categoryChips(series.map(feed::categoryIds), source.value.categories),
                        selectedCategory = category,
                        week = feed.week(inCategory, today()),
                        selectedDay = day,
                        expanded = expanded,
                        now = now,
                    ),
                )
            }
        }

    private companion object {
        val log = logging()
    }
}

enum class ScheduleTab(
    val title: StringResource,
) {
    Upcoming(MR.strings.schedule_tab_upcoming),
    Recent(MR.strings.schedule_tab_recent),
}

@AppScope
@Inject
class ScheduleTabMemory {
    @Volatile
    var last: ScheduleTab = ScheduleTab.Upcoming
}
