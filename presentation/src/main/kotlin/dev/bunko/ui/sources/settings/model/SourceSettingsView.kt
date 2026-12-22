/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.settings.model

import dev.bunko.domain.source.model.sourcepreference.CheckBoxSourcePreference
import dev.bunko.domain.source.model.sourcepreference.EditTextSourcePreference
import dev.bunko.domain.source.model.sourcepreference.ListSourcePreference
import dev.bunko.domain.source.model.sourcepreference.MultiSelectListSourcePreference
import dev.bunko.domain.source.model.sourcepreference.SourcePreference
import dev.bunko.domain.source.model.sourcepreference.SwitchSourcePreference
import dev.bunko.ui.sources.settings.model.SourceSettingsView.CheckBox
import dev.bunko.ui.sources.settings.model.SourceSettingsView.EditText
import dev.bunko.ui.sources.settings.model.SourceSettingsView.List
import dev.bunko.ui.sources.settings.model.SourceSettingsView.MultiSelect
import dev.bunko.ui.sources.settings.model.SourceSettingsView.Switch
import dev.bunko.ui.util.lang.stringFormat
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class SourceSettingsView<T : SourcePreference, R : Any?>(
    initial: R,
) {
    abstract val index: Int
    abstract val props: T

    val title: String? get() = props.title
    val subtitle: String? get() = props.summary

    private val _state = MutableStateFlow(initial)
    val state: StateFlow<R> = _state.asStateFlow()

    fun updateState(value: R) {
        _state.value = value
    }

    abstract fun changedProps(): T

    open val summary: String?
        get() = subtitle?.let { withFormat(it, state.value) }

    data class CheckBox internal constructor(
        override val index: Int,
        override val props: CheckBoxSourcePreference,
    ) : SourceSettingsView<CheckBoxSourcePreference, Boolean>(props.currentValue ?: props.default) {
        override fun changedProps() = props.copy(currentValue = state.value)
    }

    data class Switch internal constructor(
        override val index: Int,
        override val props: SwitchSourcePreference,
    ) : SourceSettingsView<SwitchSourcePreference, Boolean>(props.currentValue ?: props.default) {
        override fun changedProps() = props.copy(currentValue = state.value)
    }

    data class List internal constructor(
        override val index: Int,
        override val props: ListSourcePreference,
    ) : SourceSettingsView<ListSourcePreference, String>(props.currentValue ?: props.default ?: "0") {
        override fun changedProps() = props.copy(currentValue = state.value)

        override val summary: String?
            get() = subtitle?.let { withFormat(it, entryLabel(props.entries, props.entryValues, state.value)) }

        fun getOptions() =
            props.entryValues.mapIndexed { index, s ->
                s to props.entries[index]
            }.toImmutableList()
    }

    data class MultiSelect internal constructor(
        override val index: Int,
        override val props: MultiSelectListSourcePreference,
    ) : SourceSettingsView<MultiSelectListSourcePreference, ImmutableList<String>?>(
            (props.currentValue ?: props.default)?.toImmutableList(),
        ) {
        override fun changedProps() = props.copy(currentValue = state.value)

        fun getOptions() =
            props.entryValues.mapIndexed { index, s ->
                s to props.entries[index]
            }.toImmutableList()
    }

    data class EditText internal constructor(
        override val index: Int,
        override val props: EditTextSourcePreference,
    ) : SourceSettingsView<EditTextSourcePreference, String>(props.currentValue ?: props.default.orEmpty()) {
        val dialogTitle: String? get() = props.dialogTitle
        val dialogMessage: String? get() = props.dialogMessage

        override fun changedProps() = props.copy(currentValue = state.value)
    }
}

internal fun entryLabel(
    entries: kotlin.collections.List<String>,
    entryValues: kotlin.collections.List<String>,
    value: String,
): String = entries.getOrNull(entryValues.indexOf(value)) ?: value

private fun withFormat(
    text: String,
    value: Any?,
): String = stringFormat(text, value)

fun SourceSettingsView(
    index: Int,
    preference: SourcePreference,
): SourceSettingsView<*, *> =
    when (preference) {
        is CheckBoxSourcePreference -> CheckBox(index, preference)
        is SwitchSourcePreference -> Switch(index, preference)
        is EditTextSourcePreference -> EditText(index, preference)
        is ListSourcePreference -> List(index, preference)
        is MultiSelectListSourcePreference -> MultiSelect(index, preference)
    }
