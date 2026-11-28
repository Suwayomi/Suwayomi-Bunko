/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import dev.bunko.ui.main.components.bottomNav
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.migration.MigrationConfigScreen
import dev.bunko.ui.schedule.components.RecentRow
import dev.bunko.ui.schedule.components.ScheduleFilterBar
import dev.bunko.ui.schedule.components.ScheduleRow
import dev.bunko.ui.viewModel
import dev.bunko.uicore.components.EmptyScreen
import dev.bunko.uicore.components.ErrorScreen
import dev.bunko.uicore.components.LoadingScreen
import dev.bunko.uicore.components.RefreshBox
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.collections.immutable.persistentListOf
import kotlinx.datetime.LocalDate

class ScheduleScreen : Screen {
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        var tab by rememberSaveable { mutableIntStateOf(lastTab) }
        val tabs: @Composable () -> Unit = {
            ScheduleTabs(tab) {
                tab = it
                lastTab = it
            }
        }
        when (tab) {
            TAB_UPCOMING -> UpcomingTab(tabs)
            else -> RecentTab(tabs)
        }
    }

    @Composable
    private fun UpcomingTab(tabs: @Composable () -> Unit) {
        val vm = viewModel { scheduleViewModel() }
        val state by vm.state.collectAsState()
        val navigator = LocalNavigator.currentOrThrow
        ScheduleScaffold(tabs, vm::refresh) {
            when (val s = state) {
                ScheduleViewModel.State.Loading -> LoadingScreen()
                is ScheduleViewModel.State.Failed -> ErrorScreen(s.message, retry = vm::refresh)
                is ScheduleViewModel.State.Loaded -> FilteredSections(
                    filters = Filters(s.week, s.selectedDay, vm::selectDay, s.categories, s.selectedCategory, vm::selectCategory),
                    isEmpty = s.categories.isEmpty() && s.sections.isEmpty(),
                    isFilteredEmpty = s.sections.isEmpty(),
                    isRefreshing = vm.isRefreshing.collectAsState().value,
                    onRefresh = vm::refresh,
                    note = MR.strings.schedule_note,
                ) {
                    s.sections.forEach { section ->
                        val open = section.group in s.expanded
                        section(section.group.name, section.group.title, section.series.size, open, { vm.toggle(section.group) }) {
                            items(section.series, key = { "${section.group.name}-${it.manga.id}" }, contentType = { "series" }) { series ->
                                ScheduleRow(series, onClick = { navigator push MangaScreen(series.manga.id) })
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun RecentTab(tabs: @Composable () -> Unit) {
        val vm = viewModel { recentViewModel() }
        val state by vm.state.collectAsState()
        val navigator = LocalNavigator.currentOrThrow
        ScheduleScaffold(tabs, vm::refresh) {
            when (val s = state) {
                RecentViewModel.State.Loading -> LoadingScreen()
                is RecentViewModel.State.Failed -> ErrorScreen(s.message, retry = vm::refresh)
                is RecentViewModel.State.Loaded -> FilteredSections(
                    filters = Filters(s.week, s.selectedDay, vm::selectDay, s.categories, s.selectedCategory, vm::selectCategory),
                    isEmpty = s.categories.isEmpty() && s.sections.isEmpty(),
                    isFilteredEmpty = s.sections.isEmpty(),
                    isRefreshing = vm.isRefreshing.collectAsState().value,
                    onRefresh = vm::refresh,
                    note = MR.strings.recent_note,
                ) {
                    s.sections.forEach { section ->
                        val open = section.group in s.expanded
                        val migrate = section.series.map { it.manga.id }
                            .takeIf { section.group == RecentGroup.Quiet }
                            ?.let { ids -> { navigator push MigrationConfigScreen(ids) } }
                        section(section.group.name, section.group.title, section.series.size, open, { vm.toggle(section.group) }, migrate) {
                            items(section.series, key = { "${section.group.name}-${it.manga.id}" }, contentType = { "series" }) { series ->
                                RecentRow(series, s.now, onClick = { navigator push MangaScreen(series.manga.id) })
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val TAB_UPCOMING = 0
        var lastTab = TAB_UPCOMING
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleTabs(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    PrimaryTabRow(selectedTabIndex = selected) {
        listOf(MR.strings.schedule_tab_upcoming, MR.strings.schedule_tab_recent).forEachIndexed { index, title ->
            Tab(
                selected = selected == index,
                onClick = { onSelect(index) },
                text = { Text(stringResource(title)) },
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
            WindowInsets.statusBars.add(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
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
                    contentPadding = WindowInsets.bottomNav.add(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).asPaddingValues(),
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

