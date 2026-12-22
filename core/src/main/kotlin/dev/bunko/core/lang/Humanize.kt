/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.lang

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private val SI_UNITS = listOf("B", "kB", "MB", "GB", "TB", "PB", "EB")

fun Long.bytesIntoHumanReadable(locale: Locale = Locale.getDefault()): String {
    val sign = if (this < 0) "-" else ""
    var value = abs(toDouble())
    var unit = 0
    while (unit < SI_UNITS.lastIndex && rounded(value) >= 1000) {
        value /= 1000
        unit++
    }
    val number = when {
        unit == 0 -> value.roundToLong().toString()
        value < 9.95 -> String.format(locale, "%.1f", value)
        else -> value.roundToLong().toString()
    }
    return "$sign$number ${SI_UNITS[unit]}"
}

private fun rounded(value: Double): Double = if (value < 9.95) value else value.roundToLong().toDouble()
