/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.categories

import dev.bunko.ui.base.toastFailure
import dev.bunko.ui.base.userMessage
import androidx.compose.runtime.Stable
import dev.bunko.domain.category.interactor.CreateCategory
import dev.bunko.domain.category.interactor.DeleteCategory
import dev.bunko.domain.category.interactor.GetCategories
import dev.bunko.domain.category.interactor.ModifyCategory
import dev.bunko.domain.category.interactor.ReorderCategory
import dev.bunko.domain.category.model.Category
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.Length
import dev.bunko.uicore.vm.ViewModel
import com.diamondedge.logging.logging
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.minus
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.plus
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.tatarka.inject.annotations.Inject
import dev.bunko.core.di.ApplicationScope

@Inject
class CategoriesScreenViewModel(
    private val getCategories: GetCategories,
    private val createCategory: CreateCategory,
    private val deleteCategory: DeleteCategory,
    private val modifyCategory: ModifyCategory,
    private val reorderCategory: ReorderCategory,
    private val appScope: ApplicationScope,
    private val contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    private var originalCategories = emptyList<Category>()
    private val _categories = MutableStateFlow<ImmutableList<MenuCategory>>(persistentListOf())
    val categories = _categories.asStateFlow()

    init {
        scope.launch {
            getCategories()
        }
    }

    private suspend fun getCategories() {
        _categories.value = persistentListOf()
        getCategories.await(true)
            .onSuccess { categories ->
                _categories.value = categories
                    .sortedBy { it.order }
                    .also { originalCategories = it }
                    .map { it.toMenuCategory() }
                    .toImmutableList()
            }
            .onFailure { toastFailure(it) }
    }

    override fun onDispose() {
        val wanted = _categories.value
        val original = originalCategories
        appScope.launch(CoroutineExceptionHandler { _, e -> log.warn(e) { "Error updating remote categories" } }) {
            updateRemoteCategories(wanted, original)
        }
        super.onDispose()
    }

    private suspend fun updateRemoteCategories(
        wanted: List<MenuCategory>,
        original: List<Category>,
    ) {
        val onError: suspend (Throwable) -> Unit = {
            val message = it.userMessage.toPlatformString()
            withContext(Dispatchers.Main) { contextWrapper.toast(message, Length.SHORT) }
        }
        wanted.filter { it.id == null }.forEach { createCategory.await(it.name).onFailure { failure -> onError(failure) } }
        original.forEach { originalCategory ->
            val category = wanted.find { it.id == originalCategory.id }
            if (category == null) {
                deleteCategory.await(originalCategory).onFailure { onError(it) }
            } else if (category.name != originalCategory.name) {
                modifyCategory.await(originalCategory, category.name).onFailure { onError(it) }
            }
        }
        if (wanted.map { it.id } == original.map { it.id }) return
        val server = getCategories.await(true).onFailure { onError(it) }.getOrNull()?.sortedBy { it.order }?.toMutableList() ?: return
        var position = 0
        wanted.sortedBy { it.order }.forEach { category ->
            val current = server.indexOfFirst { if (category.id != null) it.id == category.id else it.name == category.name }
            if (current == -1) return@forEach
            if (current != position) {
                reorderCategory.await(server[current].id, position + 1).onFailure { onError(it) }
                server.add(position, server.removeAt(current))
            }
            position++
        }
    }

    fun renameCategory(
        category: MenuCategory,
        newName: String,
    ) {
        _categories.value =
            (_categories.value.toPersistentList() - category + category.copy(name = newName)).sortedBy { it.order }
                .toImmutableList()
    }

    fun deleteCategory(category: MenuCategory) {
        _categories.value = _categories.value.toPersistentList() - category
    }

    private var nextNewKey = 0

    fun createCategory(name: String) {
        _categories.value =
            _categories.value.toPersistentList() + MenuCategory(
                order = categories.value.size + 1,
                name = name,
                default = false,
                newKey = ++nextNewKey,
            )
    }

    fun moveUp(category: MenuCategory) = move(category, -1)

    fun moveDown(category: MenuCategory) = move(category, 1)

    private fun move(
        category: MenuCategory,
        by: Int,
    ) {
        val categories = _categories.value.toMutableList()
        val index = categories.indexOf(category)
        if (index == -1 || index + by !in categories.indices) return
        categories.add(index + by, categories.removeAt(index))
        _categories.value = categories
            .mapIndexed { i, menuCategory -> menuCategory.copy(order = i + 1) }
            .toImmutableList()
    }

    private fun Category.toMenuCategory() = MenuCategory(id, order, name, default, size)

    @Stable
    data class MenuCategory(
        val id: Long? = null,
        val order: Int,
        val name: String,
        val default: Boolean = false,
        val size: Int = 0,
        val newKey: Int = 0,
    ) {
        val key: Any get() = id ?: "new-$newKey"
    }

    private companion object {
        private val log = logging()
    }
}
