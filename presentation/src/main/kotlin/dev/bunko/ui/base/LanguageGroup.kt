/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import dev.bunko.i18n.MR
import dev.bunko.uicore.resources.stringResource
import java.util.Locale

@Immutable
sealed interface LanguageGroup {
    val key: String

    data object All : LanguageGroup {
        override val key = "all"
    }

    data object Other : LanguageGroup {
        override val key = "other"
    }

    data class Language(
        val code: String,
    ) : LanguageGroup {
        override val key = "lang-$code"
    }

    companion object {
        fun of(lang: String): LanguageGroup =
            when (lang) {
                ALL -> All
                OTHER -> Other
                else -> Language(lang)
            }

        const val ALL = "all"
        const val OTHER = "other"
    }
}

fun languageName(code: String): String = Locale.forLanguageTag(code).displayName

fun <T> List<T>.groupedByLanguage(language: (T) -> String): List<Pair<LanguageGroup, List<T>>> =
    groupBy { LanguageGroup.of(language(it)) }
        .toList()
        .sortedWith(
            compareBy<Pair<LanguageGroup, List<T>>> { (group) ->
                when (group) {
                    LanguageGroup.All -> 1
                    is LanguageGroup.Language -> 2
                    LanguageGroup.Other -> 3
                }
            }.thenBy(String.CASE_INSENSITIVE_ORDER) { (group) -> (group as? LanguageGroup.Language)?.code?.let(::languageName).orEmpty() },
        )

@Composable
fun LanguageGroup.label(): String =
    when (this) {
        LanguageGroup.All -> stringResource(MR.strings.all)
        LanguageGroup.Other -> stringResource(MR.strings.other)
        is LanguageGroup.Language -> remember(code) { languageName(code) }
    }
