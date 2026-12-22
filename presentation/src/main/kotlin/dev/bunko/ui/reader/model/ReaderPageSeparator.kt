/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader.model

data class ReaderPageSeparator(
    val previousChapter: ReaderChapter?,
    val nextChapter: ReaderChapter?,
) : ReaderItem() {
    val key: String = "separator:${previousChapter?.chapter?.id}:${nextChapter?.chapter?.id}"
}
