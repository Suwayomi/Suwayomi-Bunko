package dev.bunko.data.source

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.graphql.FetchLatestMangaMutation
import dev.bunko.data.graphql.FetchPopularMangaMutation
import dev.bunko.data.graphql.FetchSearchMangaMutation
import dev.bunko.data.graphql.GetSourceFiltersQuery
import dev.bunko.data.graphql.GetSourceListQuery
import dev.bunko.data.graphql.GetSourcePreferencesQuery
import dev.bunko.data.graphql.GetSourceQuery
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
import com.apollographql.apollo.ApolloClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SourceRepositoryImpl(
    private val apolloAppClient: ApolloAppClient,
) : SourceRepository {
    val apolloClient: ApolloClient
        get() = apolloAppClient.value

    override fun getSourceList(): Flow<List<Source>> =
        apolloClient.query(
            GetSourceListQuery(),
        )
            .toFlow()
            .map {
                val data = it.dataAssertNoErrors
                data.sources.nodes.map { it.sourceFragment.toSource() }
            }

    override fun getSourceInfo(sourceId: Long): Flow<Source> =
        apolloClient.query(
            GetSourceQuery(sourceId),
        )
            .toFlow()
            .map {
                val data = it.dataAssertNoErrors
                data.source.sourceFragment.toSource()
            }

    override fun getPopularManga(
        sourceId: Long,
        pageNum: Int,
    ): Flow<MangaPage> =
        apolloClient.mutation(
            FetchPopularMangaMutation(sourceId, pageNum),
        )
            .toFlow()
            .map {
                val data = it.dataAssertNoErrors
                MangaPage(
                    data.fetchSourceManga!!.mangas.map { it.mangaFragment.toManga() },
                    data.fetchSourceManga.hasNextPage,
                )
            }

    override fun getLatestManga(
        sourceId: Long,
        pageNum: Int,
    ): Flow<MangaPage> =
        apolloClient.mutation(
            FetchLatestMangaMutation(sourceId, pageNum),
        )
            .toFlow()
            .map {
                val data = it.dataAssertNoErrors
                MangaPage(
                    data.fetchSourceManga!!.mangas.map { it.mangaFragment.toManga() },
                    data.fetchSourceManga.hasNextPage,
                )
            }

    override fun getFilterList(sourceId: Long): Flow<List<SourceFilter>> =
        apolloClient.query(
            GetSourceFiltersQuery(sourceId),
        )
            .toFlow()
            .map { response ->
                response.dataAssertNoErrors.source.filters.mapIndexed { index, filter -> filter.toSourceFilter(index) }
            }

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

    private fun TriState.toTriStateValue(): TriStateValue =
        when (this) {
            TriState.IGNORE -> TriStateValue.IGNORE
            TriState.INCLUDE -> TriStateValue.INCLUDE
            TriState.EXCLUDE -> TriStateValue.EXCLUDE
            TriState.UNKNOWN__ -> TriStateValue.IGNORE
        }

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
                        triState = when (value) {
                            TriStateValue.IGNORE -> TriState.IGNORE
                            TriStateValue.INCLUDE -> TriState.INCLUDE
                            TriStateValue.EXCLUDE -> TriState.EXCLUDE
                        }.toOptional(),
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

    override fun getSearchResults(
        sourceId: Long,
        pageNum: Int,
        searchTerm: String?,
        filters: List<SourceFilter>?,
    ): Flow<MangaPage> =
        apolloClient.mutation(
            FetchSearchMangaMutation(
                sourceId,
                pageNum,
                searchTerm.toOptional(),
                filters?.mapNotNull {
                    it.toFilterChange()
                }?.flatten().toOptional(),
            ),
        )
            .toFlow()
            .map {
                val data = it.dataAssertNoErrors
                MangaPage(
                    data.fetchSourceManga!!.mangas.map { it.mangaFragment.toManga() },
                    data.fetchSourceManga.hasNextPage,
                )
            }

    override fun getSourceSettings(sourceId: Long): Flow<List<SourcePreference>> =
        apolloClient.query(
            GetSourcePreferencesQuery(sourceId),
        )
            .toFlow()
            .map {
                val data = it.dataAssertNoErrors
                data.source.preferences.mapIndexedNotNull { index, preference ->
                    when (preference.__typename) {
                        "CheckBoxPreference" -> preference.onCheckBoxPreference!!.let {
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
                        }

                        "EditTextPreference" -> preference.onEditTextPreference!!.let {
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
                        }

                        "SwitchPreference" -> preference.onSwitchPreference!!.let {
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
                        }

                        "MultiSelectListPreference" -> preference.onMultiSelectListPreference!!.let {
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
                        }

                        "ListPreference" -> preference.onListPreference!!.let {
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

                        else -> null
                    }
                }
            }

    override fun setSourceSetting(
        sourceId: Long,
        sourcePreference: SourcePreference,
    ): Flow<Unit> =
        apolloClient.mutation(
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
        )
            .toFlow()
            .map {
                it.dataAssertNoErrors.updateSourcePreference!!.clientMutationId
            }

    companion object {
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
