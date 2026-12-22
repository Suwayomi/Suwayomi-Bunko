/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.cadence

import dev.bunko.core.axiom.DISCORD_ACTIVITY_UPDATES
import dev.bunko.core.axiom.DISCORD_ACTIVITY_WINDOW
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

val HTTP_RETRY = Backoff(first = 2.seconds, cap = 4.seconds, spread = 8)

val GRAPHQL_RETRY = Backoff(first = 500.milliseconds, cap = 1.seconds)

val RECONNECT = Backoff(first = 1.seconds, cap = 20.seconds, spread = 5)

val DISCORD_RECONNECT = Backoff(first = 5.seconds, cap = 5.minutes, spread = 4)

val ANILIST_COVER_RETRY = 10.minutes

val DISCORD_SEND_GAP = DISCORD_ACTIVITY_WINDOW / DISCORD_ACTIVITY_UPDATES

val CONNECT_TIMEOUT = 10.seconds

val SERVER_PING = 15.seconds

val BACKGROUND_GRACE = 30.seconds

val REPLACED_CLIENT_GRACE = 30.seconds
