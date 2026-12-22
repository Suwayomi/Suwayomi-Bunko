/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.chapter.service

import dev.bunko.domain.chapter.model.ChapterProgress

interface PendingProgressStore {
    fun load(): Map<Long, ChapterProgress>

    fun save(pending: Collection<ChapterProgress>)
}
