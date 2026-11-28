/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import com.diamondedge.logging.logging
import dev.bunko.domain.library.service.LibraryRepository
import dev.bunko.domain.manga.model.Manga
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.singleOrNull
import me.tatarka.inject.annotations.Inject

@Inject
class GetDuplicateLibraryManga(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun await(manga: Manga): List<Manga> {
        val title = manga.title.replace(bracketed, " ").replace(spaces, " ").trim { !it.isLetterOrDigit() }
        if (title.isEmpty()) return emptyList()
        return libraryRepository.getLibraryMangaWithTitle(title)
            .catch { log.warn(it) { "Failed to find library duplicates of ${manga.title}(${manga.id})" } }
            .singleOrNull()
            ?.filter { it.id != manga.id }
            .orEmpty()
    }

    companion object {
        private val log = logging()
        private val spaces = Regex("""\s+""")
        private val bracketed = Regex("""[(\[][^)\]]*[)\]]""")
    }
}
