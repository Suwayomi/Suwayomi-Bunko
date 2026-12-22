/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.globalsearch

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.sources.browse.SourceScreen
import dev.bunko.ui.sources.browse.components.rememberLibraryToggle
import dev.bunko.ui.sources.globalsearch.components.GlobalSearchScreenContent
import dev.bunko.ui.stateViewModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

class GlobalSearchScreen(
    private val initialQuery: String,
) : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = stateViewModel {
            globalSearchViewModel(it, GlobalSearchViewModel.Params(initialQuery))
        }
        val navigator = LocalNavigator.currentOrThrow
        val onMangaLongClick = rememberLibraryToggle(
            categories = vm.categories.collectAsStateWithLifecycle().value,
            findDuplicates = vm::findDuplicates,
            onAdd = vm::addToLibrary,
            onCreateCategory = vm::createCategory,
            onRemove = vm::removeFromLibrary,
        )

        GlobalSearchScreenContent(
            sources = vm.sources.collectAsStateWithLifecycle().value,
            isLoading = vm.isLoading.collectAsStateWithLifecycle().value,
            results = vm.results.collectAsStateWithLifecycle().value,
            query = vm.query.collectAsStateWithLifecycle().value,
            pinnedOnly = vm.pinnedOnly.collectAsStateWithLifecycle().value,
            setPinnedOnly = vm::setPinnedOnly,
            setQuery = vm::setQuery,
            submitSearch = vm::startSearch,
            onSourceClick = { navigator push SourceScreen(it, vm.query.value) },
            onMangaClick = {
                navigator push MangaScreen(it.id)
            },
            onMangaLongClick = onMangaLongClick,
        )
    }
}
