/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.service

data class CachedAccent(
    val coverHash: Int,
    val argb: Int?,
)

interface CoverAccentStore {
    fun load(): Map<Long, CachedAccent>

    fun save(accents: Map<Long, CachedAccent>)
}
