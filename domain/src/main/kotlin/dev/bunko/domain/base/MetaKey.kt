/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.base

enum class MetaKey(
    val key: String,
) {
    ReaderMode("@@bunkoReaderMode"),
    Orientation("@@bunkoOrientation"),
    ChapterOptions("@@bunkoChapterOptions"),
    PageOffset("@@bunkoPageOffset"),
    HistoryHiddenAt("@@bunkoHistoryHiddenAt"),
    HistoryClearedAt("@@bunkoHistoryClearedAt"),
}

@JvmInline
value class MetaValues(
    private val values: Map<String, String>,
) {
    operator fun get(key: MetaKey): String? = values[key.key]

    companion object {
        fun <T> of(
            entries: List<T>,
            entry: (T) -> Pair<String, String>,
        ) = MetaValues(entries.associate(entry))
    }
}
