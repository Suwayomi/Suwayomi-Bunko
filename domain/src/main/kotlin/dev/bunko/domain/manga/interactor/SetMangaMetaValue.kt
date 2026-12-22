/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.manga.service.MangaRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class SetMangaMetaValue(
    private val mangaRepository: MangaRepository,
    private val serverListeners: ServerListeners,
) {
    /** Stores [value] under [key] on the entry; null removes the key. */
    suspend fun await(
        mangaId: Long,
        key: MetaKey,
        value: String?,
    ): Result<Unit> =
        log.logged({ "Failed to save $key of $mangaId" }) {
            if (value == null) {
                mangaRepository.deleteMangaMeta(mangaId, key)
            } else {
                mangaRepository.updateMangaMeta(mangaId, key, value)
            }
            serverListeners.updateManga(mangaId)
        }

    companion object {
        private val log = logging()
    }
}
