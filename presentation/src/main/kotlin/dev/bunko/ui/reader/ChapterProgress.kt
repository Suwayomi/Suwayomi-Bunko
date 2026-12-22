/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader

import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.model.ChapterProgress

internal fun Chapter.withProgress(progress: ChapterProgress?): Chapter =
    if (progress == null) {
        this
    } else {
        copy(
            read = progress.read ?: read,
            lastPageRead = progress.lastPageRead ?: lastPageRead,
            meta = progress.pageOffset?.let { meta.copy(bunkoPageOffset = it) } ?: meta,
        )
    }
