/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.axiom

import kotlin.time.Duration.Companion.seconds

const val SUWAYOMI_PORT = 4567

val SUWAYOMI_PORTS = 1..65535

val SUWAYOMI_SOURCES_IN_PARALLEL = 1..20

const val SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS = 6.0

const val DISCORD_ACTIVITY_UPDATES = 5

val DISCORD_ACTIVITY_WINDOW = 20.seconds

const val MAX_TEXTURE_SIDE = 8192L
