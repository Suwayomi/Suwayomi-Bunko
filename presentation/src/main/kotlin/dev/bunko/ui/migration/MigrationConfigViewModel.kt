/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.compose.runtime.Immutable
import dev.bunko.domain.source.interactor.GetSourceList
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.service.CatalogPreferences
import dev.bunko.ui.base.userMessage
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject

@Immutable
data class MigrationTargetSource(
    val source: Source,
    val selected: Boolean,
)

@Immutable
sealed interface MigrationConfigState {
    data object Loading : MigrationConfigState

    data class Loaded(
        val sources: ImmutableList<MigrationTargetSource>,
    ) : MigrationConfigState {
        val selectedIds: List<Long> get() = sources.filter { it.selected }.map { it.source.id }
    }
}

@Inject
class MigrationConfigViewModel(
    private val getSourceList: GetSourceList,
    private val catalogPreferences: CatalogPreferences,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    val chapters = catalogPreferences.migrateChapters().asStateFlow()
    val categories = catalogPreferences.migrateCategories().asStateFlow()
    val tracking = catalogPreferences.migrateTracking().asStateFlow()
    val entrySettings = catalogPreferences.migrateEntrySettings().asStateFlow()
    val deleteDownloads = catalogPreferences.migrateDeleteDownloads().asStateFlow()
    val keywords = catalogPreferences.migrationKeywords().asStateFlow()
    val hideUnmatched = catalogPreferences.migrationHideUnmatched().asStateFlow()
    val hideNotNewer = catalogPreferences.migrationHideNotNewer().asStateFlow()
    val byChapterNumber = catalogPreferences.migrationByChapterNumber().asStateFlow()

    private val selected = catalogPreferences.migrationSources().asStateFlow()
    private val pinned = catalogPreferences.pinnedSources().stateIn(scope)
    private val installed = MutableStateFlow<List<Source>?>(null)

    val state: StateFlow<MigrationConfigState> =
        combine(installed, catalogPreferences.languages().stateIn(scope), selected) { installed, languages, selected ->
            if (installed == null) return@combine MigrationConfigState.Loading
            val available = installed.filter { it.id != Source.LOCAL_SOURCE_ID && it.lang in languages }
            val byId = available.associateBy { it.id }
            val picked = selected.distinct().mapNotNull { byId[it] }
            val rest = (available - picked.toSet()).sortedWith(
                compareBy<Source, String>(String.CASE_INSENSITIVE_ORDER) { it.lang }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
            )
            MigrationConfigState.Loaded(
                (picked.map { MigrationTargetSource(it, true) } + rest.map { MigrationTargetSource(it, false) }).toImmutableList(),
            )
        }.stateIn(scope, SharingStarted.Eagerly, MigrationConfigState.Loading)

    init {
        scope.launch {
            val sources = getSourceList.await(onError = { toast(it.userMessage.toPlatformString()) })
            if (!catalogPreferences.migrationSources().isSet()) {
                val pinnedIds = pinned.value
                selected.value = sources.orEmpty().filter { it.id.toString() in pinnedIds }.map { it.id }
            }
            installed.value = sources.orEmpty()
        }
    }

    fun toggle(id: Long) {
        val current = visibleSelection()
        selected.value = if (id in current) current - id else current + id
    }

    fun move(
        id: Long,
        by: Int,
    ) {
        val current = visibleSelection().toMutableList()
        val from = current.indexOf(id)
        val to = from + by
        if (from < 0 || to !in current.indices) return
        current.add(to, current.removeAt(from))
        selected.value = current
    }

    fun selectAll() {
        selected.value = loaded()?.sources?.map { it.source.id }.orEmpty()
    }

    fun selectNone() {
        selected.value = emptyList()
    }

    fun selectPinned() {
        val pinnedIds = pinned.value
        selected.value = loaded()?.sources?.map { it.source.id }?.filter { it.toString() in pinnedIds }.orEmpty()
    }

    private fun loaded() = state.value as? MigrationConfigState.Loaded

    private fun visibleSelection() = loaded()?.selectedIds.orEmpty()
}
