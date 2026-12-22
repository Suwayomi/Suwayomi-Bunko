import {
  type Chapter,
  type ChapterListOptions,
  DEFAULT_READER_MODE,
  type ImageSaveTarget,
  type ImageScale,
  type Manga,
  OFFLINE_FALLBACK_MS,
  type ReaderBackground,
  type ReaderModeSettings,
  type ReadingActivity,
} from "../../api/bindings";
import { errorMessage, ipc } from "../../api/ipc";
import { showToast } from "../../components/toast";
import { t } from "../../i18n";
import { store } from "../../state/store";
import { sameValues } from "../../utils/same";
import { Mutex, StateFlow } from "../../utils/state-flow";
import { ChapterLoader } from "./chapter-loader";
import type { MoveTo } from "./model/move-to";
import type { Navigation } from "./model/navigation";
import type { PageMove } from "./model/page-move";
import { ReaderChapter, WAIT, type ReaderChapterState } from "./model/reader-chapter";
import { sameReaderItem, type ReaderItem, type ReaderPageSeparator } from "./model/reader-item";
import type { ReaderPage } from "./model/reader-page";
import { ViewerChapters } from "./model/viewer-chapters";
import { failureMessage, toReaderFailure } from "./reader-failure";
import { readerModeLabel } from "./reader-mode-label";
import { ReaderModeWatch } from "./reader-mode-watch";
import { resumePageIndex } from "./resume-page";
import { onLeaving } from "../../state/leaving";

const NEXT_CHAPTER_PRELOAD = 3;
const NEXT_CHAPTER_PRELOAD_WITHIN = 5;
const AFTER_LEADING_SEPARATOR = 1;

export const POSITION_SETTLE_MS = 800;

function decodeUrlQueryComponent(value: string): string {
  try {
    return decodeURIComponent(value.replace(/\+/g, " "));
  } catch {
    return value;
  }
}

function toast(title: string, detail?: string, ok = true): void {
  showToast({ title, detail: detail ?? null, ok });
}

export function indexOfItem(pages: readonly ReaderItem[], item: ReaderItem | null): number {
  if (!item) return -1;
  const direct = pages.indexOf(item);
  return direct >= 0 ? direct : pages.findIndex((p) => sameReaderItem(p, item));
}

export function openingIndex(pages: readonly ReaderItem[], current: ReaderItem | null): number {
  return Math.max(indexOfItem(pages, current), AFTER_LEADING_SEPARATOR);
}

export class ReaderMenuViewModel {
  readonly manga = new StateFlow<Manga | null>(null);
  private resolveMangaLoaded: () => void = () => {};
  private readonly mangaLoaded = new Promise<void>((resolve) => (this.resolveMangaLoaded = resolve));

  readonly viewerChapters = new StateFlow(new ViewerChapters(null, null, null));
  readonly state = new StateFlow<ReaderChapterState>(WAIT);
  readonly pages = new StateFlow<ReaderItem[]>([]);
  readonly currentPage = new StateFlow<ReaderItem | null>(null);
  readonly currentPageOffset = new StateFlow(0);
  readonly readerSession = new StateFlow(0);
  readonly readerSettingsMenuOpen = new StateFlow(false);
  readonly autoScroll = new StateFlow(false);
  readonly readerMode: StateFlow<string>;
  readonly readerModeSettings: StateFlow<ReaderModeSettings | null>;

  private menuTarget: number | null = null;
  private readonly pageListeners = new Set<(move: PageMove) => void>();
  private readonly loader = new ChapterLoader();
  private readonly chapterSwitch = new Mutex();
  private readonly modeWatch: ReaderModeWatch;
  private readonly disposers: Array<() => void> = [];
  private chapterStateFollow: (() => void) | null = null;
  private resumeFollow: (() => void) | null = null;
  private disposed = false;
  private progressTimer = 0;

  readonly mangaId: number;
  readonly chapterId: number;
  constructor(
    mangaId: number,
    chapterId: number,
  ) {
    this.mangaId = mangaId;
    this.chapterId = chapterId;
    this.readerMode = new StateFlow(this.resolveReaderMode());
    this.modeWatch = new ReaderModeWatch(this.readerMode);
    this.readerModeSettings = this.modeWatch.settings;
    this.disposers.push(
      this.manga.subscribe(() => (this.readerMode.value = this.resolveReaderMode())),
      store.select((s) => [s.settings.reader_mode, s.settings.reader_modes] as const, () => (this.readerMode.value = this.resolveReaderMode())),
      () => this.modeWatch.dispose(),
      this.followPages(),
      this.followCurrentPage(),
      this.followReaderChapter(),
      this.followDiscordPresence(),
      onLeaving(() => this.progressTimer !== 0 && this.sendProgress()),
    );
    this.init();
  }

  get mangaTitle(): string {
    return this.manga.value?.title ?? "";
  }

  get sourceMissing(): boolean {
    const manga = this.manga.value;
    return manga !== null && manga.source === null;
  }

  get readerModes(): string[] {
    return store.state.settings.reader_modes;
  }

  get previousChapter(): ReaderChapter | null {
    return this.viewerChapters.value.prevChapter;
  }

  get chapter(): ReaderChapter | null {
    return this.viewerChapters.value.currChapter;
  }

  get nextChapter(): ReaderChapter | null {
    return this.viewerChapters.value.nextChapter;
  }

  private get storedReaderMode(): string | null {
    const stored = this.manga.value?.meta.bunko_reader_mode;
    const mode = stored ? decodeUrlQueryComponent(stored) : null;
    return mode && this.readerModes.includes(mode) ? mode : null;
  }

  private resolveReaderMode(): string {
    const stored = this.storedReaderMode;
    return stored && stored !== DEFAULT_READER_MODE ? stored : store.state.settings.reader_mode;
  }

  get seriesReaderMode(): string {
    return this.storedReaderMode ?? DEFAULT_READER_MODE;
  }

  onPageMove(listener: (move: PageMove) => void): () => void {
    this.pageListeners.add(listener);
    return () => this.pageListeners.delete(listener);
  }

  private emitPageMove(move: PageMove): void {
    for (const listener of [...this.pageListeners]) listener(move);
  }

  private followPages(): () => void {
    let unfollow: Array<() => void> = [];
    let separators: ReaderPageSeparator[] = [];
    const separator = (previousChapter: ReaderChapter | null, nextChapter: ReaderChapter | null): ReaderPageSeparator =>
      separators.find((s) => s.previousChapter === previousChapter && s.nextChapter === nextChapter) ?? { kind: "separator", previousChapter, nextChapter };
    const recompute = () => {
      const chapters = this.viewerChapters.value;
      const loaded = (chapter: ReaderChapter | null): ReaderPage[] => {
        const state = chapter?.pages.value;
        return state?.kind === "Success" ? state.pages : [];
      };
      separators = [separator(chapters.prevChapter, chapters.currChapter), separator(chapters.currChapter, chapters.nextChapter)];
      this.pages.value = [...loaded(chapters.prevChapter), separators[0], ...loaded(chapters.currChapter), separators[1], ...loaded(chapters.nextChapter)];
    };
    const stop = this.viewerChapters.collect((chapters) => {
      for (const u of unfollow) u();
      unfollow = [chapters.prevChapter, chapters.currChapter, chapters.nextChapter]
        .filter((c): c is ReaderChapter => c !== null)
        .map((c) => c.pages.subscribe(recompute));
      recompute();
    });
    return () => {
      stop();
      for (const u of unfollow) u();
    };
  }

  private followCurrentPage(): () => void {
    let lastChapter: ReaderChapter | null = null;
    return this.currentPage.subscribe((item) => {
      if (item?.kind === "separator") this.loadPageBefore(item);
      if (item?.kind !== "page") return;
      item.chapter.pageLoader?.loadPage(item);
      this.scheduleProgress();
      if (item.chapter === this.viewerChapters.value.currChapter) this.onCurrentChapterPage(item);
      if (item.chapter === lastChapter) return;
      lastChapter = item.chapter;
      void this.followChapter(item.chapter)
        .catch(() => false)
        .then((followed) => {
          const current = this.currentPage.value;
          if (followed && current?.kind === "page" && current.chapter === this.viewerChapters.value.currChapter) this.onCurrentChapterPage(current);
        });
    });
  }

  private loadPageBefore(separator: ReaderPageSeparator): void {
    const state = separator.previousChapter?.pages.value;
    if (state?.kind === "Success") separator.previousChapter?.pageLoader?.loadPage(state.pages[state.pages.length - 1]);
  }

  init(): void {
    void this.initManga(this.mangaId).catch(() => undefined);
    void this.chapterSwitch.withLock(() => this.initChapters(this.mangaId, this.chapterId)).catch(() => undefined);
  }

  reload(): void {
    void this.initManga(this.mangaId).catch(() => undefined);
    void this.chapterSwitch.withLock(async () => {
      if (this.disposed) return;
      const chapterId = this.menuTarget ?? this.chapter?.chapter.id ?? this.chapterId;
      try {
        this.menuTarget = chapterId;
        this.state.value = WAIT;
        const { prevChapter, nextChapter } = this.viewerChapters.value;
        if (prevChapter?.chapter.id === chapterId) {
          prevChapter.recycle();
          this.viewerChapters.update((c) => c.copy({ prevChapter: null }));
        }
        if (nextChapter?.chapter.id === chapterId) {
          nextChapter.recycle();
          this.viewerChapters.update((c) => c.copy({ nextChapter: null }));
        }
        await this.initChapters(this.mangaId, chapterId, true);
      } catch (err) {
        this.menuTarget = null;
        this.state.value = { kind: "Error", error: err };
      }
    });
  }

  private onCurrentChapterPage(page: ReaderPage): void {
    const state = page.chapter.pages.value;
    if (state.kind !== "Success") return;
    const pageCount = state.pages.length;
    if (page.index2 + 1 >= pageCount) this.markChapterRead(page.chapter);
    const next = this.viewerChapters.value.nextChapter;
    if (next && page.index2 + 1 >= Math.max(pageCount - NEXT_CHAPTER_PRELOAD_WITHIN, 1)) this.requestPreloadChapter(next);
  }

  private followChapter(target: ReaderChapter): Promise<boolean> {
    return this.chapterSwitch.withLock(async () => {
      const chapters = this.viewerChapters.value;
      const moveTo = chapters.directionOf(target);
      if (!moveTo) return false;
      if (moveTo === "Next" && chapters.currChapter) this.markChapterRead(chapters.currChapter);
      this.viewerChapters.value = chapters.move(moveTo);
      await this.initChapters(this.mangaId, target.chapter.id, false);
      return true;
    });
  }

  navigate(region: Navigation): void {
    const direction = this.readerModeSettings.value?.direction ?? "Down";
    let moveTo: MoveTo | null;
    switch (region) {
      case "MENU":
        this.setReaderSettingsMenuOpen(!this.readerSettingsMenuOpen.value);
        moveTo = null;
        break;
      case "NEXT":
        moveTo = "Next";
        break;
      case "PREV":
        moveTo = "Previous";
        break;
      case "RIGHT":
        moveTo = direction === "Left" ? "Previous" : "Next";
        break;
      case "LEFT":
        moveTo = direction === "Left" ? "Next" : "Previous";
        break;
      case "DOWN":
        moveTo = direction === "Up" ? "Previous" : "Next";
        break;
      case "UP":
        moveTo = direction === "Up" ? "Next" : "Previous";
        break;
    }
    if (moveTo) this.emitPageMove({ kind: "direction", moveTo });
  }

  navigateTo(page: number): void {
    const item = this.pages.value[page];
    if (item) this.emitPageMove({ kind: "page", page: item });
  }

  progress(page: ReaderItem): void {
    if (this.menuTarget !== null) {
      if (page.kind !== "page" || page.chapter.chapter.id !== this.menuTarget) return;
      this.menuTarget = null;
    }
    this.currentPage.value = page;
  }

  retry(page: ReaderPage): void {
    page.chapter.pageLoader?.retryPage(page);
  }

  setMangaReaderMode(mode: string): void {
    const label = mode === DEFAULT_READER_MODE ? t("Default") : readerModeLabel(mode);
    toast(t("Reader mode: {mode}", { mode: label }));
    void (async () => {
      try {
        await ipc.setMangaReaderMode(this.mangaId, mode);
      } catch (err) {
        toast(failureMessage(toReaderFailure(err)), undefined, false);
      }
      await this.initManga(this.mangaId);
    })();
  }

  setReaderSettingsMenuOpen(open: boolean): void {
    this.readerSettingsMenuOpen.value = open;
  }

  movePrevChapter(): void {
    this.moveChapter("Previous");
  }

  moveNextChapter(): void {
    this.moveChapter("Next");
  }

  private moveChapter(moveTo: MoveTo): void {
    void this.chapterSwitch.withLock(async () => {
      const chapters = this.viewerChapters.value;
      const target = chapters.neighbour(moveTo);
      if (!target) return;
      try {
        this.menuTarget = target.chapter.id;
        this.state.value = WAIT;
        chapters.currChapter?.pageLoader?.cancelPending();
        this.sendProgress();
        this.viewerChapters.value = chapters.move(moveTo);
        await this.initChapters(this.mangaId, target.chapter.id, true);
      } catch (err) {
        this.menuTarget = null;
        this.state.value = { kind: "Error", error: err };
      }
    });
  }

  private async initManga(mangaId: number): Promise<void> {
    const manga = await ipc.getManga(mangaId).catch(() => null);
    if (manga) this.manga.value = manga;
    this.resolveMangaLoaded();
  }

  private async chapterOptions(): Promise<ChapterListOptions | null> {
    let timer = 0;
    await Promise.race([this.mangaLoaded, new Promise((resolve) => (timer = window.setTimeout(resolve, OFFLINE_FALLBACK_MS)))]);
    window.clearTimeout(timer);
    return this.manga.value?.meta.chapter_options ?? null;
  }

  private async fetchChapters(mangaId: number, chapterId: number): Promise<Chapter[] | null> {
    try {
      return await ipc.getReaderChapters(mangaId, chapterId);
    } catch (err) {
      this.menuTarget = null;
      this.state.value = { kind: "Error", error: err };
      return null;
    }
  }

  private async initChapters(mangaId: number, chapterId: number, fromMenuButton = true): Promise<void> {
    const chapters = await this.fetchChapters(mangaId, chapterId);
    if (!chapters || this.disposed) return;
    const current = this.viewerChapters.value.currChapter;
    const found = chapters.find((c) => c.id === chapterId);
    const chapter = (!fromMenuButton && current?.chapter.id === chapterId ? current : null) ?? (found ? new ReaderChapter(found) : null);
    if (!chapter) {
      this.menuTarget = null;
      this.state.value = { kind: "Error", error: new Error(t("Chapter {id} not found", { id: chapterId })) };
      return;
    }
    const pages = this.loader.loadChapter(chapter);
    this.viewerChapters.update((c) => c.copy({ currChapter: chapter }));
    if (current && current !== chapter) current.recycle();

    const options = await this.chapterOptions();
    if (this.disposed) return;
    const neighbours = await ipc.readerNeighbours(mangaId, chapter.chapter.id, options).catch(() => ({ previous: null, next: null }));
    const byId = (id: number | null) => (id === null ? null : (chapters.find((c) => c.id === id) ?? null));
    if (this.viewerChapters.value.nextChapter === null) {
      const next = byId(neighbours.next);
      this.viewerChapters.update((c) => c.copy({ nextChapter: next ? new ReaderChapter(next) : null }));
    }
    if (this.viewerChapters.value.prevChapter === null) {
      const prev = byId(neighbours.previous);
      this.viewerChapters.update((c) => c.copy({ prevChapter: prev ? new ReaderChapter(prev) : null }));
    }

    if (fromMenuButton) {
      this.chapterStateFollow?.();
      this.chapterStateFollow = chapter.state.collect((state) => {
        if (state.kind === "Error" && this.menuTarget === chapter.chapter.id) this.menuTarget = null;
        this.state.value = state;
      });
      this.resumeFollow?.();
      let resumed = false;
      this.resumeFollow = pages.collect((state) => {
        if (resumed || state.kind !== "Success" || chapter.isRecycled) return;
        resumed = true;
        const pageList = state.pages;
        const resumeIndex = resumePageIndex(chapter.chapter.last_page_read, pageList.length);
        this.currentPageOffset.value = resumeIndex > 0 ? chapter.chapter.meta.bunko_page_offset : 0;
        const page = pageList[resumeIndex];
        this.currentPage.value = page;
        chapter.pageLoader?.loadPage(page);
        this.readerSession.update((n) => n + 1);
      });
    }
  }

  requestPreloadChapter(chapter: ReaderChapter): void {
    if (chapter.isRecycled) return;
    const state = chapter.state.value.kind;
    if (state !== "Wait" && state !== "Error") return;
    const pages = this.loader.loadChapter(chapter);
    let preloaded = false;
    const stop = pages.collect((s) => {
      if (preloaded || s.kind !== "Success") return;
      preloaded = true;
      queueMicrotask(() => stop());
      chapter.pageLoader?.preloadFirstPages(NEXT_CHAPTER_PRELOAD);
    });
  }

  private markChapterRead(chapter: ReaderChapter): void {
    void ipc.progressMarkRead(chapter.chapter.id, chapter.chapter.manga_id);
  }

  private scheduleProgress(): void {
    window.clearTimeout(this.progressTimer);
    this.progressTimer = window.setTimeout(() => this.sendProgress(), POSITION_SETTLE_MS);
  }

  private sendProgress(): void {
    window.clearTimeout(this.progressTimer);
    this.progressTimer = 0;
    const page = this.currentPage.value;
    if (page?.kind !== "page") return;
    void ipc.progressLastPageRead(page.chapter.chapter.id, page.chapter.chapter.manga_id, page.index2);
  }

  updateLastPageReadOffset(offset: number): void {
    const page = this.currentPage.value;
    if (page?.kind !== "page") return;
    void ipc.progressPageOffset(page.chapter.chapter.id, page.chapter.chapter.manga_id, Math.round(offset));
  }

  get imageSaveTarget(): ImageSaveTarget {
    return store.state.settings.reader_image_save_target;
  }

  savePage(page: ReaderPage, target: ImageSaveTarget, remember = false): void {
    if (remember) void store.patchSettings({ reader_image_save_target: target });
    void (async () => {
      if (target === "Server") {
        try {
          await ipc.queueChapterDownload(page.chapter.chapter.id);
          toast(t("Chapter queued on server"));
        } catch (err) {
          toast(failureMessage(toReaderFailure(err)), undefined, false);
        }
        return;
      }
      try {
        const saved = await ipc.savePage(page.url, this.mangaTitle, page.chapter.chapter.name, page.index2);
        toast(t("Image saved"), saved);
      } catch (err) {
        toast(t("Couldn't save the image"), errorMessage(err), false);
      }
    })();
  }

  setImageScale(scale: ImageScale): void {
    const mode = this.readerMode.value;
    const all = store.state.settings.reader_mode_preferences;
    void store.patchSettings({ reader_mode_preferences: { ...all, [mode]: { ...(all[mode] ?? {}), image_scale: scale } } });
  }

  setBackground(background: ReaderBackground): void {
    void store.patchSettings({ reader_background: background });
  }

  setAutoScroll(enabled: boolean): void {
    this.autoScroll.value = enabled;
  }

  private followDiscordPresence(): () => void {
    const readingSince = Date.now();
    let shown: ReadingActivity | null = null;
    const update = () => {
      const manga = this.manga.value;
      const chapter = this.viewerChapters.value.currChapter?.chapter;
      if (!manga || !chapter) return;
      const activity: ReadingActivity = { manga_id: manga.id, manga_title: manga.title, chapter_name: chapter.name, chapter_number: chapter.chapter_number ?? -1, started_at: readingSince };
      if (sameValues(shown, activity)) return;
      shown = activity;
      void ipc.setDiscordReading(activity);
    };
    const subscriptions = [this.manga.subscribe(update), this.viewerChapters.subscribe(update)];
    return () => {
      subscriptions.forEach((unsubscribe) => unsubscribe());
      void ipc.setDiscordReading(null);
    };
  }

  private followReaderChapter(): () => void {
    let shown: number | null = null;
    return this.viewerChapters.collect((chapters) => {
      const id = chapters.currChapter?.chapter.id ?? null;
      if (id === null || id === shown) return;
      shown = id;
      void ipc.setReaderChapter(id);
    });
  }

  dispose(): void {
    if (this.disposed) return;
    this.sendProgress();
    void ipc.readerClosed();
    this.disposed = true;
    this.chapterStateFollow?.();
    this.resumeFollow?.();
    for (const dispose of this.disposers) dispose();
    this.viewerChapters.value.recycle();
    this.pageListeners.clear();
  }
}
