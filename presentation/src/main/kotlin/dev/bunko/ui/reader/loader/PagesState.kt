/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader.loader

import dev.bunko.ui.reader.model.ReaderPage

sealed class PagesState {
    data object Loading : PagesState()

    data class Success(
        val pages: List<ReaderPage>,
    ) : PagesState()

    data object Empty : PagesState()
}
