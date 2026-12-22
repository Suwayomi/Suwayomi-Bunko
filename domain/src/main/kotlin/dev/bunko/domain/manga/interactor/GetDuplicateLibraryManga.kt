/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import com.diamondedge.logging.logging
import dev.bunko.domain.base.logged
import dev.bunko.domain.library.service.LibraryRepository
import dev.bunko.domain.manga.model.Manga
import me.tatarka.inject.annotations.Inject

@Inject
class GetDuplicateLibraryManga(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun await(manga: Manga): Result<List<Manga>> {
        val title = searchTitle(manga.title)
        if (title.isEmpty()) return Result.success(emptyList())
        return log.logged({ "Failed to find library duplicates of ${manga.title}(${manga.id})" }) {
            libraryRepository.getLibraryMangaWithTitle(title).filter { it.id != manga.id }
        }
    }

    companion object {
        private val log = logging()

        internal fun searchTitle(title: String): String =
            FindMigrationMatch.withoutBrackets(title)
                .split(FindMigrationMatch.spaces)
                .filter { it.isNotEmpty() }
                .joinToString(" ")
                .trim { !it.isLetterOrDigit() }
    }
}
