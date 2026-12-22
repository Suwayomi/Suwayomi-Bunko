/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.service.MangaRepository
import com.diamondedge.logging.logging
import io.ktor.http.decodeURLQueryComponent
import io.ktor.http.encodeURLQueryComponent
import me.tatarka.inject.annotations.Inject

@Inject
class UpdateMangaMeta(
    private val mangaRepository: MangaRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(
        manga: Manga,
        readerMode: String = manga.meta.bunkoReaderMode.decodeURLQueryComponent(),
    ): Result<Unit> =
        log.logged({ "Failed to update ${manga.title}(${manga.id}) meta" }) {
            if (readerMode.encodeURLQueryComponent() != manga.meta.bunkoReaderMode) {
                mangaRepository.updateMangaMeta(manga.id, MetaKey.ReaderMode, readerMode)
                serverListeners.updateManga(manga.id)
            }
        }

    companion object {
        private val log = logging()
    }
}
