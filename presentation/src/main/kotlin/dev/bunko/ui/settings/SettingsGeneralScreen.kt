/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.base.ListScreen
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale
import dev.bunko.core.lang.withIOContext
import dev.bunko.core.util.DateHandler
import dev.bunko.domain.ui.model.StartScreen
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.i18n.MR
import dev.bunko.ui.base.prefs.ChoicePreference
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.ui.viewModel
import dev.bunko.uicore.prefs.PreferenceMutableStateFlow
import dev.bunko.uicore.resources.rememberLabels
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import me.tatarka.inject.annotations.Inject
import kotlin.time.Clock

class SettingsGeneralScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { settingsGeneralViewModel() }
        SettingsGeneralScreenContent(
            startScreen = vm.startScreen,
            startScreenChoices = rememberLabels(vm.startScreenChoices),
            confirmExit = vm.confirmExit,
            language = vm.language,
            languageChoices = rememberLanguageLabels(vm.languages.collectAsStateWithLifecycle().value),
            dateFormat = vm.dateFormat,
            dateFormatChoices = rememberDateLabels(vm.dateFormats, vm::dateSample),
        )
    }
}

@Inject
class SettingsGeneralViewModel(
    private val dateHandler: DateHandler,
    uiPreferences: UiPreferences,
    private val contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    val startScreen = uiPreferences.startScreen().asStateFlow()
    val confirmExit = uiPreferences.confirmExit().asStateFlow()
    val language = uiPreferences.language().asStateFlow()
    val dateFormat = uiPreferences.dateFormat().asStateFlow()

    private val now = Clock.System.now()

    val startScreenChoices: ImmutableMap<StartScreen, StringResource> =
        persistentMapOf(
            StartScreen.Library to MR.strings.location_library,
            StartScreen.History to MR.strings.location_history,
            StartScreen.Schedule to MR.strings.location_schedule,
            StartScreen.Sources to MR.strings.location_sources,
            StartScreen.Extensions to MR.strings.location_extensions,
        )

    val languages: StateFlow<ImmutableList<String>> = flow {
        val langs = withIOContext {
            Json.decodeFromString<JsonObject>(MR.files.languages_json.readText(contextWrapper))["langs"]
                ?.jsonArray
                .orEmpty()
                .map { it.jsonPrimitive.content }
        }
        emit(langs.toImmutableList())
    }.stateIn(scope, SharingStarted.Lazily, persistentListOf())

    val dateFormats: ImmutableList<String> = dateHandler.formatOptions.toImmutableList()

    fun dateSample(format: String): String = dateHandler.getDateFormat(format).invoke(now)
}

@Composable
private fun rememberLanguageLabels(languages: ImmutableList<String>): ImmutableMap<String, String> {
    val configuration = LocalConfiguration.current
    val current = remember(configuration) { Locale.getDefault() }
    val systemDefault = stringResource(MR.strings.language_system_default, current.getDisplayName(current))
    return remember(languages, current, systemDefault) {
        (listOf("" to systemDefault) + languages.map { it to Locale.forLanguageTag(it).getDisplayName(current) })
            .toMap()
            .toImmutableMap()
    }
}

@Composable
private fun rememberDateLabels(
    formats: ImmutableList<String>,
    sample: (String) -> String,
): ImmutableMap<String, String> {
    val systemDefault = stringResource(MR.strings.date_system_default)
    return remember(formats, systemDefault) {
        formats.associateWith { "${it.ifEmpty { systemDefault }} (${sample(it)})" }.toImmutableMap()
    }
}

@Composable
fun SettingsGeneralScreenContent(
    startScreen: PreferenceMutableStateFlow<StartScreen>,
    startScreenChoices: ImmutableMap<StartScreen, String>,
    confirmExit: PreferenceMutableStateFlow<Boolean>,
    language: PreferenceMutableStateFlow<String>,
    languageChoices: ImmutableMap<String, String>,
    dateFormat: PreferenceMutableStateFlow<String>,
    dateFormatChoices: ImmutableMap<String, String>,
) {
    ListScreen(stringResource(MR.strings.settings_general_screen)) {
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_behavior))
        }
        item {
            ChoicePreference(
                preference = startScreen,
                title = stringResource(MR.strings.start_screen),
                choices = startScreenChoices,
            )
        }
        item {
            SwitchPreference(
                preference = confirmExit,
                title = stringResource(MR.strings.confirm_exit),
            )
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_localization))
        }
        item {
            ChoicePreference(
                preference = language,
                title = stringResource(MR.strings.language),
                choices = languageChoices,
            )
        }
        item {
            ChoicePreference(
                preference = dateFormat,
                title = stringResource(MR.strings.date_format),
                choices = dateFormatChoices,
            )
        }
    }
}
