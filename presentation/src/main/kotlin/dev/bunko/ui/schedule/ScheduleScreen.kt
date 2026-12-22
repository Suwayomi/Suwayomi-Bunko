/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.schedule

import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.base.screenEdges
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Badge
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bunko.i18n.MR
import dev.bunko.ui.base.navigation.ActionItem
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.uicore.components.bottomBars
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.migration.MigrationConfigScreen
import dev.bunko.ui.schedule.components.RecentRow
import dev.bunko.ui.schedule.components.ScheduleFilterBar
import dev.bunko.ui.schedule.components.ScheduleRow
import dev.bunko.ui.base.LoadStateContent
import dev.bunko.ui.viewModel
import dev.bunko.uicore.components.SkeletonList
import dev.bunko.uicore.components.EmptyScreen
import dev.bunko.uicore.components.RefreshBox
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.collections.immutable.persistentListOf
import kotlinx.datetime.LocalDate

class ScheduleScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { scheduleViewModel() }
        var tab by rememberSaveable { mutableStateOf(vm.lastTab) }
        val navigator = LocalNavigator.currentOrThrow
        val tabs: @Composable () -> Unit = {
            ScheduleTabs(tab) {
                tab = it
                vm.lastTab = it
            }
        }
        when (tab) {
            ScheduleTab.Upcoming -> FeedTab(vm.upcoming, tabs, MR.strings.schedule_note) { series, _ ->
                ScheduleRow(series, onClick = { navigator push MangaScreen(series.manga.id) })
            }
            ScheduleTab.Recent -> FeedTab(
                vm.recent,
                tabs,
                MR.strings.recent_note,
                migrate = { section ->
                    section.series.map { it.manga.id }
                        .takeIf { section.group == RecentGroup.Quiet }
                        ?.let { ids -> { navigator push MigrationConfigScreen(ids) } }
                },
            ) { series, now ->
                RecentRow(series, now, onClick = { navigator push MangaScreen(series.manga.id) })
            }
        }
    }
}

@Composable
private fun <S : Any, G> FeedTab(
    model: ReleaseFeedModel<S, G>,
    tabs: @Composable () -> Unit,
    note: StringResource,
    migrate: (FeedSection<S, G>) -> (() -> Unit)? = { null },
    row: @Composable (series: S, now: Long) -> Unit,
) where G : Enum<G>, G : FeedGroup {
    val state by model.state.collectAsStateWithLifecycle()
    ScheduleScaffold(tabs, model::refresh) {
        LoadStateContent(state, skeleton = { SkeletonList(coverHeight = 64.dp, lines = 2) }, retry = model::load) { feed ->
            FilteredSections(
                filters = Filters(feed.week, feed.selectedDay, model::selectDay, feed.categories, feed.selectedCategory, model::selectCategory),
                isEmpty = feed.total == 0,
                isFilteredEmpty = feed.sections.isEmpty(),
                isRefreshing = model.isRefreshing.collectAsStateWithLifecycle().value,
                onRefresh = model::refresh,
                note = note,
            ) {
                feed.sections.forEach { section ->
                    val open = section.group in feed.expanded
                    section(section.group.name, section.group.title, section.series.size, open, { model.toggle(section.group) }, migrate(section)) {
                        items(section.series, key = { "${section.group.name}-${model.mangaId(it)}" }, contentType = { "series" }) { series ->
                            row(series, feed.now)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleTabs(
    selected: ScheduleTab,
    onSelect: (ScheduleTab) -> Unit,
) {
    PrimaryTabRow(selectedTabIndex = selected.ordinal) {
        ScheduleTab.entries.forEach { tab ->
            Tab(
                selected = selected == tab,
                onClick = { onSelect(tab) },
                text = { Text(stringResource(tab.title)) },
            )
        }
    }
}

@Composable
private fun ScheduleScaffold(
    tabs: @Composable () -> Unit,
    onRefresh: () -> Unit,
    content: @Composable () -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier.windowInsetsPadding(
            WindowInsets.screenEdges,
        ),
        topBar = {
            Column {
                val refresh = stringResource(MR.strings.action_refresh)
                Toolbar(
                    stringResource(MR.strings.location_schedule),
                    actions = { remember(refresh, onRefresh) { persistentListOf(ActionItem(refresh, Icons.Rounded.Refresh, doAction = onRefresh)) } },
                )
                tabs()
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) { content() }
    }
}

private class Filters(
    val week: List<WeekDay>,
    val selectedDay: LocalDate?,
    val onSelectDay: (LocalDate) -> Unit,
    val categories: List<CategoryChip>,
    val selectedCategory: Long?,
    val onSelectCategory: (Long?) -> Unit,
)

@Composable
private fun FilteredSections(
    filters: Filters,
    isEmpty: Boolean,
    isFilteredEmpty: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    note: StringResource,
    sections: LazyListScope.() -> Unit,
) {
    if (isEmpty) {
        EmptyScreen(stringResource(MR.strings.schedule_empty))
        return
    }
    Column {
        ScheduleFilterBar(
            week = filters.week,
            selectedDay = filters.selectedDay,
            onSelectDay = filters.onSelectDay,
            categories = filters.categories,
            selectedCategory = filters.selectedCategory,
            onSelectCategory = filters.onSelectCategory,
        )
        HorizontalDivider()
        RefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh) {
            if (isFilteredEmpty) {
                EmptyScreen(stringResource(MR.strings.schedule_filtered_empty))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = WindowInsets.bottomBars.asPaddingValues(),
                ) {
                    sections()
                    item(key = "note") {
                        Text(
                            text = stringResource(note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.section(
    key: String,
    title: StringResource,
    count: Int,
    open: Boolean,
    onToggle: () -> Unit,
    onMigrate: (() -> Unit)? = null,
    rows: LazyListScope.() -> Unit,
) {
    stickyHeader(key = key) {
        SectionHeader(stringResource(title), count, open, onToggle, onMigrate)
    }
    if (open) rows()
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    open: Boolean,
    onToggle: () -> Unit,
    onMigrate: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onToggle)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (onMigrate != null) {
            TextButton(onClick = onMigrate, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(MR.strings.action_migrate), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
        Badge(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) { Text(count.toString()) }
        Icon(
            imageVector = if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

