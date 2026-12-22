/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category.model


data class Category(
    val id: Long,
    val order: Int,
    val name: String,
    val default: Boolean,
    val size: Int = 0,
) {
    companion object {
        const val DEFAULT_ID = 0L
    }
}
