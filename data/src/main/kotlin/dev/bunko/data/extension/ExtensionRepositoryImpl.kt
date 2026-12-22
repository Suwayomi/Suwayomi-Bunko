/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.extension

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.util.answered
import dev.bunko.data.util.mutate
import dev.bunko.data.graphql.FetchExtensionsMutation
import dev.bunko.data.graphql.InstallExtensionMutation
import dev.bunko.data.graphql.InstallExternalExtensionMutation
import dev.bunko.data.graphql.UninstallExtensionMutation
import dev.bunko.data.graphql.UpdateExtensionMutation
import dev.bunko.data.graphql.fragment.ExtensionFragment
import dev.bunko.data.server.LongCall
import dev.bunko.domain.extension.model.Extension
import dev.bunko.domain.extension.service.ExtensionRepository
import com.apollographql.apollo.api.DefaultUpload
import okio.Source

class ExtensionRepositoryImpl(
    private val apollo: ApolloAppClient,
) : ExtensionRepository {
    override suspend fun getExtensionList(): List<Extension> =
        apollo.mutate(FetchExtensionsMutation())
            .fetchExtensions.answered("list the extensions")
            .extensions.map { it.extensionFragment.toExtension() }

    override suspend fun installExtension(
        source: Source,
        fileName: String,
    ) {
        val upload = DefaultUpload.Builder()
            .content { sink -> source.use(sink::writeAll) }
            .fileName(fileName)
            .contentType("application/octet-stream")
            .build()
        apollo.mutate(InstallExternalExtensionMutation(upload), LongCall).installExternalExtension.answered("install the extension")
    }

    override suspend fun installExtension(pkgName: String) {
        apollo.mutate(InstallExtensionMutation(pkgName))
    }

    override suspend fun updateExtension(pkgName: String) {
        apollo.mutate(UpdateExtensionMutation(pkgName))
    }

    override suspend fun uninstallExtension(pkgName: String) {
        apollo.mutate(UninstallExtensionMutation(pkgName))
    }

    companion object {
        internal fun ExtensionFragment.toExtension(): Extension =
            Extension(
                name = name,
                pkgName = pkgName,
                versionName = versionName,
                versionCode = versionCode,
                lang = lang,
                iconUrl = iconUrl,
                installed = isInstalled,
                hasUpdate = hasUpdate,
                obsolete = isObsolete,
                isNsfw = isNsfw,
            )
    }
}
