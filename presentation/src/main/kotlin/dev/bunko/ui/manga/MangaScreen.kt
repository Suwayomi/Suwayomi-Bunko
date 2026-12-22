/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.manga

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.manga.components.MangaScreenContent
import dev.bunko.ui.viewModel

class MangaScreen(
    private val mangaId: Long,
) : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel {
            mangaViewModel(MangaScreenViewModel.Params(mangaId))
        }

        val header = vm.header.collectAsStateWithLifecycle().value
        CoverAccentTheme(mangaId, header.manga, vm.coverAccents) { onCoverBitmap ->
            MangaScreenContent(
                header = header,
                chapterList = vm.chapterList.collectAsStateWithLifecycle().value,
                selection = vm.selected.collectAsStateWithLifecycle().value,
                categories = vm.categoryChoice.collectAsStateWithLifecycle().value,
                chooseCategoriesRequests = vm.chooseCategoriesRequests,
                sourceMissingPrompts = vm.sourceMissingPrompts,
                tracking = vm.tracking,
                actions = vm,
                onCoverBitmap = onCoverBitmap,
            )
        }
    }
}
