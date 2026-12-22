/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.source.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.manga.interactor.GetManga
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.source.model.MangaPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

fun interface GetMangaPage {
    suspend fun get(page: Int): MangaPage?
}

@Inject
class SourcePager(
    private val getManga: GetManga,
    serverListeners: ServerListeners,
    @Assisted parent: CoroutineScope,
    @Assisted private val fetcher: GetMangaPage,
) : CoroutineScope by CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job])) {
    private val sourceMutex = Mutex()

    private val sourceManga = MutableStateFlow<List<Manga>>(emptyList())
    val mangas = sourceManga.asStateFlow()

    init {
        serverListeners.mangaListener
            .onEach(::refresh)
            .launchIn(this)
    }

    private suspend fun refresh(changed: List<Long>) {
        val shown = sourceManga.value.mapTo(HashSet()) { it.id }
        val ids = changed.filter { it in shown }.distinct()
        if (ids.isEmpty()) return
        val fresh = coroutineScope { ids.map { async { getManga.await(it).getOrNull() } }.awaitAll() }
            .filterNotNull()
            .associateBy { it.id }
        sourceManga.update { list -> list.map { fresh[it.id] ?: it } }
    }

    private val _pageNum = MutableStateFlow(0)
    val pageNum = _pageNum.asStateFlow()

    private val _hasNextPage = MutableStateFlow(true)
    val hasNextPage = _hasNextPage.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()

    private val _pageFailed = MutableStateFlow(false)
    val pageFailed = _pageFailed.asStateFlow()

    fun loadNextPage() {
        launch {
            if (hasNextPage.value && sourceMutex.tryLock()) {
                try {
                    if (sourceManga.value.isEmpty()) _loading.value = true
                    _pageFailed.value = false
                    _pageNum.value++
                    val page = fetcher.get(_pageNum.value)
                    if (page != null) {
                        val fresh = page.mangaList.associateBy { it.id }
                        sourceManga.update { list ->
                            val known = list.mapTo(HashSet()) { it.id }
                            list.map { fresh[it.id] ?: it } + fresh.values.filter { it.id !in known }
                        }
                        _hasNextPage.value = page.hasNextPage
                    } else {
                        _pageNum.value--
                        _pageFailed.value = true
                    }
                } finally {
                    _loading.value = false
                    sourceMutex.unlock()
                }
            }
        }
    }
}
