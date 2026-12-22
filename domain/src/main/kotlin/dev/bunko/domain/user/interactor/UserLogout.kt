/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.user.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.user.service.UserPreferences
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class UserLogout(
    private val userPreferences: UserPreferences,
) {
    fun await(): Result<Unit> =
        log.logged({ "Failed to logout user" }) {
            userPreferences.uiRefreshToken().set("")
            userPreferences.uiAccessToken().set("")
            userPreferences.simpleSession().set("")
            userPreferences.simpleUsername().set("")
            userPreferences.simplePassword().set("")
        }

    companion object {
        private val log = logging()
    }
}
