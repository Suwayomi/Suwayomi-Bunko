/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader

import dev.bunko.uicore.theme.BunkoShapes
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import android.content.Context
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.bunko.domain.reader.model.ImageSaveTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.bunko.core.lang.withIOContext
import dev.bunko.domain.reader.model.Direction
import dev.bunko.domain.reader.model.ImageScale
import dev.bunko.domain.reader.model.ReaderBackground
import dev.bunko.i18n.MR
import dev.bunko.ui.base.LocalViewModels
import dev.bunko.ui.reader.model.Navigation
import dev.bunko.ui.reader.model.PageMove
import dev.bunko.ui.reader.model.ReaderChapter
import dev.bunko.ui.reader.model.ReaderItem
import dev.bunko.ui.reader.model.ReaderPage
import dev.bunko.ui.reader.navigation.ViewerNavigation
import dev.bunko.ui.reader.viewer.ContinuousReader
import dev.bunko.ui.reader.viewer.PagerReader
import dev.bunko.ui.reader.viewer.readerZoom
import dev.bunko.uicore.theme.Contrast
import dev.bunko.uicore.components.ErrorScreen
import dev.bunko.uicore.components.LoadingScreen
import dev.bunko.uicore.components.mangaAspectRatio
import dev.bunko.uicore.resources.stringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

@Composable
fun ReaderMenu(
    chapterId: Long,
    mangaId: Long,
    onCloseRequest: () -> Unit,
) {
    val viewModels = LocalViewModels.current
    var place by rememberSaveable { mutableStateOf<LongArray?>(null) }
    val vm = remember {
        val saved = place
        viewModels.readerViewModel(
            ReaderMenuViewModel.Params(saved?.get(0) ?: chapterId, mangaId, startPage = saved?.get(1)?.toInt()),
        )
    }
    val shownPage by vm.currentPage.collectAsStateWithLifecycle()
    LaunchedEffect(shownPage) {
        (shownPage as? ReaderPage)?.let { place = longArrayOf(it.chapter.chapter.id, it.index2.toLong()) }
    }
    val activity = LocalActivity.current
    DisposableEffect(vm) {
        onDispose { vm.close(recreating = activity?.isChangingConfigurations == true) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.saveProgress() }

    val state by vm.state.collectAsStateWithLifecycle()
    val chapters by vm.chapters.collectAsStateWithLifecycle()
    val viewer by vm.viewer.collectAsStateWithLifecycle()
    val hud by vm.hud.collectAsStateWithLifecycle()
    val readerSession by vm.readerSession.collectAsStateWithLifecycle()
    val sourceMissing by vm.sourceMissing.collectAsStateWithLifecycle()

    val focusRequester = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    var volumeKeyHeld by remember { mutableStateOf(false) }
    var menuPage by remember { mutableStateOf<ReaderPage?>(null) }
    val imageSaveTarget by vm.imageSaveTarget.collectAsStateWithLifecycle()
    Surface(
        Modifier
            .focusRequester(focusRequester)
            .onFocusChanged {
                hasFocus = it.hasFocus
            }
            .focusable()
            .onKeyEvent {
                if (it.key == Key.VolumeUp || it.key == Key.VolumeDown) {
                    if (!hud.volumeKeys) return@onKeyEvent false
                    return@onKeyEvent when (it.type) {
                        KeyEventType.KeyDown -> {
                            if (!volumeKeyHeld) {
                                volumeKeyHeld = true
                                val back = (it.key == Key.VolumeUp) != hud.volumeKeysInverted
                                vm.navigate(if (back) Navigation.PREV else Navigation.NEXT)
                            }
                            true
                        }

                        KeyEventType.KeyUp -> {
                            volumeKeyHeld = false
                            true
                        }

                        else -> false
                    }
                }
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (it.key) {
                    Key.W, Key.DirectionUp -> vm.navigate(Navigation.UP)
                    Key.S, Key.DirectionDown -> vm.navigate(Navigation.DOWN)
                    Key.A, Key.DirectionLeft -> vm.navigate(Navigation.LEFT)
                    Key.D, Key.DirectionRight -> vm.navigate(Navigation.RIGHT)
                    Key.Spacebar -> vm.navigate(Navigation.NEXT)
                    else -> false
                }
            },
    ) {
        updateTransition(state to chapters.chapter).Crossfade(contentKey = { (state, chapter) -> state is ReaderChapter.State.Loaded && chapter != null }) { (state, chapter) ->
            if (state is ReaderChapter.State.Loaded && chapter != null) {
                val hasPages = remember(chapters.pages) { chapters.pages.any { it is ReaderPage } }
                if (hasPages) {
                    key(readerSession) {
                        val initialPage = remember { vm.currentPage.value }
                        val initialPageOffset = remember { vm.currentPageOffset.value }
                        ReaderHudMenu(
                            chapter = chapter,
                            chapters = chapters,
                            viewer = viewer,
                            hud = hud,
                            initialPage = initialPage,
                            initialPageOffset = initialPageOffset,
                            currentPage = vm.currentPage,
                            pageMoves = vm.pageMoves,
                            actions = vm,
                            onLongPress = { menuPage = vm.currentPage.value as? ReaderPage },
                            onCloseRequest = onCloseRequest,
                        )
                    }
                } else {
                    ErrorScreen(stringResource(MR.strings.no_pages_found))
                }
            } else {
                val failure = (state as? ReaderChapter.State.Error)?.error?.toReaderFailure(sourceMissing)
                LoadingScreen(
                    state is ReaderChapter.State.Wait || state is ReaderChapter.State.Loading,
                    errorMessage = failure?.let { stringResource(it.message) },
                    errorDetail = failure?.detail,
                    retry = vm::init,
                )
            }
        }
    }

    LaunchedEffect(hasFocus) {
        if (!hasFocus) {
            focusRequester.requestFocus()
        }
    }

    menuPage?.let { page ->
        var dontAsk by remember(page) { mutableStateOf(false) }
        fun save(target: ImageSaveTarget) {
            menuPage = null
            vm.savePage(page, target, dontAsk)
        }
        Dialog(onDismissRequest = { menuPage = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.width(IntrinsicSize.Max), BunkoShapes.Card, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.widthIn(min = 180.dp).padding(vertical = 6.dp)) {
                    if (imageSaveTarget == ImageSaveTarget.Ask) {
                        SaveOption(stringResource(MR.strings.reader_save_to_phone)) { save(ImageSaveTarget.Phone) }
                        SaveOption(stringResource(MR.strings.reader_save_to_server)) { save(ImageSaveTarget.Server) }
                    } else {
                        SaveOption(stringResource(MR.strings.reader_save_image)) { save(imageSaveTarget) }
                    }
                    if (imageSaveTarget == ImageSaveTarget.Ask) Row(
                        Modifier.fillMaxWidth().clickable { dontAsk = !dontAsk }.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = dontAsk, onCheckedChange = { dontAsk = it })
                        Text(stringResource(MR.strings.reader_dont_ask_again), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun ReaderHudMenu(
    chapter: ReaderChapter,
    chapters: ReaderChapters,
    viewer: ViewerSettings,
    hud: ReaderHudState,
    initialPage: ReaderItem?,
    initialPageOffset: Int,
    currentPage: StateFlow<ReaderItem?>,
    pageMoves: SharedFlow<PageMove>,
    actions: ReaderActions,
    onLongPress: () -> Unit,
    onCloseRequest: () -> Unit,
) {
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var dimmerPreview by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(hud.dimmer) { dimmerPreview = null }
    val orientation = LocalOrientationController.current
    val latestOrientation by rememberUpdatedState(orientation)
    LaunchedEffect(hud.seriesOrientation) {
        hud.seriesOrientation?.let { latestOrientation?.onChange(it) }
    }
    val setOrientation: (OrientationLock) -> Unit = { lock ->
        orientation?.onChange(lock)
        actions.setSeriesOrientation(lock)
    }
    if (settingsOpen) {
        ReaderSettingsSheet(
            state = ReaderSettingsState(
                readerModes = hud.readerModes,
                seriesReaderMode = hud.seriesReaderMode,
                orientation = orientation?.current,
                background = hud.background,
                volumeKeys = hud.volumeKeys,
                showPageNumber = hud.showPageNumber,
                dimmer = hud.dimmer,
                autoScrollSpeed = hud.autoScrollSpeed,
            ),
            actions = remember(actions, setOrientation) {
                ReaderSettingsActions(
                    setReaderMode = actions::setMangaReaderMode,
                    setOrientation = setOrientation,
                    setBackground = actions::setBackground,
                    setVolumeKeys = actions::setVolumeKeys,
                    setShowPageNumber = actions::setShowPageNumber,
                    setDimmer = actions::setDimmer,
                    previewDimmer = { dimmerPreview = it },
                    setAutoScrollSpeed = actions::setAutoScrollSpeed,
                )
            },
            onDismiss = {
                settingsOpen = false
                dimmerPreview?.let(actions::setDimmer)
            },
        )
    }
    val canvas = hud.background.toColor()
    val autoScrolling = hud.autoScroll && !hud.menuOpen
    Box(Modifier.fillMaxSize().background(canvas)) {
        val onCanvas = remember(canvas) { Color(Contrast.readable(canvas.toArgb())) }
        CompositionLocalProvider(LocalContentColor provides onCanvas) {
            ReaderLayout(
                modifier = Modifier.drawWithContent {
                    drawContent()
                    val shown = dimmerPreview ?: hud.dimmer
                    if (shown > 0f) drawRect(Color.Black, alpha = shown)
                },
                pages = chapters.pages,
                viewer = viewer,
                initialPage = initialPage,
                initialPageOffset = initialPageOffset,
                currentPage = remember(currentPage) { { currentPage.value } },
                navigateTap = { navigation ->
                    if (autoScrolling) actions.setAutoScroll(false)
                    actions.navigate(navigation)
                },
                onLongPress = onLongPress,
                pageMoves = pageMoves,
                actions = actions,
                autoScroll = autoScrolling,
                autoScrollSpeed = hud.autoScrollSpeed,
            )
        }
        if (hud.showPageNumber) {
            ReaderPageNumber(
                visible = !hud.menuOpen,
                chapter = chapter,
                pages = chapters.pages,
                currentPage = currentPage,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        val uriHandler = LocalUriHandler.current
        ReaderTopBar(
            visible = hud.menuOpen,
            mangaTitle = hud.mangaTitle,
            chapterName = chapter.chapter.name,
            onBack = onCloseRequest,
            onOpenInBrowser = chapter.chapter.realUrl?.let { url -> { uriHandler.openUri(url) } },
            incognito = hud.incognito,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        ReaderBottomBar(
            visible = hud.menuOpen,
            chapter = chapter,
            chapters = chapters,
            viewer = viewer,
            hud = hud,
            currentPage = currentPage,
            actions = actions,
            setOrientation = setOrientation,
            onOpenSettings = { settingsOpen = true },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
fun ReaderLayout(
    modifier: Modifier,
    pages: ImmutableList<ReaderItem>,
    viewer: ViewerSettings,
    initialPage: ReaderItem?,
    initialPageOffset: Int,
    currentPage: () -> ReaderItem?,
    navigateTap: (Navigation) -> Unit,
    onLongPress: () -> Unit,
    pageMoves: SharedFlow<PageMove>,
    actions: ReaderPageActions,
    autoScroll: Boolean,
    autoScrollSpeed: Int,
) {
    val loadingModifier = Modifier.widthIn(max = 700.dp)
        .fillMaxWidth()
        .aspectRatio(mangaAspectRatio)
    val navigationViewer = remember(viewer.navigationMode, viewer.tappingInvertMode) {
        ViewerNavigation.of(viewer.navigationMode, viewer.tappingInvertMode)
    }
    val direction = viewer.direction
    val onTap = { position: Offset, size: IntSize ->
        navigateTap(navigationViewer?.getAction(position, size.toSize()) ?: Navigation.MENU)
    }
    if (viewer.continuous) {
        ContinuousReader(
            modifier = modifier.fillMaxSize().readerZoom(pagerAxis = null, onLongPress = onLongPress, onTap = onTap),
            pages = pages,
            direction = direction,
            maxSize = viewer.maxSize,
            padding = viewer.padding,
            initialPage = initialPage,
            initialPageOffset = initialPageOffset,
            loadingModifier = loadingModifier,
            pageContentScale = if (viewer.fitSize) {
                if (direction.isVertical) {
                    ContentScale.FillWidth
                } else {
                    ContentScale.FillHeight
                }
            } else {
                ContentScale.Fit
            },
            pageMoves = pageMoves,
            retry = actions::retry,
            progress = actions::progress,
            updateLastPageReadOffset = actions::updateLastPageReadOffset,
            requestPreloadChapter = actions::requestPreloadChapter,
            autoScroll = autoScroll,
            autoScrollSpeed = autoScrollSpeed,
        )
    } else {
        PagerReader(
            modifier = modifier,
            direction = direction,
            initialPage = initialPage,
            currentPage = currentPage,
            pages = pages,
            loadingModifier = loadingModifier,
            pageContentScale = viewer.imageScale.toContentScale(),
            pageMoves = pageMoves,
            onTap = onTap,
            onLongPress = onLongPress,
            retry = actions::retry,
            progress = actions::progress,
            requestPreloadChapter = actions::requestPreloadChapter,
        )
    }
}

@Composable
fun ReaderImage(
    decode: (suspend () -> ReaderPage.ImageDecodeState)?,
    bitmapInfo: ReaderPage.BitmapInfo?,
    status: ReaderPage.Status,
    error: ReaderFailure?,
    imageModifier: Modifier = Modifier.fillMaxSize(),
    loadingModifier: Modifier = imageModifier,
    contentScale: ContentScale = ContentScale.Fit,
    retry: () -> Unit,
) {
    Crossfade(decode) { callback ->
        val decodeState = produceState<ReaderPage.ImageDecodeState?>(null, callback) {
            if (callback != null) {
                withIOContext {
                    value = callback()
                }
            }
        }
        val decode = decodeState.value
        if (decode != null && decode is ReaderPage.ImageDecodeState.Success) {
            Image(
                bitmap = decode.bitmap,
                modifier = imageModifier,
                contentDescription = null,
                contentScale = contentScale,
                filterQuality = FilterQuality.High,
            )
        } else {
            LoadingScreen(
                status == ReaderPage.Status.QUEUE || status == ReaderPage.Status.WORKING,
                loadingModifier.let { modifier ->
                    if (bitmapInfo != null) {
                        modifier.heightIn(min = with(LocalDensity.current) { bitmapInfo.size.height.toDp() })
                    } else {
                        modifier
                    }
                },
                (error ?: ReaderFailure.Decode.takeIf { decode != null })?.let { stringResource(it.message) },
                error?.detail,
                retry = retry,
            )
        }
    }
}

@Composable
fun ChapterSeparator(
    previousChapter: ReaderChapter?,
    nextChapter: ReaderChapter?,
    requestPreloadChapter: (ReaderChapter) -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(350.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                previousChapter == null && nextChapter != null -> {
                    Text(stringResource(MR.strings.no_previous_chapter))
                }

                previousChapter != null && nextChapter != null -> {
                    ChapterPreload(previousChapter, requestPreloadChapter)
                    Text(stringResource(MR.strings.previous_chapter, previousChapter.chapter.name))
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(MR.strings.next_chapter, nextChapter.chapter.name))
                    ChapterPreload(nextChapter, requestPreloadChapter)
                }

                previousChapter != null && nextChapter == null -> {
                    Text(stringResource(MR.strings.no_next_chapter))
                }
            }
        }
    }
}

@Composable
private fun ChapterPreload(
    chapter: ReaderChapter,
    requestPreloadChapter: (ReaderChapter) -> Unit,
) {
    val state by chapter.stateObserver.collectAsStateWithLifecycle()
    if (state == ReaderChapter.State.Loading || state == ReaderChapter.State.Wait) {
        LaunchedEffect(chapter.stateObserver) {
            requestPreloadChapter(chapter)
        }
        CircularProgressIndicator()
    }
}

@Composable
fun ReaderBackground.toColor(): Color =
    when (this) {
        ReaderBackground.Black -> Color.Black
        ReaderBackground.Gray -> ReaderGray
        ReaderBackground.White -> Color.White
        ReaderBackground.System -> MaterialTheme.colorScheme.background
    }

private val ReaderGray = Color(0xFF202125)

fun ImageScale.toContentScale() =
    when (this) {
        ImageScale.FitScreen -> ContentScale.Fit
        ImageScale.FitHeight -> ContentScale.FillHeight
        ImageScale.FitWidth -> ContentScale.FillWidth
        ImageScale.OriginalSize -> ContentScale.None
        ImageScale.SmartFit -> ContentScale.Fit
        ImageScale.Stretch -> ContentScale.FillBounds
    }

fun interface ReaderIntents {
    fun open(
        context: Context,
        mangaId: Long,
        chapterId: Long,
    ): Intent
}

val LocalReaderIntents =
    staticCompositionLocalOf<ReaderIntents> { throw IllegalStateException("ReaderIntents not provided") }

class ReaderLauncher(
    private val context: Context,
    private val intents: ReaderIntents,
) {
    fun launch(
        chapterId: Long,
        mangaId: Long,
    ) {
        intents.open(context, mangaId, chapterId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            .let(context::startActivity)
    }
}

@Composable
fun rememberReaderLauncher(): ReaderLauncher {
    val context = LocalContext.current
    val intents = LocalReaderIntents.current
    return remember(context, intents) { ReaderLauncher(context, intents) }
}

@Composable
private fun SaveOption(text: String, onClick: () -> Unit) {
    Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge)
}
