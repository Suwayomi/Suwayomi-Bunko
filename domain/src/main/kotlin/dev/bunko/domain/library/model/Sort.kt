/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.library.model

import kotlinx.serialization.Serializable

@Serializable
enum class Sort {
    ALPHABETICAL,

    UNREAD,

    DATE_ADDED,

    LAST_READ,

    LATEST_CHAPTER,

    LATEST_FETCHED,

    LAST_UPDATE_CHECK,

    TOTAL_CHAPTERS,

    DOWNLOADED,
}
