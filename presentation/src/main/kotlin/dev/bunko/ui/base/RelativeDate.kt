/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.os.ConfigurationCompat
import dev.bunko.i18n.MR
import dev.bunko.uicore.resources.stringResource
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import java.text.SimpleDateFormat
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

fun today(): LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

fun localDateOf(epochMillis: Long): LocalDate =
    Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault()).date

val LocalDateFormat = staticCompositionLocalOf { "" }

@Composable
fun relativeDate(date: LocalDate): String {
    val today = today()
    return when (today.daysUntil(date)) {
        0 -> stringResource(MR.strings.updates_today)
        -1 -> stringResource(MR.strings.updates_yesterday)
        1 -> stringResource(MR.strings.date_tomorrow)
        else -> {
            val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
            val pattern = LocalDateFormat.current
            if (pattern.isNotEmpty()) {
                val format = remember(locale, pattern) { DateTimeFormatter.ofPattern(pattern, locale) }
                return format.format(date.toJavaLocalDate())
            }
            val skeleton = if (date.year != today.year) "EEEMMMdyyyy" else "EEEMMMd"
            val format = remember(locale, skeleton) {
                SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            }
            format.format(Date(date.atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()))
        }
    }
}
