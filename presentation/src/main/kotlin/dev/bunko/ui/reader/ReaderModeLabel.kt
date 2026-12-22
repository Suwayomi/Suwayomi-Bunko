/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.icerock.moko.resources.desc.Resource
import dev.icerock.moko.resources.desc.StringDesc
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableMap
import dev.bunko.domain.reader.model.DefaultReaderMode
import dev.bunko.i18n.MR
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource

internal fun readerModeResource(mode: String): StringResource? =
    when (DefaultReaderMode.of(mode)) {
        DefaultReaderMode.RTL -> MR.strings.reader_mode_rtl
        DefaultReaderMode.LTR -> MR.strings.reader_mode_ltr
        DefaultReaderMode.Vertical -> MR.strings.reader_mode_vertical
        DefaultReaderMode.ContinuesVertical -> MR.strings.reader_mode_continuous_vertical
        DefaultReaderMode.LongStrip -> MR.strings.reader_mode_long_strip
        null -> null
    }

@Composable
fun readerModeLabel(mode: String): String = readerModeResource(mode)?.let { stringResource(it) } ?: mode

@Composable
fun rememberReaderModeLabels(modes: ImmutableList<String>): ImmutableMap<String, String> {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(modes, context, configuration) {
        modes.associateWith { mode -> readerModeResource(mode)?.let { StringDesc.Resource(it).toString(context) } ?: mode }
            .toImmutableMap()
    }
}
