/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.user.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.user.service.UserPreferences
import dev.bunko.domain.user.service.UserRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class UserLoginSimple(
    private val userRepository: UserRepository,
    private val userPreferences: UserPreferences,
) {
    suspend fun await(
        username: String,
        password: String,
    ): Result<String> =
        log.logged({ "Failed to login with user $username" }) {
            userRepository.loginSimple(username, password).also {
                userPreferences.simpleSession().set(it)
                userPreferences.simpleUsername().set(username)
                userPreferences.simplePassword().set(password)
            }
        }

    companion object {
        private val log = logging()
    }
}
