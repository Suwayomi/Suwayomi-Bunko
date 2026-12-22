/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.extension.service

import dev.bunko.domain.extension.model.Extension
import okio.Source

interface ExtensionRepository {
    suspend fun getExtensionList(): List<Extension>

    suspend fun installExtension(
        source: Source,
        fileName: String,
    )

    suspend fun installExtension(pkgName: String)

    suspend fun updateExtension(pkgName: String)

    suspend fun uninstallExtension(pkgName: String)
}
