/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import dev.bunko.domain.backup.model.RestoreState
import dev.bunko.domain.download.model.DownloadState
import dev.bunko.domain.download.model.DownloadUpdateType
import dev.bunko.domain.download.model.DownloaderState
import dev.bunko.domain.manga.model.MangaStatus
import dev.bunko.domain.source.model.sourcefilters.SourceFilter.TriState.TriStateValue
import kotlin.enums.EnumEntries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import dev.bunko.data.graphql.type.AuthMode as GqlAuthMode
import dev.bunko.data.graphql.type.BackupRestoreState as GqlBackupRestoreState
import dev.bunko.data.graphql.type.DatabaseType as GqlDatabaseType
import dev.bunko.data.graphql.type.DownloadState as GqlDownloadState
import dev.bunko.data.graphql.type.DownloadUpdateType as GqlDownloadUpdateType
import dev.bunko.data.graphql.type.DownloaderState as GqlDownloaderState
import dev.bunko.data.graphql.type.KoreaderSyncChecksumMethod as GqlKoreaderSyncChecksumMethod
import dev.bunko.data.graphql.type.KoreaderSyncConflictStrategy as GqlKoreaderSyncConflictStrategy
import dev.bunko.data.graphql.type.MangaStatus as GqlMangaStatus
import dev.bunko.data.graphql.type.SortOrder as GqlSortOrder
import dev.bunko.data.graphql.type.TriState as GqlTriState
import dev.bunko.data.graphql.type.WebUIChannel as GqlWebUIChannel
import dev.bunko.data.graphql.type.WebUIFlavor as GqlWebUIFlavor
import dev.bunko.data.graphql.type.WebUIInterface as GqlWebUIInterface
import dev.bunko.domain.settings.model.AuthMode as DomainAuthMode
import dev.bunko.domain.settings.model.DatabaseType as DomainDatabaseType
import dev.bunko.domain.settings.model.KoreaderSyncChecksumMethod as DomainKoreaderSyncChecksumMethod
import dev.bunko.domain.settings.model.KoreaderSyncConflictStrategy as DomainKoreaderSyncConflictStrategy
import dev.bunko.domain.settings.model.SortOrder as DomainSortOrder
import dev.bunko.domain.settings.model.WebUIChannel as DomainWebUIChannel
import dev.bunko.domain.settings.model.WebUIFlavor as DomainWebUIFlavor
import dev.bunko.domain.settings.model.WebUIInterface as DomainWebUIInterface

class EnumMappingTest {
    private fun <T : Enum<T>> unmatched(
        from: EnumEntries<*>,
        to: EnumEntries<T>,
    ): List<String> = from.map { it.name }.filter { it != UNKNOWN_ENUM_VALUE && to.none { target -> target.name == it } }

    @Test
    fun everyServerValueHasAClientValue() {
        val pairs = mapOf(
            "MangaStatus" to unmatched(GqlMangaStatus.entries, MangaStatus.entries),
            "DownloadState" to unmatched(GqlDownloadState.entries, DownloadState.entries),
            "DownloaderState" to unmatched(GqlDownloaderState.entries, DownloaderState.entries),
            "DownloadUpdateType" to unmatched(GqlDownloadUpdateType.entries, DownloadUpdateType.entries),
            "BackupRestoreState" to unmatched(GqlBackupRestoreState.entries, RestoreState.entries),
            "TriState" to unmatched(GqlTriState.entries, TriStateValue.entries),
            "AuthMode" to unmatched(GqlAuthMode.entries, DomainAuthMode.entries),
            "DatabaseType" to unmatched(GqlDatabaseType.entries, DomainDatabaseType.entries),
            "KoreaderSyncChecksumMethod" to unmatched(GqlKoreaderSyncChecksumMethod.entries, DomainKoreaderSyncChecksumMethod.entries),
            "KoreaderSyncConflictStrategy" to unmatched(GqlKoreaderSyncConflictStrategy.entries, DomainKoreaderSyncConflictStrategy.entries),
            "SortOrder" to unmatched(GqlSortOrder.entries, DomainSortOrder.entries),
            "WebUIChannel" to unmatched(GqlWebUIChannel.entries, DomainWebUIChannel.entries),
            "WebUIFlavor" to unmatched(GqlWebUIFlavor.entries, DomainWebUIFlavor.entries),
            "WebUIInterface" to unmatched(GqlWebUIInterface.entries, DomainWebUIInterface.entries),
        )
        assertEquals(emptyMap(), pairs.filterValues { it.isNotEmpty() })
    }

    @Test
    fun everyValueTheClientSendsExistsOnTheServer() {
        val pairs = mapOf(
            "TriState" to unmatched(TriStateValue.entries, GqlTriState.entries),
            "AuthMode" to unmatched(DomainAuthMode.entries, GqlAuthMode.entries),
            "DatabaseType" to unmatched(DomainDatabaseType.entries, GqlDatabaseType.entries),
            "KoreaderSyncChecksumMethod" to unmatched(DomainKoreaderSyncChecksumMethod.entries, GqlKoreaderSyncChecksumMethod.entries),
            "KoreaderSyncConflictStrategy" to unmatched(DomainKoreaderSyncConflictStrategy.entries, GqlKoreaderSyncConflictStrategy.entries),
            "SortOrder" to unmatched(DomainSortOrder.entries, GqlSortOrder.entries),
            "WebUIChannel" to unmatched(DomainWebUIChannel.entries, GqlWebUIChannel.entries),
            "WebUIFlavor" to unmatched(DomainWebUIFlavor.entries, GqlWebUIFlavor.entries),
            "WebUIInterface" to unmatched(DomainWebUIInterface.entries, GqlWebUIInterface.entries),
        )
        assertEquals(emptyMap(), pairs.filterValues { it.isNotEmpty() })
    }

    @Test
    fun unknownValueHasNoCounterpart() {
        assertNull(GqlMangaStatus.UNKNOWN__.sameNamed<MangaStatus>())
        assertNull(DomainAuthMode.UNKNOWN__.sameNamed<GqlAuthMode>())
        assertEquals(MangaStatus.ONGOING, GqlMangaStatus.ONGOING.sameNamed<MangaStatus>())
    }
}
