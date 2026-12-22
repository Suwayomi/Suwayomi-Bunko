/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.sync

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.graphql.GetSyncSettingsQuery
import dev.bunko.data.graphql.LastSyncStatusQuery
import dev.bunko.data.graphql.SetSyncSettingsMutation
import dev.bunko.data.graphql.StartSyncMutation
import dev.bunko.data.graphql.fragment.SyncSettingsFragment
import dev.bunko.data.graphql.type.PartialSettingsTypeInput
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.data.util.sameNamed
import dev.bunko.data.util.toOptional
import dev.bunko.domain.sync.model.StartSyncResult
import dev.bunko.domain.sync.model.SyncSettings
import dev.bunko.domain.sync.model.SyncState
import dev.bunko.domain.sync.model.SyncStatus
import dev.bunko.domain.sync.service.SyncRepository
import kotlin.time.Duration

class SyncRepositoryImpl(
    private val apollo: ApolloAppClient,
) : SyncRepository {
    override suspend fun getSettings(): SyncSettings =
        apollo.fetch(GetSyncSettingsQuery()).settings.syncSettingsFragment.toSyncSettings()

    override suspend fun setSettings(
        before: SyncSettings,
        after: SyncSettings,
    ): SyncSettings =
        apollo.mutate(SetSyncSettingsMutation(changes(before, after))).setSettings.settings.syncSettingsFragment.toSyncSettings()

    override suspend fun lastStatus(): SyncStatus? =
        apollo.fetch(LastSyncStatusQuery()).lastSyncStatus?.let {
            SyncStatus(
                state = it.state.sameNamed<SyncState>() ?: SyncState.UNKNOWN,
                startDate = it.startDate,
                endDate = it.endDate,
                errorMessage = it.errorMessage,
            )
        }

    override suspend fun start(): StartSyncResult? = apollo.mutate(StartSyncMutation()).startSync.result.sameNamed<StartSyncResult>()

    private fun changes(
        before: SyncSettings,
        after: SyncSettings,
    ): PartialSettingsTypeInput {
        fun <T> changed(field: (SyncSettings) -> T): T? = field(after).takeIf { it != field(before) }
        return PartialSettingsTypeInput(
            syncYomiEnabled = changed { it.enabled }.toOptional(),
            syncYomiHost = changed { it.host }.toOptional(),
            syncYomiApiKey = changed { it.apiKey }.toOptional(),
            syncInterval = changed { it.interval }?.toIsoString().toOptional(),
            syncDataManga = changed { it.manga }.toOptional(),
            syncDataChapters = changed { it.chapters }.toOptional(),
            syncDataCategories = changed { it.categories }.toOptional(),
            syncDataHistory = changed { it.history }.toOptional(),
            syncDataTracking = changed { it.tracking }.toOptional(),
        )
    }

    private fun SyncSettingsFragment.toSyncSettings() =
        SyncSettings(
            enabled = syncYomiEnabled,
            host = syncYomiHost,
            apiKey = syncYomiApiKey,
            interval = Duration.parse(syncInterval.toString()),
            manga = syncDataManga,
            chapters = syncDataChapters,
            categories = syncDataCategories,
            history = syncDataHistory,
            tracking = syncDataTracking,
        )
}
