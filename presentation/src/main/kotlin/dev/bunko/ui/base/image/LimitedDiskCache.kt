/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.image

import com.diamondedge.logging.logging
import com.seiko.imageloader.cache.disk.DiskCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.plus
import okio.FileSystem
import okio.IOException
import okio.Path
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

class LimitedDiskCache(
    initialLimit: Long,
    limits: Flow<Long>,
    scope: CoroutineScope,
    private val open: (Long) -> DiskCache,
) : DiskCache {
    private val lock = ReentrantReadWriteLock()

    private var cache = open(initialLimit)

    private val _appliedLimit = MutableStateFlow<Long?>(null)
    val appliedLimit = _appliedLimit.asStateFlow()

    init {
        limits.onEach(::apply).launchIn(scope + Dispatchers.IO)
    }

    private fun apply(bytes: Long) {
        try {
            lock.write {
                if (cache.maxSize != bytes) reopen(bytes)
                if (cache.size > bytes) reopen(bytes)
            }
        } catch (e: IOException) {
            log.warn(e) { "Cache not trimmed to $bytes bytes" }
        }
        _appliedLimit.value = bytes
    }

    private fun reopen(bytes: Long) {
        cache.shutdown()
        cache = open(bytes)
    }

    override val size: Long get() = lock.read { cache.size }

    override val maxSize: Long get() = lock.read { cache.maxSize }

    override val directory: Path get() = lock.read { cache.directory }

    override val fileSystem: FileSystem get() = lock.read { cache.fileSystem }

    override fun openSnapshot(key: String): DiskCache.Snapshot? = lock.read { cache.openSnapshot(key) }

    override fun openEditor(key: String): DiskCache.Editor? = lock.read { cache.openEditor(key) }

    override fun remove(key: String): Boolean = lock.read { cache.remove(key) }

    override fun clear() = lock.read { cache.clear() }

    override fun shutdown() = lock.read { cache.shutdown() }

    private companion object {
        val log = logging()
    }
}
