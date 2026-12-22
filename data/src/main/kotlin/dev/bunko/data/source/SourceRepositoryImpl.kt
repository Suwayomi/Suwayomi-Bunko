package dev.bunko.data.source

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.graphql.fragment.MangaItemFragment
import dev.bunko.data.util.answered
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.data.util.sameNamed
import dev.bunko.data.graphql.FetchLatestMangaMutation
import dev.bunko.data.graphql.FetchPopularMangaMutation
import dev.bunko.data.graphql.FetchSearchMangaMutation
import dev.bunko.data.graphql.GetSourceFiltersQuery
import dev.bunko.data.graphql.GetSourceListQuery
import dev.bunko.data.graphql.GetSourcePreferencesQuery
import dev.bunko.data.graphql.SetSourceSettingMutation
import dev.bunko.data.graphql.fragment.SourceFragment
import dev.bunko.data.graphql.type.FilterChangeInput
import dev.bunko.data.graphql.type.SortSelectionInput
import dev.bunko.data.graphql.type.SourcePreferenceChangeInput
import dev.bunko.data.graphql.type.TriState
import dev.bunko.data.manga.MangaRepositoryImpl.Companion.toManga
import dev.bunko.data.util.toOptional
import dev.bunko.domain.source.model.MangaPage
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import dev.bunko.domain.source.model.sourcefilters.SourceFilter.TriState.TriStateValue
import dev.bunko.domain.source.model.sourcepreference.CheckBoxSourcePreference
import dev.bunko.domain.source.model.sourcepreference.EditTextSourcePreference
import dev.bunko.domain.source.model.sourcepreference.ListSourcePreference
import dev.bunko.domain.source.model.sourcepreference.MultiSelectListSourcePreference
import dev.bunko.domain.source.model.sourcepreference.SourcePreference
import dev.bunko.domain.source.model.sourcepreference.SwitchSourcePreference
import dev.bunko.domain.source.service.SourceRepository

class SourceRepositoryImpl(
    private val apollo: ApolloAppClient,
) : SourceRepository {
    override suspend fun getSourceList(): List<Source> =
        apollo.fetch(GetSourceListQuery()).sources.nodes.map { it.sourceFragment.toSource() }


    override suspend fun getPopularManga(
        sourceId: Long,
        pageNum: Int,
    ): MangaPage {
        val page = apollo.mutate(FetchPopularMangaMutation(sourceId, pageNum)).fetchSourceManga.answered(LIST_TITLES)
        return mangaPage(page.mangas.map { it.mangaItemFragment }, page.hasNextPage)
    }

    override suspend fun getLatestManga(
        sourceId: Long,
        pageNum: Int,
    ): MangaPage {
        val page = apollo.mutate(FetchLatestMangaMutation(sourceId, pageNum)).fetchSourceManga.answered(LIST_TITLES)
        return mangaPage(page.mangas.map { it.mangaItemFragment }, page.hasNextPage)
    }

    override suspend fun getFilterList(sourceId: Long): List<SourceFilter> =
        apollo.fetch(GetSourceFiltersQuery(sourceId)).source.filters.mapIndexed { index, filter -> filter.toSourceFilter(index) }

    private fun GetSourceFiltersQuery.Filter.toSourceFilter(index: Int): SourceFilter =
        onCheckBoxFilter?.let { SourceFilter.Checkbox(index, it.name, it.checkBoxFilterDefault) }
            ?: onHeaderFilter?.let { SourceFilter.Header(index, it.name) }
            ?: onSelectFilter?.let { SourceFilter.Select(index, it.name, it.values, it.selectFilterDefault) }
            ?: onTriStateFilter?.let { SourceFilter.TriState(index, it.name, it.triStateFilterDefault.toTriStateValue()) }
            ?: onTextFilter?.let { SourceFilter.Text(index, it.name, it.textFilterDefault) }
            ?: onSortFilter?.let { sort ->
                SourceFilter.Sort(
                    index,
                    sort.name,
                    sort.values,
                    sort.sortFilterDefault?.let { SourceFilter.Sort.SelectionChange(it.ascending, it.index) },
                )
            }
            ?: onSeparatorFilter?.let { SourceFilter.Separator(index, it.name) }
            ?: onGroupFilter?.let { group ->
                SourceFilter.Group(index, group.name, group.filters.mapIndexed { childIndex, child -> child.toSourceFilter(childIndex) })
            }
            ?: SourceFilter.Header(index, "")

    private fun GetSourceFiltersQuery.Filter1.toSourceFilter(index: Int): SourceFilter =
        onCheckBoxFilter?.let { SourceFilter.Checkbox(index, it.name, it.checkBoxFilterDefault) }
            ?: onHeaderFilter?.let { SourceFilter.Header(index, it.name) }
            ?: onSelectFilter?.let { SourceFilter.Select(index, it.name, it.values, it.selectFilterDefault) }
            ?: onTriStateFilter?.let { SourceFilter.TriState(index, it.name, it.triStateFilterDefault.toTriStateValue()) }
            ?: onTextFilter?.let { SourceFilter.Text(index, it.name, it.textFilterDefault) }
            ?: onSortFilter?.let { sort ->
                SourceFilter.Sort(
                    index,
                    sort.name,
                    sort.values,
                    sort.sortFilterDefault?.let { SourceFilter.Sort.SelectionChange(it.ascending, it.index) },
                )
            }
            ?: onSeparatorFilter?.let { SourceFilter.Separator(index, it.name) }
            ?: SourceFilter.Header(index, "")

    private fun TriState.toTriStateValue(): TriStateValue = sameNamed<TriStateValue>() ?: TriStateValue.IGNORE

    fun SourceFilter.toFilterChange(): List<FilterChangeInput>? {
        return when (this) {
            is SourceFilter.Checkbox -> if (value != default) {
                listOf(FilterChangeInput(position = position, checkBoxState = value.toOptional()))
            } else {
                null
            }

            is SourceFilter.Header -> null

            is SourceFilter.Select -> if (value != default) {
                listOf(FilterChangeInput(position = position, selectState = value.toOptional()))
            } else {
                null
            }

            is SourceFilter.Separator -> null

            is SourceFilter.Sort -> if (value != default) {
                listOf(
                    FilterChangeInput(
                        position = position,
                        sortState = value?.let { SortSelectionInput(it.ascending, it.index) }.toOptional(),
                    ),
                )
            } else {
                null
            }

            is SourceFilter.Text -> if (value != default) {
                listOf(FilterChangeInput(position = position, textState = value.toOptional()))
            } else {
                null
            }

            is SourceFilter.TriState -> if (value != default) {
                listOf(
                    FilterChangeInput(
                        position = position,
                        triState = value.sameNamed<TriState>().toOptional(),
                    ),
                )
            } else {
                null
            }

            is SourceFilter.Group -> value.mapNotNull {
                FilterChangeInput(
                    position = position,
                    groupChange = it.toFilterChange()
                        ?.firstOrNull()
                        ?.toOptional()
                        ?: return@mapNotNull null,
                )
            }
        }
    }

    override suspend fun getSearchResults(
        sourceId: Long,
        pageNum: Int,
        searchTerm: String?,
        filters: List<SourceFilter>?,
    ): MangaPage {
        val changes = filters?.mapNotNull { it.toFilterChange() }?.flatten()
        val page = apollo.mutate(FetchSearchMangaMutation(sourceId, pageNum, searchTerm.toOptional(), changes.toOptional()))
            .fetchSourceManga.answered(LIST_TITLES)
        return mangaPage(page.mangas.map { it.mangaItemFragment }, page.hasNextPage)
    }

    private fun mangaPage(
        mangas: List<MangaItemFragment>,
        hasNextPage: Boolean,
    ) = MangaPage(mangas.map { it.toManga() }, hasNextPage)

    override suspend fun getSourceSettings(sourceId: Long): List<SourcePreference> =
        apollo.fetch(GetSourcePreferencesQuery(sourceId)).source.preferences.mapIndexedNotNull { index, preference ->
            preference.toSourcePreference(index)
        }

    private fun GetSourcePreferencesQuery.Preference.toSourcePreference(index: Int): SourcePreference? =
        onCheckBoxPreference?.let {
            CheckBoxSourcePreference(
                position = index,
                key = it.key,
                title = it.checkBoxTitle,
                summary = it.summary,
                visible = it.visible,
                enabled = it.enabled,
                currentValue = it.checkBoxCheckBoxCurrentValue,
                default = it.checkBoxDefault,
            )
        } ?: onEditTextPreference?.let {
            EditTextSourcePreference(
                position = index,
                key = it.key,
                title = it.editTextPreferenceTitle,
                summary = it.summary,
                visible = it.visible,
                enabled = it.enabled,
                currentValue = it.editTextPreferenceCurrentValue,
                default = it.editTextPreferenceDefault,
                dialogTitle = it.dialogTitle,
                dialogMessage = it.dialogMessage,
                text = it.text,
            )
        } ?: onSwitchPreference?.let {
            SwitchSourcePreference(
                position = index,
                key = it.key,
                title = it.switchPreferenceTitle,
                summary = it.summary,
                visible = it.visible,
                enabled = it.enabled,
                currentValue = it.switchPreferenceCurrentValue,
                default = it.switchPreferenceDefault,
            )
        } ?: onMultiSelectListPreference?.let {
            MultiSelectListSourcePreference(
                position = index,
                key = it.key,
                title = it.multiSelectListPreferenceTitle,
                summary = it.summary,
                visible = it.visible,
                enabled = it.enabled,
                currentValue = it.multiSelectListPreferenceCurrentValue,
                default = it.multiSelectListPreferenceDefault,
                dialogTitle = it.dialogTitle,
                dialogMessage = it.dialogMessage,
                entries = it.entries,
                entryValues = it.entryValues,
            )
        } ?: onListPreference?.let {
            ListSourcePreference(
                position = index,
                key = it.key,
                title = it.listPreferenceTitle,
                summary = it.summary,
                visible = it.visible,
                enabled = it.enabled,
                currentValue = it.listPreferenceCurrentValue,
                default = it.listPreferenceDefault,
                entries = it.entries,
                entryValues = it.entryValues,
            )
        }

    override suspend fun setSourceSetting(
        sourceId: Long,
        sourcePreference: SourcePreference,
    ) {
        apollo.mutate(
            SetSourceSettingMutation(
                sourceId,
                SourcePreferenceChangeInput(
                    position = sourcePreference.position,
                    checkBoxState = (sourcePreference as? CheckBoxSourcePreference)?.currentValue.toOptional(),
                    switchState = (sourcePreference as? SwitchSourcePreference)?.currentValue.toOptional(),
                    editTextState = (sourcePreference as? EditTextSourcePreference)?.currentValue.toOptional(),
                    multiSelectState = (sourcePreference as? MultiSelectListSourcePreference)?.currentValue.toOptional(),
                    listState = (sourcePreference as? ListSourcePreference)?.currentValue.toOptional(),
                ),
            ),
        ).updateSourcePreference.answered("save the source setting")
    }

    companion object {
        private const val LIST_TITLES = "list the source's titles"

        internal fun SourceFragment.toSource(): Source =
            Source(
                id,
                name,
                lang,
                iconUrl,
                supportsLatest,
                isConfigurable,
                isNsfw,
                displayName,
            )
    }
}
