/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.lang

fun String.chop(
    count: Int,
    replacement: String = "…",
): String {
    if (codePointCount(0, length) <= count) return this
    val keep = (count - replacement.codePointCount(0, replacement.length)).coerceAtLeast(0)
    return substring(0, offsetByCodePoints(0, keep)) + replacement
}
