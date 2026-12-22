/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.offline.model

import dev.bunko.domain.chapter.model.Chapter

sealed interface OfflineState {
    data class Downloading(
        val progress: Float,
    ) : OfflineState

    data object Downloaded : OfflineState
}

class OfflineChapterMeta(
    val mangaTitle: String,
    val pageCount: Int,
    val chapter: Chapter,
)
