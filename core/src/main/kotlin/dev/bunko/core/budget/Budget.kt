/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.budget

import dev.bunko.core.axiom.MAX_TEXTURE_SIDE

private const val ENCODED_BITS_PER_PIXEL = 2L

const val BUDGET = MAX_TEXTURE_SIDE * MAX_TEXTURE_SIDE * ENCODED_BITS_PER_PIXEL / Byte.SIZE_BITS

const val MAX_PAGE_BYTES = BUDGET * 4

const val MAX_BACKUP_BYTES = BUDGET * 16

const val MAX_IMAGE_BYTES = BUDGET * 2

const val APOLLO_MEMORY_CACHE_BYTES = BUDGET / 2
