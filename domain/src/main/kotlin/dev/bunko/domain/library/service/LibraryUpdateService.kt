/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.library.service

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.ServerSubscription
import dev.bunko.domain.base.ServiceStatus
import dev.bunko.domain.library.model.UpdaterJobsInfo
import com.diamondedge.logging.logging
import dev.bunko.core.di.AppScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import me.tatarka.inject.annotations.Inject

@AppScope
@Inject
class LibraryUpdateService(
    private val libraryUpdateRepository: LibraryRepository,
    private val serverListeners: ServerListeners,
) : ServerSubscription {
    private val _status = MutableStateFlow(ServiceStatus.STARTING)
    val status: StateFlow<ServiceStatus> = _status.asStateFlow()

    private val _jobsInfo = MutableStateFlow(
        UpdaterJobsInfo(
            finishedJobs = 0,
            isRunning = false,
            skippedCategoriesCount = 0,
            skippedMangasCount = 0,
            totalJobs = 0,
        ),
    )
    val jobsInfo: StateFlow<UpdaterJobsInfo> = _jobsInfo.asStateFlow()

    val isUpdating: Flow<Boolean> = _jobsInfo.map { it.isRunning }.distinctUntilChanged()
    override val name = "Library update subscription"

    override fun connecting(
        stalled: Boolean,
        failure: Throwable?,
    ) {
        _status.value = if (stalled) ServiceStatus.STOPPED else ServiceStatus.STARTING
    }

    override fun subscription(): Flow<Unit> = libraryUpdateRepository.libraryUpdateSubscription()
        .map { info ->
            _status.value = ServiceStatus.RUNNING
            val previous = _jobsInfo.getAndUpdate { info }
            if (previous.isRunning && !info.isRunning) {
                log.info { "Library update finished, reloading library data" }
                serverListeners.updateLibrary()
            }
        }

    companion object {
        private val log = logging()
    }
}
