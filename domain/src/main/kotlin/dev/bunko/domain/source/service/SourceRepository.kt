/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.source.service

import dev.bunko.domain.source.model.MangaPage
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import dev.bunko.domain.source.model.sourcepreference.SourcePreference

interface SourceRepository {
    suspend fun getSourceList(): List<Source>

    suspend fun getPopularManga(
        sourceId: Long,
        pageNum: Int,
    ): MangaPage

    suspend fun getLatestManga(
        sourceId: Long,
        pageNum: Int,
    ): MangaPage

    suspend fun getFilterList(sourceId: Long): List<SourceFilter>

    suspend fun getSearchResults(
        sourceId: Long,
        pageNum: Int,
        searchTerm: String?,
        filters: List<SourceFilter>?,
    ): MangaPage

    suspend fun getSourceSettings(sourceId: Long): List<SourcePreference>

    suspend fun setSourceSetting(
        sourceId: Long,
        sourcePreference: SourcePreference,
    )
}
