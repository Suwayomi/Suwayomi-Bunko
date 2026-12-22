/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.settings

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.graphql.AboutServerQuery
import dev.bunko.data.graphql.AllSettingsQuery
import dev.bunko.data.graphql.ClearServerCacheMutation
import dev.bunko.data.graphql.SetSettingsMutation
import dev.bunko.data.graphql.fragment.SettingsTypeFragment
import dev.bunko.data.graphql.fragment.SettingsTypeFragment.DownloadConversion
import dev.bunko.data.graphql.type.AuthMode
import dev.bunko.data.graphql.type.DatabaseType
import dev.bunko.data.graphql.type.KoreaderSyncChecksumMethod
import dev.bunko.data.graphql.type.KoreaderSyncConflictStrategy
import dev.bunko.data.graphql.type.SettingsDownloadConversionTypeInput
import dev.bunko.data.graphql.type.SortOrder
import dev.bunko.data.graphql.type.WebUIChannel
import dev.bunko.data.graphql.type.WebUIFlavor
import dev.bunko.data.graphql.type.WebUIInterface
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.data.util.sameNamed
import dev.bunko.data.util.toOptional
import dev.bunko.domain.settings.model.About
import dev.bunko.domain.settings.model.AboutBuildType
import dev.bunko.domain.settings.model.SetSettingsInput
import dev.bunko.domain.settings.model.Settings
import dev.bunko.domain.settings.service.SettingsRepository
import dev.bunko.domain.settings.model.AuthMode as DomainAuthMode
import dev.bunko.domain.settings.model.DatabaseType as DomainDatabaseType
import dev.bunko.domain.settings.model.DownloadConversion as DomainDownloadConversion
import dev.bunko.domain.settings.model.KoreaderSyncChecksumMethod as DomainKoreaderSyncChecksumMethod
import dev.bunko.domain.settings.model.KoreaderSyncConflictStrategy as DomainKoreaderSyncConflictStrategy
import dev.bunko.domain.settings.model.SortOrder as DomainSortOrder
import dev.bunko.domain.settings.model.WebUIChannel as DomainWebUIChannel
import dev.bunko.domain.settings.model.WebUIFlavor as DomainWebUIFlavor
import dev.bunko.domain.settings.model.WebUIInterface as DomainWebUIInterface

class SettingsRepositoryImpl(
    private val apollo: ApolloAppClient,
) : SettingsRepository {
    override suspend fun clearServerCache(
        pages: Boolean,
        thumbnails: Boolean,
    ) {
        apollo.mutate(ClearServerCacheMutation(pages, thumbnails))
    }

    private fun SettingsTypeFragment.toSettings() =
        Settings(
            authMode = authMode.sameNamed<DomainAuthMode>() ?: DomainAuthMode.UNKNOWN__,
            authPassword = authPassword,
            authUsername = authUsername,
            autoDownloadIgnoreReUploads = autoDownloadIgnoreReUploads,
            autoDownloadNewChapters = autoDownloadNewChapters,
            autoDownloadNewChaptersLimit = autoDownloadNewChaptersLimit,
            backupInterval = backupInterval,
            backupPath = backupPath,
            backupTTL = backupTTL,
            backupTime = backupTime,
            databasePassword = databasePassword,
            databaseType = databaseType.sameNamed<DomainDatabaseType>() ?: DomainDatabaseType.UNKNOWN__,
            databaseUrl = databaseUrl,
            databaseUsername = databaseUsername,
            debugLogsEnabled = debugLogsEnabled,
            downloadAsCbz = downloadAsCbz,
            downloadConversions = downloadConversions.map { it.toDomain() },
            downloadsPath = downloadsPath,
            electronPath = electronPath,
            excludeCompleted = excludeCompleted,
            excludeEntryWithUnreadChapters = excludeEntryWithUnreadChapters,
            excludeNotStarted = excludeNotStarted,
            excludeUnreadChapters = excludeUnreadChapters,
            extensionRepos = extensionRepos,
            flareSolverrAsResponseFallback = flareSolverrAsResponseFallback,
            flareSolverrEnabled = flareSolverrEnabled,
            flareSolverrSessionName = flareSolverrSessionName,
            flareSolverrSessionTtl = flareSolverrSessionTtl,
            flareSolverrTimeout = flareSolverrTimeout,
            flareSolverrUrl = flareSolverrUrl,
            globalUpdateInterval = globalUpdateInterval,
            initialOpenInBrowserEnabled = initialOpenInBrowserEnabled,
            ip = ip,
            jwtAudience = jwtAudience,
            jwtRefreshExpiry = jwtRefreshExpiry,
            jwtTokenExpiry = jwtTokenExpiry,
            koreaderSyncChecksumMethod = koreaderSyncChecksumMethod.sameNamed<DomainKoreaderSyncChecksumMethod>() ?: DomainKoreaderSyncChecksumMethod.UNKNOWN__,
            koreaderSyncDeviceId = koreaderSyncDeviceId,
            koreaderSyncPercentageTolerance = koreaderSyncPercentageTolerance,
            koreaderSyncServerUrl = koreaderSyncServerUrl,
            koreaderSyncStrategyBackward = koreaderSyncStrategyBackward.sameNamed<DomainKoreaderSyncConflictStrategy>() ?: DomainKoreaderSyncConflictStrategy.UNKNOWN__,
            koreaderSyncStrategyForward = koreaderSyncStrategyForward.sameNamed<DomainKoreaderSyncConflictStrategy>() ?: DomainKoreaderSyncConflictStrategy.UNKNOWN__,
            koreaderSyncUserkey = koreaderSyncUserkey,
            koreaderSyncUsername = koreaderSyncUsername,
            localSourcePath = localSourcePath,
            maxLogFileSize = maxLogFileSize,
            maxLogFiles = maxLogFiles,
            maxLogFolderSize = maxLogFolderSize,
            maxSourcesInParallel = maxSourcesInParallel,
            opdsChapterSortOrder = opdsChapterSortOrder.sameNamed<DomainSortOrder>() ?: DomainSortOrder.UNKNOWN__,
            opdsEnablePageReadProgress = opdsEnablePageReadProgress,
            opdsItemsPerPage = opdsItemsPerPage,
            opdsMarkAsReadOnDownload = opdsMarkAsReadOnDownload,
            opdsShowOnlyDownloadedChapters = opdsShowOnlyDownloadedChapters,
            opdsShowOnlyUnreadChapters = opdsShowOnlyUnreadChapters,
            opdsUseBinaryFileSizes = opdsUseBinaryFileSizes,
            port = port,
            socksProxyEnabled = socksProxyEnabled,
            socksProxyHost = socksProxyHost,
            socksProxyPassword = socksProxyPassword,
            socksProxyPort = socksProxyPort,
            socksProxyUsername = socksProxyUsername,
            socksProxyVersion = socksProxyVersion,
            systemTrayEnabled = systemTrayEnabled,
            updateMangas = updateMangas,
            webUIChannel = webUIChannel.sameNamed<DomainWebUIChannel>() ?: DomainWebUIChannel.UNKNOWN__,
            webUIFlavor = webUIFlavor.sameNamed<DomainWebUIFlavor>() ?: DomainWebUIFlavor.UNKNOWN__,
            webUIInterface = webUIInterface.sameNamed<DomainWebUIInterface>() ?: DomainWebUIInterface.UNKNOWN__,
            webUIUpdateCheckInterval = webUIUpdateCheckInterval,
        )

    private fun DownloadConversion.toDomain() =
        DomainDownloadConversion(
            compressionLevel = compressionLevel,
            mimeType = mimeType,
            target = target,
        )

    private fun DomainDownloadConversion.toGraphQL() =
        SettingsDownloadConversionTypeInput(
            compressionLevel = compressionLevel.toOptional(),
            mimeType = mimeType,
            target = target,
        )

    override suspend fun getSettings(): Settings = apollo.fetch(AllSettingsQuery()).settings.settingsTypeFragment.toSettings()

    private fun SetSettingsInput.toMutation() =
        SetSettingsMutation(
            authMode = authMode?.sameNamed<AuthMode>().toOptional(),
            authPassword = authPassword.toOptional(),
            authUsername = authUsername.toOptional(),
            autoDownloadIgnoreReUploads = autoDownloadIgnoreReUploads.toOptional(),
            autoDownloadNewChapters = autoDownloadNewChapters.toOptional(),
            autoDownloadNewChaptersLimit = autoDownloadNewChaptersLimit.toOptional(),
            backupInterval = backupInterval.toOptional(),
            backupPath = backupPath.toOptional(),
            backupTTL = backupTTL.toOptional(),
            backupTime = backupTime.toOptional(),
            databasePassword = databasePassword.toOptional(),
            databaseType = databaseType?.sameNamed<DatabaseType>().toOptional(),
            databaseUrl = databaseUrl.toOptional(),
            databaseUsername = databaseUsername.toOptional(),
            debugLogsEnabled = debugLogsEnabled.toOptional(),
            downloadAsCbz = downloadAsCbz.toOptional(),
            downloadConversions = downloadConversions?.map { it.toGraphQL() }.toOptional(),
            downloadsPath = downloadsPath.toOptional(),
            electronPath = electronPath.toOptional(),
            excludeCompleted = excludeCompleted.toOptional(),
            excludeEntryWithUnreadChapters = excludeEntryWithUnreadChapters.toOptional(),
            excludeNotStarted = excludeNotStarted.toOptional(),
            excludeUnreadChapters = excludeUnreadChapters.toOptional(),
            extensionRepos = extensionRepos.toOptional(),
            flareSolverrAsResponseFallback = flareSolverrAsResponseFallback.toOptional(),
            flareSolverrEnabled = flareSolverrEnabled.toOptional(),
            flareSolverrSessionName = flareSolverrSessionName.toOptional(),
            flareSolverrSessionTtl = flareSolverrSessionTtl.toOptional(),
            flareSolverrTimeout = flareSolverrTimeout.toOptional(),
            flareSolverrUrl = flareSolverrUrl.toOptional(),
            globalUpdateInterval = globalUpdateInterval.toOptional(),
            initialOpenInBrowserEnabled = initialOpenInBrowserEnabled.toOptional(),
            ip = ip.toOptional(),
            jwtAudience = jwtAudience.toOptional(),
            jwtRefreshExpiry = jwtRefreshExpiry.toOptional(),
            jwtTokenExpiry = jwtTokenExpiry.toOptional(),
            koreaderSyncChecksumMethod = koreaderSyncChecksumMethod?.sameNamed<KoreaderSyncChecksumMethod>().toOptional(),
            koreaderSyncDeviceId = koreaderSyncDeviceId.toOptional(),
            koreaderSyncPercentageTolerance = koreaderSyncPercentageTolerance.toOptional(),
            koreaderSyncServerUrl = koreaderSyncServerUrl.toOptional(),
            koreaderSyncStrategyBackward = koreaderSyncStrategyBackward?.sameNamed<KoreaderSyncConflictStrategy>().toOptional(),
            koreaderSyncStrategyForward = koreaderSyncStrategyForward?.sameNamed<KoreaderSyncConflictStrategy>().toOptional(),
            koreaderSyncUserkey = koreaderSyncUserkey.toOptional(),
            koreaderSyncUsername = koreaderSyncUsername.toOptional(),
            localSourcePath = localSourcePath.toOptional(),
            maxLogFileSize = maxLogFileSize.toOptional(),
            maxLogFiles = maxLogFiles.toOptional(),
            maxLogFolderSize = maxLogFolderSize.toOptional(),
            maxSourcesInParallel = maxSourcesInParallel.toOptional(),
            opdsChapterSortOrder = opdsChapterSortOrder?.sameNamed<SortOrder>().toOptional(),
            opdsEnablePageReadProgress = opdsEnablePageReadProgress.toOptional(),
            opdsItemsPerPage = opdsItemsPerPage.toOptional(),
            opdsMarkAsReadOnDownload = opdsMarkAsReadOnDownload.toOptional(),
            opdsShowOnlyDownloadedChapters = opdsShowOnlyDownloadedChapters.toOptional(),
            opdsShowOnlyUnreadChapters = opdsShowOnlyUnreadChapters.toOptional(),
            opdsUseBinaryFileSizes = opdsUseBinaryFileSizes.toOptional(),
            port = port.toOptional(),
            socksProxyEnabled = socksProxyEnabled.toOptional(),
            socksProxyHost = socksProxyHost.toOptional(),
            socksProxyPassword = socksProxyPassword.toOptional(),
            socksProxyPort = socksProxyPort.toOptional(),
            socksProxyUsername = socksProxyUsername.toOptional(),
            socksProxyVersion = socksProxyVersion.toOptional(),
            systemTrayEnabled = systemTrayEnabled.toOptional(),
            updateMangas = updateMangas.toOptional(),
            webUIChannel = webUIChannel?.sameNamed<WebUIChannel>().toOptional(),
            webUIFlavor = webUIFlavor?.sameNamed<WebUIFlavor>().toOptional(),
            webUIInterface = webUIInterface?.sameNamed<WebUIInterface>().toOptional(),
            webUIUpdateCheckInterval = webUIUpdateCheckInterval.toOptional(),
        )

    override suspend fun setSettings(input: SetSettingsInput): Settings =
        apollo.mutate(input.toMutation()).setSettings.settings.settingsTypeFragment.toSettings()

    override suspend fun aboutServer(): About {
        val about = apollo.fetch(AboutServerQuery()).aboutServer
        return About(
            about.name,
            about.version,
            when (about.buildType) {
                "Preview" -> AboutBuildType.Preview
                else -> AboutBuildType.Stable
            },
            about.buildTime,
            about.github,
            about.discord,
        )
    }
}
