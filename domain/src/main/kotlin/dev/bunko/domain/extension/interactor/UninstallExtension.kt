/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.extension.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.extension.model.Extension
import dev.bunko.domain.extension.service.ExtensionRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class UninstallExtension(
    private val extensionRepository: ExtensionRepository,
) {
    suspend fun await(extension: Extension): Result<Unit> =
        log.logged({ "Failed to uninstall extension ${extension.pkgName}" }) { extensionRepository.uninstallExtension(extension.pkgName) }

    companion object {
        private val log = logging()
    }
}
