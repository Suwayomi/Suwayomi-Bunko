/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader

import dev.bunko.domain.base.MetaKey
import dev.bunko.core.lang.launchDefault
import dev.bunko.core.lang.throwIfCancellation
import dev.bunko.i18n.MR
import dev.bunko.domain.download.interactor.AutoDeleteDownloads
import dev.bunko.domain.download.interactor.QueueChapterDownload
import dev.bunko.domain.reader.model.ImageSaveTarget
import dev.icerock.moko.resources.StringResource
import dev.bunko.core.prefs.getAsFlow
import dev.bunko.domain.chapter.interactor.GetChapterPages
import dev.bunko.domain.chapter.interactor.GetChapters
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.chapter.model.nextReadable
import dev.bunko.domain.chapter.model.previousReadable
import dev.bunko.domain.manga.interactor.GetManga
import dev.bunko.domain.manga.interactor.SetMangaMetaValue
import dev.bunko.domain.manga.interactor.UpdateMangaMeta
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.model.MangaMeta
import dev.bunko.domain.reader.ReaderModeWatch
import dev.bunko.domain.reader.model.Direction
import dev.bunko.domain.reader.model.ImageScale
import dev.bunko.domain.reader.model.ReaderBackground
import dev.bunko.domain.reader.service.ReaderPreferences
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.ui.reader.loader.ChapterPageCache
import dev.bunko.domain.offline.OfflineChapters
import dev.bunko.ui.base.image.BitmapDecoderFactory
import dev.bunko.ui.reader.loader.PagesState
import dev.bunko.ui.reader.model.MoveTo
import dev.bunko.ui.reader.model.Navigation
import dev.bunko.ui.reader.model.PageMove
import dev.bunko.ui.reader.model.ReaderChapter
import dev.bunko.ui.reader.model.ReaderItem
import dev.bunko.ui.reader.model.ReaderPage
import dev.bunko.ui.reader.model.ReaderPageSeparator
import dev.bunko.ui.reader.model.ViewerChapters
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import com.diamondedge.logging.logging
import io.ktor.http.decodeURLQueryComponent
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import dev.bunko.core.lang.stateFrom
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import me.tatarka.inject.annotations.Assisted
import dev.bunko.domain.discord.DiscordPresence
import dev.bunko.domain.discord.model.ReadingActivity
import kotlin.time.Clock
import me.tatarka.inject.annotations.Inject

@Inject
class ReaderMenuViewModel(
    private val readerPreferences: ReaderPreferences,
    private val getManga: GetManga,
    private val getChapters: GetChapters,
    private val getChapterPages: GetChapterPages,
    private val updateMangaMeta: UpdateMangaMeta,
    private val setMangaMetaValue: SetMangaMetaValue,
    private val progressSync: ReaderProgressSync,
    private val imageStore: PageImageStore,
    private val queueChapterDownload: QueueChapterDownload,
    private val pageCache: ChapterPageCache,
    private val offlineChapters: OfflineChapters,
    private val discordPresence: DiscordPresence,
    private val autoDeleteDownloads: AutoDeleteDownloads,
    uiPreferences: UiPreferences,
    contextWrapper: ContextWrapper,
    @Assisted private val params: Params,
) : ViewModel(contextWrapper),
    ReaderActions {
    override val scope = MainScope()
    private val manga = MutableStateFlow<Manga?>(null)
    private val mangaLoaded = CompletableDeferred<Unit>()
    private val mangaTitle = manga.map { it?.title.orEmpty() }.stateIn(scope, SharingStarted.Eagerly, "")
    val sourceMissing = manga.map { it != null && it.source == null }.stateIn(scope, SharingStarted.Eagerly, false)
    private val viewerChapters = MutableStateFlow(ViewerChapters(null, null, null))
    private val previousChapter = viewerChapters.map { it.prevChapter }.stateIn(scope, SharingStarted.Eagerly, null)
    private val chapter = viewerChapters.map { it.currChapter }.stateIn(scope, SharingStarted.Eagerly, null)
    private val nextChapter = viewerChapters.map { it.nextChapter }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow<ReaderChapter.State>(ReaderChapter.State.Wait)
    val state = _state.asStateFlow()

    private val pages = viewerChapters.flatMapLatest { chapters ->
        combine(
            chapters.prevChapter.loadedPages(),
            chapters.currChapter.loadedPages(),
            chapters.nextChapter.loadedPages(),
        ) { prev, cur, next ->
            (
                prev +
                    ReaderPageSeparator(chapters.prevChapter, chapters.currChapter) +
                    cur +
                    ReaderPageSeparator(chapters.currChapter, chapters.nextChapter) +
                    next
            ).toImmutableList()
        }
    }.stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    private var restorePage: Int? = params.startPage
    private val _currentPage = MutableStateFlow<ReaderItem?>(null)
    val currentPage = _currentPage.asStateFlow()

    private val _currentPageOffset = MutableStateFlow(0)
    val currentPageOffset = _currentPageOffset.asStateFlow()

    @Volatile
    private var menuTarget: Long? = null

    private val _readerSession = MutableStateFlow(0)
    val readerSession = _readerSession.asStateFlow()

    private val _readerSettingsMenuOpen = MutableStateFlow(false)
    private val readerSettingsMenuOpen = _readerSettingsMenuOpen.asStateFlow()

    private val _pageEmitter = MutableSharedFlow<PageMove>()
    val pageMoves = _pageEmitter.asSharedFlow()

    private val readerModes = readerPreferences.modes()
        .getAsFlow()
        .map { it.toImmutableList() }
        .stateIn(scope, SharingStarted.Eagerly, persistentListOf())
    val readerMode = combine(readerPreferences.mode().getAsFlow(), manga, readerModes) { mode, manga, modes ->
        val mangaMode = manga?.meta?.bunkoReaderMode?.decodeURLQueryComponent()
        if (
            mangaMode != null &&
            mangaMode != MangaMeta.DEFAULT_READER_MODE &&
            mangaMode in modes
        ) {
            mangaMode
        } else {
            mode
        }
    }.stateIn(scope, SharingStarted.Eagerly, readerPreferences.mode().get())

    private val readerModeSettings = ReaderModeWatch(readerPreferences, scope, readerMode)

    /** The mode picked for this series, or the default marker when it follows the global mode. */
    private val seriesReaderMode = combine(manga, readerModes) { manga, modes ->
        manga?.meta?.bunkoReaderMode?.decodeURLQueryComponent()?.takeIf { it in modes } ?: MangaMeta.DEFAULT_READER_MODE
    }.stateIn(scope, SharingStarted.Eagerly, MangaMeta.DEFAULT_READER_MODE)

    private val seriesOrientation = manga.map { manga ->
        manga?.meta?.orientation?.let { stored -> OrientationLock.entries.find { it.name == stored } }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    override fun setSeriesOrientation(lock: OrientationLock) {
        toast(MR.strings.reader_orientation_changed.toPlatformString(lock.label.toPlatformString()))
        scope.launchDefault {
            // a free rotation is the default, so nothing needs storing for it
            setMangaMetaValue.await(params.mangaId, MetaKey.Orientation, lock.name.takeUnless { lock == OrientationLock.Unlocked })
                .onFailure { toast(it.toReaderFailure().message.toPlatformString()) }
            initManga(params.mangaId)
        }
    }

    private val volumeKeys = readerPreferences.volumeKeys().stateIn(scope)
    private val volumeKeysInverted = readerPreferences.volumeKeysInverted().stateIn(scope)
    private val tappingInvertMode = readerPreferences.tappingInvertMode().stateIn(scope)

    override fun setVolumeKeys(enabled: Boolean) {
        readerPreferences.volumeKeys().set(enabled)
    }

    private val showPageNumber = readerPreferences.showPageNumber().stateIn(scope)

    override fun setShowPageNumber(enabled: Boolean) {
        readerPreferences.showPageNumber().set(enabled)
    }

    private val dimmer = readerPreferences.dimmer().stateIn(scope)

    override fun setDimmer(alpha: Float) {
        readerPreferences.dimmer().set(alpha.coerceIn(0f, MAX_DIMMER))
    }

    private val background = readerPreferences.background().stateIn(scope)

    override fun setBackground(background: ReaderBackground) {
        readerPreferences.background().set(background)
    }

    private val autoScrollSpeed = readerPreferences.autoScrollSpeed().stateIn(scope)

    override fun setAutoScrollSpeed(dpPerSecond: Int) {
        readerPreferences.autoScrollSpeed().set(dpPerSecond.coerceIn(AUTO_SCROLL_SPEEDS.first, AUTO_SCROLL_SPEEDS.last))
    }

    private val _autoScroll = MutableStateFlow(false)
    private val autoScroll = _autoScroll.asStateFlow()

    override fun setAutoScroll(enabled: Boolean) {
        _autoScroll.value = enabled
    }

    private val incognito = uiPreferences.incognito().stateIn(scope)

    override fun setImageScale(scale: ImageScale) {
        readerPreferences.getMode(readerMode.value).imageScale().set(scale)
    }

    val chapters = scope.stateFrom(previousChapter, chapter, nextChapter, pages) {
        ReaderChapters(previousChapter.value, chapter.value, nextChapter.value, pages.value)
    }

    val viewer = with(readerModeSettings) {
        scope.stateFrom(continuous, direction, padding, imageScale, fitSize, maxSize, navigationMode, tappingInvertMode) {
            ViewerSettings(
                continuous = continuous.value,
                direction = direction.value,
                padding = padding.value,
                imageScale = imageScale.value,
                fitSize = fitSize.value,
                maxSize = maxSize.value,
                navigationMode = navigationMode.value,
                tappingInvertMode = tappingInvertMode.value,
            )
        }
    }

    val hud = scope.stateFrom(
        mangaTitle,
        readerModes,
        seriesReaderMode,
        seriesOrientation,
        readerSettingsMenuOpen,
        volumeKeys,
        volumeKeysInverted,
        dimmer,
        autoScroll,
        autoScrollSpeed,
        background,
        showPageNumber,
        incognito,
    ) {
        ReaderHudState(
            mangaTitle = mangaTitle.value,
            readerModes = readerModes.value,
            seriesReaderMode = seriesReaderMode.value,
            seriesOrientation = seriesOrientation.value,
            menuOpen = readerSettingsMenuOpen.value,
            volumeKeys = volumeKeys.value,
            volumeKeysInverted = volumeKeysInverted.value,
            dimmer = dimmer.value,
            autoScroll = autoScroll.value,
            autoScrollSpeed = autoScrollSpeed.value,
            background = background.value,
            showPageNumber = showPageNumber.value,
            incognito = incognito.value,
        )
    }

    private val loader = ChapterLoader(
        readerPreferences = readerPreferences,
        pageCache = pageCache,
        offlineStore = offlineChapters.store,
        bitmapDecoderFactory = BitmapDecoderFactory(contextWrapper),
        getChapterPages = getChapterPages,
    )

    private val chapterSwitch = Mutex()

    private val readingSince = Clock.System.now().toEpochMilliseconds()

    init {
        init()
        combine(manga, chapter) { manga, chapter ->
            if (manga == null || chapter == null) return@combine null
            ReadingActivity(
                mangaId = manga.id,
                mangaTitle = manga.title,
                chapterName = chapter.chapter.name,
                chapterNumber = chapter.chapter.chapterNumber,
                startedAt = readingSince,
            )
        }
            .onEach { if (it != null) discordPresence.setReading(it) }
            .launchIn(scope)
        chapter.mapNotNull { it?.chapter?.id }
            .distinctUntilChanged()
            .onEach(autoDeleteDownloads::setReaderChapter)
            .launchIn(scope)
    }

    fun init() {
        scope.launchDefault {
            launch { runCatching { initManga(params.mangaId) } }
            runCatching { chapterSwitch.withLock { initChapters(params.mangaId, params.chapterId) } }
        }
    }

    init {
        val readerPages = _currentPage.filterIsInstance<ReaderPage>()
        scope.launchDefault {
            _currentPage.mapNotNull { it?.pageToLoad() }.distinctUntilChanged().collectLatest { page ->
                page.chapter.pageLoader?.loadPage(page)
                if (page.chapter == viewerChapters.value.currChapter) onCurrentChapterPage(page)
            }
        }
        scope.launchDefault {
            readerPages.map { it.chapter }
                .distinctUntilChanged()
                .collect { target ->
                    val followed = runCatching { followChapter(target) }
                        .throwIfCancellation()
                        .onFailure { log.warn(it) { "Error following the reader into chapter ${target.chapter.id}" } }
                        .getOrDefault(false)
                    if (followed) {
                        (_currentPage.value as? ReaderPage)
                            ?.takeIf { it.chapter == viewerChapters.value.currChapter }
                            ?.let(::onCurrentChapterPage)
                    }
                }
        }
    }

    private fun onCurrentChapterPage(page: ReaderPage) {
        val pageCount = (page.chapter.pages.value as? PagesState.Success)?.pages?.size ?: return
        if (page.index2 + 1 >= pageCount) markChapterRead(page.chapter)
        val next = viewerChapters.value.nextChapter
        if (next != null && page.index2 + 1 >= (pageCount - NEXT_CHAPTER_PRELOAD_WITHIN).coerceAtLeast(1)) {
            requestPreloadChapter(next)
        }
    }

    private suspend fun followChapter(target: ReaderChapter): Boolean =
        chapterSwitch.withLock {
            val chapters = viewerChapters.value
            val moveTo = chapters.directionOf(target) ?: return false
            if (moveTo == MoveTo.Next) chapters.currChapter?.let(::markChapterRead)
            viewerChapters.value = chapters.move(moveTo)
            initChapters(params.mangaId, target.chapter.id, fromMenuButton = false)
            true
        }

    override fun navigate(navigationRegion: Navigation): Boolean {
        scope.launch {
            val moveTo = when (navigationRegion) {
                Navigation.MENU -> {
                    setReaderSettingsMenuOpen(!readerSettingsMenuOpen.value)
                    null
                }

                Navigation.NEXT -> MoveTo.Next

                Navigation.PREV -> MoveTo.Previous

                Navigation.RIGHT -> when (readerModeSettings.direction.value) {
                    Direction.Left -> MoveTo.Previous
                    else -> MoveTo.Next
                }

                Navigation.LEFT -> when (readerModeSettings.direction.value) {
                    Direction.Left -> MoveTo.Next
                    else -> MoveTo.Previous
                }

                Navigation.DOWN -> when (readerModeSettings.direction.value) {
                    Direction.Up -> MoveTo.Previous
                    else -> MoveTo.Next
                }

                Navigation.UP -> when (readerModeSettings.direction.value) {
                    Direction.Up -> MoveTo.Next
                    else -> MoveTo.Previous
                }
            }
            if (moveTo != null) {
                _pageEmitter.emit(PageMove.Direction(moveTo))
            }
        }
        return true
    }

    override fun navigate(page: Int) {
        log.info { "Navigate to $page" }
        scope.launch {
            _pageEmitter.emit(PageMove.Page(pages.value.getOrNull(page) ?: return@launch))
        }
    }

    override fun progress(page: ReaderItem) {
        menuTarget?.let { target ->
            if ((page as? ReaderPage)?.chapter?.chapter?.id != target) return
            menuTarget = null
        }
        log.info { "Progressed to $page" }
        _currentPage.value = page
    }

    override fun retry(page: ReaderPage) {
        log.info { "Retrying ${page.index2}" }
        page.chapter.pageLoader?.retryPage(page)
    }

    override fun setMangaReaderMode(mode: String) {
        val label = readerModeResource(mode)?.toPlatformString()
            ?: if (mode == MangaMeta.DEFAULT_READER_MODE) MR.strings.default_reader_mode.toPlatformString() else mode
        toast(MR.strings.reader_mode_changed.toPlatformString(label))
        scope.launchDefault {
            manga.value?.let {
                updateMangaMeta.await(it, mode).onFailure { failure -> toast(failure.toReaderFailure().message.toPlatformString()) }
            }
            initManga(params.mangaId)
        }
    }

    fun setReaderSettingsMenuOpen(open: Boolean) {
        _readerSettingsMenuOpen.value = open
    }

    override fun prevChapter() = moveChapter(MoveTo.Previous)

    override fun nextChapter() = moveChapter(MoveTo.Next)

    private fun moveChapter(moveTo: MoveTo) {
        scope.launchDefault {
            chapterSwitch.withLock {
                val chapters = viewerChapters.value
                val target = chapters.neighbour(moveTo) ?: return@withLock
                try {
                    menuTarget = target.chapter.id
                    _state.value = ReaderChapter.State.Wait
                    chapters.currChapter?.pageLoader?.cancelPending()
                    sendProgress()
                    viewerChapters.value = chapters.move(moveTo)
                    initChapters(params.mangaId, target.chapter.id, fromMenuButton = true)
                } catch (e: Exception) {
                    e.throwIfCancellation()
                    menuTarget = null
                    log.warn(e) { "Error loading chapter ${target.chapter.id}" }
                    _state.value = ReaderChapter.State.Error(e)
                }
            }
        }
    }

    private suspend fun initManga(mangaId: Long) {
        getManga.await(mangaId).onSuccess { manga.value = it }
        mangaLoaded.complete(Unit)
    }

    // the manga carries the hidden scanlators, so neighbours wait briefly for it
    private suspend fun chapterOptions(): ChapterListOptions? {
        withTimeoutOrNull(OFFLINE_FALLBACK_MS) { mangaLoaded.await() }
        return manga.value?.meta?.chapterOptions
    }

    private suspend fun fetchChapters(
        mangaId: Long,
        chapterId: Long,
    ): List<Chapter>? {
        val offline = offlineChapters.store.isDownloaded(mangaId, chapterId)
        var failure: Throwable? = null
        val fetch = suspend { getChapters.await(mangaId).onFailure { failure = it }.getOrNull() }
        val remote = if (offline) withTimeoutOrNull(OFFLINE_FALLBACK_MS) { fetch() } else fetch()
        if (remote != null) return progressSync.withPending(remote)
        if (offline) return progressSync.withPending(offlineChapters.store.chaptersOf(mangaId))
        _state.value = ReaderChapter.State.Error(failure ?: Exception("No chapters found"))
        return null
    }

    private suspend fun initChapters(
        mangaId: Long,
        chapterId: Long,
        fromMenuButton: Boolean = true,
    ) {
        log.debug { "Loading chapter index $chapterId" }
        val chapters = fetchChapters(mangaId, chapterId) ?: return
        val current = viewerChapters.value.currChapter
        val chapter = current?.takeIf { !fromMenuButton && it.chapter.id == chapterId }
            ?: chapters.find { it.id == chapterId }?.let(::ReaderChapter)
            ?: return run { _state.value = ReaderChapter.State.Error(Exception("Chapter $chapterId not found")) }
        val pages = loader.loadChapter(chapter)
        viewerChapters.update { it.copy(currChapter = chapter) }
        if (current != null && current !== chapter) current.recycle()

        val options = chapterOptions()
        if (viewerChapters.value.nextChapter == null) {
            val next = chapters.nextReadable(chapter.chapter, options)?.let(::ReaderChapter)
            viewerChapters.update { it.copy(nextChapter = next) }
        }
        if (viewerChapters.value.prevChapter == null) {
            val prev = chapters.previousReadable(chapter.chapter, options)?.let(::ReaderChapter)
            viewerChapters.update { it.copy(prevChapter = prev) }
        }

        if (fromMenuButton) {
            chapter.stateObserver
                .onEach { _state.value = it }
                .launchIn(chapter.scope)

            pages
                .filterIsInstance<PagesState.Success>()
                .onEach { (pageList) ->
                    val fresh = resumePageIndex(chapter.chapter.lastPageRead, pageList.size)
                    val restored = restorePage?.takeIf { chapterId == params.chapterId && pageList.isNotEmpty() }?.coerceIn(0, pageList.lastIndex)
                    restorePage = null
                    val resumeIndex = restored ?: fresh
                    _currentPageOffset.value = if (resumeIndex > 0 && resumeIndex == fresh) chapter.chapter.meta.bunkoPageOffset else 0
                    _currentPage.value = pageList[resumeIndex]
                        .also { chapter.pageLoader?.loadPage(it) }
                    _readerSession.update { it + 1 }
                }
                .launchIn(chapter.scope)
        }
    }

    override fun requestPreloadChapter(chapter: ReaderChapter) {
        if (chapter.isRecycled) return
        if (chapter.state != ReaderChapter.State.Wait && chapter.state !is ReaderChapter.State.Error) {
            return
        }
        log.debug { "Preloading ${chapter.chapter.index}" }
        val pages = loader.loadChapter(chapter)
        pages
            .filterIsInstance<PagesState.Success>()
            .take(1)
            .onEach { chapter.pageLoader?.preloadFirstPages(NEXT_CHAPTER_PRELOAD) }
            .launchIn(chapter.scope)
    }

    private fun markChapterRead(chapter: ReaderChapter) = progressSync.markRead(chapter.chapter)

    private fun sendProgress() {
        val page = currentPage.value as? ReaderPage ?: return
        progressSync.lastPageRead(page.chapter.chapter, page.index2)
    }

    val imageSaveTarget = readerPreferences.imageSaveTarget().stateIn(scope)

    fun savePage(page: ReaderPage, target: ImageSaveTarget, remember: Boolean = false) {
        if (remember) readerPreferences.imageSaveTarget().set(target)
        scope.launch {
            val message = if (target == ImageSaveTarget.Server) saveToServer(page) else saveToPhone(page)
            message?.let { toast(it.toPlatformString()) }
        }
    }

    private suspend fun saveToPhone(page: ReaderPage): StringResource {
        val chapter = page.chapter.chapter
        val saved = page.chapter.pageLoader?.readPage(page) { source ->
            val extension = imageExtension(ByteArray(IMAGE_HEAD).also { source.peek().read(it) })
            val title = mangaTitle.value
            imageStore.save(folderName(title), pageFileName(title, chapter.name, page.index2 + 1, extension), imageMime(extension)) { it.writeAll(source) }
        }?.onFailure { log.warn(it) { "Failed to save page ${page.index2} of chapter ${chapter.id}" } }
        return if (saved?.isSuccess == true) MR.strings.reader_image_saved else MR.strings.reader_image_save_failed
    }

    private suspend fun saveToServer(page: ReaderPage): StringResource? {
        return queueChapterDownload.await(page.chapter.chapter.id).fold(
            onSuccess = { MR.strings.reader_chapter_queued },
            onFailure = {
                toast(it.toReaderFailure().message.toPlatformString())
                null
            },
        )
    }

    override fun updateLastPageReadOffset(offset: Int) {
        val page = currentPage.value as? ReaderPage ?: return
        progressSync.pageOffset(page.chapter.chapter, offset)
    }

    fun close(recreating: Boolean) {
        onDispose()
        autoDeleteDownloads.readerClosed(recreating)
    }

    fun saveProgress() {
        sendProgress()
        progressSync.flush()
    }

    override fun onDispose() {
        saveProgress()
        discordPresence.setReading(null)
        viewerChapters.value.recycle()
        scope.cancel()
    }

    data class Params(
        val chapterId: Long,
        val mangaId: Long,
        val startPage: Int? = null,
    )

    private companion object {
        private const val IMAGE_HEAD = 12
        private const val NEXT_CHAPTER_PRELOAD = 3
        private const val NEXT_CHAPTER_PRELOAD_WITHIN = 5
        private const val OFFLINE_FALLBACK_MS = 2_500L
        private val log = logging()
    }
}

private fun ReaderChapter?.loadedPages(): Flow<List<ReaderPage>> =
    this?.pages?.map { (it as? PagesState.Success)?.pages.orEmpty() } ?: flowOf(emptyList())

private fun ReaderChapter?.loadedPageList(): List<ReaderPage> = (this?.pages?.value as? PagesState.Success)?.pages.orEmpty()

internal fun ReaderItem.pageToLoad(): ReaderPage? =
    when (this) {
        is ReaderPage -> this
        is ReaderPageSeparator -> previousChapter.loadedPageList().lastOrNull() ?: nextChapter.loadedPageList().firstOrNull()
    }
