/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.category.service.CategoryRepository
import com.diamondedge.logging.logging
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.singleOrNull
import me.tatarka.inject.annotations.Inject

@Inject
class CreateCategory(
    private val categoryRepository: CategoryRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(
        name: String,
        onError: suspend (Throwable) -> Unit = {},
    ): Category? = asFlow(name)
        .catch {
            onError(it)
            log.warn(it) { "Failed to create category $name" }
        }
        .singleOrNull()

    fun asFlow(name: String) =
        categoryRepository.createCategory(name)
            .onEach { serverListeners.updateCategoryManga(it.id) }

    companion object {
        private val log = logging()
    }
}
