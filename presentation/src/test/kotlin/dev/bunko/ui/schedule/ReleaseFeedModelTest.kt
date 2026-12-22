/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.schedule

import dev.bunko.domain.category.model.Category
import dev.bunko.i18n.MR
import dev.bunko.ui.base.LoadState
import dev.bunko.ui.base.loaded
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ReleaseFeedModelTest {
    private enum class Group(
        override val title: StringResource,
    ) : FeedGroup {
        Soon(MR.strings.schedule_due_soon),
        Later(MR.strings.schedule_later),
    }

    private data class Series(
        val id: Long,
        val categories: List<Long>,
        val day: LocalDate,
        val soon: Boolean,
    )

    private class Feed(
        var answers: MutableList<Result<List<Series>>>,
    ) : ReleaseFeed<Series, Group> {
        var fetches = 0

        override suspend fun fetch(
            refresh: Boolean,
            now: Long,
        ): Result<List<Series>> {
            fetches++
            return answers.removeAt(0)
        }

        override fun mangaId(series: Series) = series.id

        override fun categoryIds(series: Series) = series.categories

        override fun sections(
            shown: List<Series>,
            now: Long,
        ) = shown.groupBy { if (it.soon) Group.Soon else Group.Later }
            .toSortedMap()
            .map { (group, series) -> FeedSection(group, series) }

        override fun isOn(
            series: Series,
            day: LocalDate,
        ) = series.day == day

        override fun week(
            series: List<Series>,
            today: LocalDate,
        ) = emptyList<WeekDay>()

        override val expanded = setOf(Group.Soon)
    }

    private val monday = LocalDate(2026, 12, 14)
    private val tuesday = LocalDate(2026, 12, 15)
    private val library = listOf(
        Series(1, listOf(10), monday, soon = true),
        Series(2, listOf(10, 20), tuesday, soon = false),
        Series(3, listOf(20), tuesday, soon = true),
    )
    private val categories = listOf(Category(10, 0, "Reading", false), Category(20, 1, "Later", false))

    private fun TestScope.model(
        feed: Feed,
        categories: suspend () -> List<Category> = { this@ReleaseFeedModelTest.categories },
    ): Pair<ReleaseFeedModel<Series, Group>, CoroutineScope> {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher + Job())
        val model = ReleaseFeedModel(feed, categories, scope, presentOn = dispatcher)
        scope.launch { model.state.collect {} }
        return model to scope
    }

    @Test
    fun loadsThenFiltersByCategoryAndDay() =
        runTest {
            val (model, scope) = model(Feed(mutableListOf(Result.success(library))))
            advanceUntilIdle()
            val all = model.state.value.loaded!!
            assertEquals(3, all.total)
            assertEquals(listOf(Group.Soon, Group.Later), all.sections.map { it.group })
            assertEquals(listOf(10L, 20L), all.categories.map { it.id })
            assertEquals(listOf(2, 2), all.categories.map { it.count })
            assertEquals(setOf(Group.Soon), all.expanded)

            model.selectCategory(20)
            advanceUntilIdle()
            assertEquals(listOf(3L, 2L), model.state.value.loaded!!.sections.flatMap { s -> s.series.map { it.id } })

            model.selectDay(tuesday)
            model.selectCategory(10)
            advanceUntilIdle()
            assertEquals(listOf(2L), model.state.value.loaded!!.sections.flatMap { s -> s.series.map { it.id } })
            assertEquals(3, model.state.value.loaded!!.total, "the total counts the library before the filters")

            model.selectDay(tuesday)
            model.toggle(Group.Later)
            advanceUntilIdle()
            assertEquals(null, model.state.value.loaded!!.selectedDay, "picking the chosen day again clears it")
            assertEquals(setOf(Group.Soon, Group.Later), model.state.value.loaded!!.expanded)
            scope.cancel()
        }

    @Test
    fun aFailureShowsItsHintAndLoadTriesAgain() =
        runTest {
            val feed = Feed(mutableListOf(Result.failure(IOException("down")), Result.success(emptyList())))
            val (model, scope) = model(feed)
            advanceUntilIdle()
            assertIs<LoadState.Failed>(model.state.value)

            model.load()
            advanceUntilIdle()
            assertEquals(2, feed.fetches)
            assertEquals(0, model.state.value.loaded!!.total, "an empty library is told apart from a filter that hides all")
            scope.cancel()
        }

    @Test
    fun refreshKeepsTheListOnScreen() =
        runTest {
            val feed = Feed(mutableListOf(Result.success(library), Result.success(library.take(1))))
            val (model, scope) = model(feed)
            advanceUntilIdle()
            model.refresh()
            assertTrue(model.isRefreshing.value)
            assertIs<LoadState.Loaded<*>>(model.state.value)
            advanceUntilIdle()
            assertEquals(1, model.state.value.loaded!!.total)
            assertEquals(false, model.isRefreshing.value)
            scope.cancel()
        }

    @Test
    fun bothTabsShareOneCategoryFetchUntilItSucceeds() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val scope = CoroutineScope(dispatcher + Job())
            var calls = 0
            val answers = mutableListOf(null, categories)
            val shared = SharedFetch(scope) {
                calls++
                answers.removeAt(0)
            }
            val upcoming = ReleaseFeedModel(Feed(mutableListOf(Result.success(library))), { shared.get().orEmpty() }, scope, dispatcher)
            scope.launch { upcoming.state.collect {} }
            advanceUntilIdle()
            assertEquals(1, calls)
            assertEquals(emptyList(), upcoming.state.value.loaded!!.categories, "a failed fetch shows no chips")

            val recent = ReleaseFeedModel(Feed(mutableListOf(Result.success(library))), { shared.get().orEmpty() }, scope, dispatcher)
            val other = ReleaseFeedModel(Feed(mutableListOf(Result.success(library))), { shared.get().orEmpty() }, scope, dispatcher)
            scope.launch { recent.state.collect {} }
            scope.launch { other.state.collect {} }
            advanceUntilIdle()
            assertEquals(2, calls, "after a failure the next tab fetches again, and only once for both")
            assertEquals(2, recent.state.value.loaded!!.categories.size)
            scope.cancel()
        }
}
