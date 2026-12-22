/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import kotlin.enums.enumEntries

internal const val UNKNOWN_ENUM_VALUE = "UNKNOWN__"

internal inline fun <reified T : Enum<T>> Enum<*>.sameNamed(): T? =
    if (name == UNKNOWN_ENUM_VALUE) null else enumEntries<T>().firstOrNull { it.name == name }
