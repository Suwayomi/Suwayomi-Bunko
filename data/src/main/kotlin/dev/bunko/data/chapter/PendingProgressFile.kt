/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.chapter

import dev.bunko.core.io.writeAtomic
import dev.bunko.domain.chapter.model.ChapterProgress
import dev.bunko.domain.chapter.service.PendingProgressStore
import okio.FileSystem
import okio.Path

private const val SEPARATOR = "\t"
private const val FIELDS = 5

internal fun ChapterProgress.encode(): String =
    listOf(chapterId, mangaId, read, lastPageRead, pageOffset).joinToString(SEPARATOR) { it?.toString().orEmpty() }

internal fun decodeProgress(line: String): ChapterProgress? {
    val f = line.split(SEPARATOR)
    if (f.size != FIELDS) return null
    return runCatching {
        ChapterProgress(
            chapterId = f[0].toLong(),
            mangaId = f[1].toLong(),
            read = f[2].toBooleanStrictOrNull(),
            lastPageRead = f[3].toIntOrNull(),
            pageOffset = f[4].toIntOrNull(),
        )
    }.getOrNull()
}

internal class PendingProgressFile(
    private val file: Path,
    private val fs: FileSystem,
) : PendingProgressStore {
    override fun load(): Map<Long, ChapterProgress> {
        if (!fs.exists(file)) return emptyMap()
        return fs.read(file) { readUtf8() }
            .lineSequence()
            .mapNotNull(::decodeProgress)
            .associateBy { it.chapterId }
    }

    override fun save(pending: Collection<ChapterProgress>) {
        if (pending.isEmpty()) {
            fs.delete(file, mustExist = false)
        } else {
            fs.writeAtomic(file) { writeUtf8(pending.joinToString("\n") { it.encode() }) }
        }
    }
}
