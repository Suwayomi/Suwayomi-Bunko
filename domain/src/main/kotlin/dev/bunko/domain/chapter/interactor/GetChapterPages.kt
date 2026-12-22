/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.chapter.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.chapter.service.ChapterRepository
import com.diamondedge.logging.logging
import io.ktor.client.request.HttpRequestBuilder
import me.tatarka.inject.annotations.Inject

@Inject
class GetChapterPages(
    private val chapterRepository: ChapterRepository,
) {
    suspend fun await(chapterId: Long): Result<List<String>> =
        log.logged({ "Failed to get pages for $chapterId" }) { chapterRepository.getPages(chapterId) }

    suspend fun await(
        url: String,
        block: HttpRequestBuilder.() -> Unit,
    ): Result<ByteArray> = log.logged({ "Failed to get page $url" }) { chapterRepository.getPage(url, block) }

    companion object {
        private val log = logging()
    }
}
