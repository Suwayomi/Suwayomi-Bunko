/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.filter

import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import dev.bunko.domain.source.model.sourcefilters.SourceFilter.Sort.SelectionChange
import dev.bunko.ui.sources.browse.filter.model.SourceFiltersView
import dev.bunko.ui.sources.browse.filter.model.activeCount
import dev.bunko.ui.sources.browse.filter.model.next
import dev.bunko.ui.sources.browse.filter.model.toSourceFilter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@RunWith(RobolectricTestRunner::class)
class SourceFiltersViewModelTest {
    private val reload = CompletableDeferred<List<SourceFilter>>()
    private val answers = ArrayDeque(listOf(CompletableDeferred<List<SourceFilter>>(everyFilter()), reload))

    private fun loadedViewModel() = sourceFiltersViewModel { answers.removeFirst().await() }

    private fun SourceFiltersViewModel.choices() = filters.value.map { it.toSourceFilter() }

    private fun SourceFiltersViewModel.changeAll() = filters.value.forEach { it.change() }

    private fun SourceFiltersViewModel.changed() = choices().sumOf { it.activeCount() }

    private fun SourceFiltersView<*, *>.change() {
        when (this) {
            is SourceFiltersView.CheckBox -> updateState(!state.value)
            is SourceFiltersView.TriState -> updateState(state.value.next())
            is SourceFiltersView.Text -> updateState("changed")
            is SourceFiltersView.Select -> updateState(1)
            is SourceFiltersView.Sort -> updateState(SelectionChange(ascending = false, index = 1))
            is SourceFiltersView.Group -> state.value.forEach { it.change() }
            is SourceFiltersView.Header, is SourceFiltersView.Separator -> Unit
        }
    }

    @Test
    fun `two loads of the same filter are not equal`() {
        everyFilter().forEach { assertNotEquals(SourceFiltersView(0, it), SourceFiltersView(0, it), it.name) }
    }

    @Test
    fun `reset shows every default before the server answers`() {
        val viewModel = loadedViewModel()
        viewModel.changeAll()
        assertEquals(7, viewModel.changed())

        viewModel.resetFilters()

        assertEquals(everyFilter(), viewModel.choices())
    }

    @Test
    fun `reset shows every default although the reload fails`() {
        val viewModel = loadedViewModel()
        viewModel.changeAll()

        viewModel.resetFilters()
        reload.completeExceptionally(IOException("no connection"))

        assertEquals(everyFilter(), viewModel.choices())
    }

    @Test
    fun `a choice made after reset stays when the same list arrives`() {
        val viewModel = loadedViewModel()
        viewModel.resetFilters()
        viewModel.changeAll()

        reload.complete(everyFilter())

        assertEquals(7, viewModel.changed())
    }

    @Test
    fun `a list the source fills on reset replaces the last one`() {
        val filled = everyFilter() + SourceFilter.Checkbox(8, "Oneshot", default = false)
        val viewModel = loadedViewModel()
        viewModel.resetFilters()

        reload.complete(filled)
        assertEquals(filled, viewModel.choices())

        answers += CompletableDeferred()
        viewModel.changeAll()
        viewModel.resetFilters()
        assertEquals(filled, viewModel.choices())
    }

    @Test
    fun `the filter button stays while the filters reload`() =
        runTest {
            val first = CompletableDeferred<List<SourceFilter>>().also { answers[0] = it }
            val viewModel = loadedViewModel()
            val shown = mutableListOf<Boolean>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.filterButtonEnabled.collect { shown += it } }
            first.complete(everyFilter())

            viewModel.resetFilters()
            assertEquals(everyFilter(), viewModel.choices())
            reload.complete(everyFilter())

            assertEquals(listOf(false, true), shown)
        }
}
