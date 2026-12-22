/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.library.service

import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.schedule.ReleaseHistory
import dev.bunko.domain.library.model.LibraryStatistics
import dev.bunko.domain.library.model.UpdaterJobsInfo
import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    suspend fun addMangaToLibrary(mangaId: Long)

    suspend fun removeMangaFromLibrary(mangaIds: List<Long>)

    suspend fun getLibraryManga(): List<Manga>

    suspend fun getLibraryMangaWithTitle(title: String): List<Manga>

    fun libraryUpdateSubscription(): Flow<UpdaterJobsInfo>

    suspend fun getReleaseHistory(since: Long): List<ReleaseHistory>

    suspend fun getStatistics(): LibraryStatistics
}
