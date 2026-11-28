/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.bunko.ui.history.components.ReadHistoryContent
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.reader.rememberReaderLauncher
import dev.bunko.ui.viewModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

class HistoryScreen : Screen {
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val vm = viewModel { readHistoryViewModel() }
        val state by vm.state.collectAsState()
        val navigator = LocalNavigator.currentOrThrow
        val readerLauncher = rememberReaderLauncher()
        ReadHistoryContent(
            state = state,
            onResume = { readerLauncher.launch(it.chapter.id, it.chapter.mangaId) },
            onOpenManga = { navigator push MangaScreen(it.chapter.mangaId) },
            onRemove = vm::remove,
            onClear = vm::clear,
            onRetry = { vm.reload() },
            onLoadMore = vm::loadMore,
        )
    }
}
