/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources

import dev.bunko.ui.base.screenEdges
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import dev.bunko.i18n.MR
import dev.bunko.ui.base.file.rememberNamedFileChooser
import dev.bunko.ui.base.navigation.ActionItem
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.extensions.components.ExtensionsScreenContent
import dev.bunko.ui.extensions.components.LanguageDialog
import dev.bunko.ui.sources.browse.SourceScreen
import dev.bunko.ui.migration.MigrationMangaScreen
import dev.bunko.ui.migration.MigrationSourcesContent
import dev.bunko.ui.sources.globalsearch.GlobalSearchScreen
import dev.bunko.ui.sources.home.components.SourceHomeScreenContent
import dev.bunko.ui.stateViewModel
import dev.bunko.ui.viewModel
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import dev.bunko.ui.base.dialog.rememberDialogState

enum class BrowseTab(
    val title: StringResource,
) {
    Sources(MR.strings.location_sources),
    Extensions(MR.strings.location_extensions),
    Migrate(MR.strings.action_migrate),
}

class BrowseScreen(
    private val initialTab: Int = BrowseTab.Sources.ordinal,
) : BaseScreen() {
    constructor(tab: BrowseTab) : this(tab.ordinal)

    @Composable
    override fun Content() {
        val sourcesVm = stateViewModel { sourceHomeViewModel(it) }
        val extensionsVm = viewModel { extensionsViewModel() }
        val migrationVm = viewModel { migrationLibraryViewModel() }
        val navigator = LocalNavigator.currentOrThrow
        val extensionsState by extensionsVm.state.collectAsStateWithLifecycle()

        val sourcesLanguageDialog = rememberDialogState()
        val extensionsLanguageDialog = rememberDialogState()
        val chooser = rememberNamedFileChooser(extensionsVm::install)

        val tabs = BrowseTab.entries
        val pagerState = rememberPagerState(initialTab.coerceIn(tabs.indices)) { tabs.size }
        val scope = rememberCoroutineScope()
        val currentTab = tabs[pagerState.currentPage]

        Scaffold(
            contentWindowInsets = WindowInsets(0),
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.screenEdges,
            ),
            topBar = {
                Column {
                    key(currentTab) {
                        when (currentTab) {
                            BrowseTab.Sources -> {
                                val query = sourcesVm.query.collectAsStateWithLifecycle().value
                                Toolbar(
                                    stringResource(MR.strings.location_browse),
                                    closable = false,
                                    searchText = query,
                                    search = sourcesVm::setQuery,
                                    searchSubmit = {
                                        if (query.isNotBlank()) navigator push GlobalSearchScreen(query)
                                    },
                                    actions = {
                                        persistentListOf(
                                            ActionItem(
                                                stringResource(MR.strings.enabled_languages),
                                                Icons.Rounded.Translate,
                                                doAction = sourcesLanguageDialog::show,
                                            ),
                                        )
                                    },
                                )
                            }

                            BrowseTab.Extensions -> Toolbar(
                                stringResource(MR.strings.location_browse),
                                closable = false,
                                searchText = extensionsState.searchQuery,
                                search = extensionsVm::setQuery,
                                actions = {
                                    persistentListOf(
                                        ActionItem(
                                            stringResource(MR.strings.enabled_languages),
                                            Icons.Rounded.Translate,
                                            doAction = extensionsLanguageDialog::show,
                                        ),
                                        ActionItem(
                                            stringResource(MR.strings.action_install),
                                            Icons.Rounded.Add,
                                            doAction = { chooser.launch("apk", "jar") },
                                        ),
                                    )
                                },
                            )

                            BrowseTab.Migrate -> Toolbar(stringResource(MR.strings.location_browse), closable = false)
                        }
                    }
                    PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                        tabs.forEach { tab ->
                            Tab(
                                selected = tab == currentTab,
                                onClick = { scope.launch { pagerState.animateScrollToPage(tab.ordinal) } },
                                text = { Text(stringResource(tab.title)) },
                            )
                        }
                    }
                    HorizontalDivider()
                }
            },
        ) { padding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().padding(padding),
                beyondViewportPageCount = 1,
            ) { page ->
                when (tabs[page]) {
                    BrowseTab.Sources -> SourceHomeScreenContent(
                        onSourceClick = { navigator push SourceScreen(it) },
                        onLatestClick = { navigator push SourceScreen(it, startLatest = true) },
                        onTogglePinned = sourcesVm::togglePinned,
                        isLoading = sourcesVm.isLoading.collectAsStateWithLifecycle().value,
                        sources = sourcesVm.sources.collectAsStateWithLifecycle().value,
                    )

                    BrowseTab.Migrate -> MigrationSourcesContent(
                        state = migrationVm.state.collectAsStateWithLifecycle().value,
                        start = migrationVm::start,
                        retry = { migrationVm.load() },
                        onSourceClick = { navigator push MigrationMangaScreen(it.sourceId, it.source?.name) },
                    )

                    BrowseTab.Extensions -> ExtensionsScreenContent(
                        extensions = extensionsVm.extensions.collectAsStateWithLifecycle().value,
                        isLoading = extensionsVm.isLoading.collectAsStateWithLifecycle().value,
                        installExtension = extensionsVm::install,
                        updateExtension = extensionsVm::update,
                        uninstallExtension = extensionsVm::uninstall,
                    )
                }
            }
        }

        LanguageDialog(
            sourcesLanguageDialog,
            sourcesVm.languages.collectAsStateWithLifecycle().value,
            sourcesVm.sourceLanguages.collectAsStateWithLifecycle().value,
            sourcesVm::setEnabledLanguages,
        )
        LanguageDialog(
            extensionsLanguageDialog,
            extensionsVm.enabledLangs.collectAsStateWithLifecycle().value,
            extensionsVm.availableLangs.collectAsStateWithLifecycle().value,
            extensionsVm::setEnabledLanguages,
        )
    }
}
