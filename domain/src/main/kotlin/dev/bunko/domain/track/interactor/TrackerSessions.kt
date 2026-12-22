/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.track.interactor

import dev.bunko.core.di.AppScope
import dev.bunko.domain.track.model.Tracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.tatarka.inject.annotations.Inject

class TrackerSessionExpired(
    val trackerId: Int,
    cause: Throwable,
) : Exception("Tracker $trackerId's login had expired", cause)

@AppScope
@Inject
class TrackerSessions {
    private val _loggedOut = MutableStateFlow(emptySet<Int>())
    val loggedOut: StateFlow<Set<Int>> = _loggedOut.asStateFlow()

    fun loggedOut(trackerId: Int) = _loggedOut.update { it + trackerId }

    fun renewed(trackerId: Int) = _loggedOut.update { it - trackerId }

    fun shown(tracker: Tracker): Tracker =
        if (tracker.id in _loggedOut.value || isDead(tracker)) tracker.copy(isLoggedIn = false, isTokenExpired = false) else tracker

    companion object {
        private val DEAD_LOGIN = listOf(
            "HTTP error 401",
            "Login has expired",
            "Failed to refresh account token",
            "Token is expired, re-logging required",
            "Token refresh failed",
        )

        fun isRejection(error: Throwable): Boolean =
            generateSequence(error) { it.cause }.take(8).any { e -> DEAD_LOGIN.any { e.message?.contains(it) == true } }

        fun isDead(tracker: Tracker): Boolean = tracker.isLoggedIn && tracker.isTokenExpired
    }
}
