/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.service

import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.manga.model.Manga
import kotlinx.coroutines.flow.Flow

interface MangaRepository {
    fun getManga(
        mangaId: Long,
        cacheFirst: Boolean = false,
    ): Flow<Manga>

    suspend fun refreshManga(mangaId: Long): Manga

    suspend fun updateMangaMeta(
        mangaId: Long,
        key: MetaKey,
        value: String,
    )

    suspend fun deleteMangaMeta(
        mangaId: Long,
        key: MetaKey,
    )

    suspend fun getCover(path: String): ByteArray
}
