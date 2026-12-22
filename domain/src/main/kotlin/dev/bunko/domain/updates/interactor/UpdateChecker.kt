/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.updates.interactor

import dev.bunko.domain.BuildConfig
import dev.bunko.domain.server.ExternalHttp
import dev.bunko.domain.updates.model.GithubRelease
import dev.bunko.domain.updates.service.UpdatePreferences
import com.diamondedge.logging.logging
import dev.bunko.domain.base.logged
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import me.tatarka.inject.annotations.Inject

@Inject
class UpdateChecker(
    private val updatePreferences: UpdatePreferences,
    private val http: ExternalHttp,
    private val json: Json,
) {
    suspend fun await(manualFetch: Boolean): Result<Update?> =
        log.logged({ "Failed to check for updates" }) {
            if (!manualFetch && !updatePreferences.enabled().get()) return@logged null
            val response = http.value.get("https://api.github.com/repos/$GITHUB_REPO/releases/latest")
            check(response.status.isSuccess()) { "GitHub HTTP ${response.status.value}" }
            val latestRelease = json.decodeFromString<GithubRelease>(response.bodyAsText())
            if (isNewVersion(latestRelease.version)) Update.UpdateFound(latestRelease) else Update.NoUpdatesFound
        }

    sealed class Update {
        data class UpdateFound(
            val release: GithubRelease,
        ) : Update()

        data object NoUpdatesFound : Update()
    }

    private fun isNewVersion(versionTag: String): Boolean {
        val latest = versionParts(versionTag) ?: return false
        val current = versionParts(BuildConfig.VERSION) ?: return false
        for (i in 0 until maxOf(latest.size, current.size)) {
            val a = latest.getOrElse(i) { 0 }
            val b = current.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    // "v1.2.0" and "1.2.0-rc1" both read as [1, 2, 0]; anything unparseable never counts as an update
    private fun versionParts(version: String): List<Int>? =
        version.removePrefix("v")
            .substringBefore('-')
            .substringBefore('+')
            .split('.')
            .map { it.toIntOrNull() ?: return null }

    companion object {
        private const val GITHUB_REPO = "Suwayomi/Suwayomi-Bunko"

        val RELEASE_URL = "https://github.com/$GITHUB_REPO/releases/tag/v${BuildConfig.VERSION}"

        private val log = logging()
    }
}
