import {
  type Category,
  type Chapter,
  type ChapterDisplay,
  type ChapterListOptions,
  type ChapterListView,
  type ChapterSort,
  DEFAULT_CATEGORY_ID,
  DEFAULT_SETTINGS,
  type DownloadQueueItem,
  type FilterState,
  type Manga,
  type OfflineState,
} from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { type OfflineEntry, removeOffline, saveOffline, savedKey } from "../../state/offline-chapters";
import { store } from "../../state/store";
import { stillOnServer } from "../../state/server-scope";
import { distinctUnread } from "./distinct-unread";
import { MangaTracking } from "./tracking/manga-tracking";
import { errorToast } from "../../components/connection-error";
import { SelectionModel } from "../../components/selection";
import { createCategoryOrToast } from "../../components/category-select-dialog";
import { ReloadQueue } from "../../utils/reload-queue";

export type ChapterOptions = Required<ChapterListOptions>;

export type ChapterDownloadState = "NotDownloaded" | "Downloading" | "Downloaded";

const DOWNLOAD_RELOAD_DELAY_MS = 1500;

const RELOAD_DELAY_MS = 250;

export type MangaPart = "manga" | "chapters" | "selection" | "progress" | "tracking" | "refreshing";

type LocalOptions = { kind: "stored" } | { kind: "follow-default" } | { kind: "custom"; options: ChapterOptions };

const OPTIONS_SAVE_DELAY_MS = 400;

function withDefaults(options: ChapterListOptions | null | undefined): ChapterOptions {
  const merged = { ...DEFAULT_SETTINGS.chapter_list_defaults, ...options };
  return { ...merged, excludedScanlators: [...merged.excludedScanlators] };
}

function sameOptions(a: ChapterOptions, b: ChapterOptions): boolean {
  const scanlators = (o: ChapterOptions) => [...o.excludedScanlators].sort().join("\u0000");
  return (
    a.unread === b.unread &&
    a.downloaded === b.downloaded &&
    a.bookmarked === b.bookmarked &&
    a.sort === b.sort &&
    a.descending === b.descending &&
    a.display === b.display &&
    scanlators(a) === scanlators(b)
  );
}


export class MangaScreenViewModel {
  manga: Manga | null = null;
  chapters: Chapter[] = [];
  view: ChapterListView = { visible: [], scanlators: [], missing_chapter_count: 0 };
  categories: Category[] = [];
  mangaCategories: Category[] = [];
  isLoading = true;
  loadingChapters = true;
  isRefreshing = false;
  mangaError: unknown = null;
  readonly selection = new SelectionModel(
    () => this.displayedIds,
    () => this.changed("selection"),
  );
  private local: LocalOptions = { kind: "stored" };
  private saveTimer = 0;
  private savePending = false;
  private readonly sameServer = stillOnServer();
  private favoriteToggle: Promise<void> | null = null;
  private viewRequest = 0;
  private downloading = new Map<number, DownloadQueueItem>();
  private readonly stopped = new Set<number>();
  private downloadReloadTimer = 0;
  private offline: ReadonlyMap<number, OfflineEntry> = new Map();
  private offlineSaved = "";
  private readonly listeners = new Set<(part: MangaPart) => void>();
  private readonly reloads = new ReloadQueue<true>(RELOAD_DELAY_MS, () => this.reload());
  private displayed: { chapters: Chapter[]; view: ChapterListView; list: Chapter[] } | null = null;

  readonly mangaId: number;
  constructor(mangaId: number) {
    this.mangaId = mangaId;
    this.tracking = new MangaTracking(mangaId, errorToast);
    this.unsubscribeTracking = this.tracking.state.subscribe(() => this.changed("tracking"));
  }

  subscribe(listener: (part: MangaPart) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private changed(...parts: MangaPart[]): void {
    for (const listener of this.listeners) for (const part of parts) listener(part);
  }

  get chapterDefaults(): ChapterOptions {
    return withDefaults(store.state.settings.chapter_list_defaults);
  }

  get chapterOptions(): ChapterOptions {
    switch (this.local.kind) {
      case "stored":
        return this.manga?.meta.chapter_options ? withDefaults(this.manga.meta.chapter_options) : this.chapterDefaults;
      case "follow-default":
        return this.chapterDefaults;
      case "custom":
        return this.local.options;
    }
  }

  get chapterOptionsCustomised(): boolean {
    return !sameOptions(this.chapterOptions, this.chapterDefaults);
  }

  get displayChapters(): Chapter[] {
    const last = this.displayed;
    if (last && last.chapters === this.chapters && last.view === this.view) return last.list;
    const byId = new Map(this.chapters.map((c) => [c.id, c]));
    const list = this.view.visible.map((id) => byId.get(id)).filter((c): c is Chapter => c !== undefined);
    this.displayed = { chapters: this.chapters, view: this.view, list };
    return list;
  }

  private readableChapters(): Chapter[] {
    const excluded = new Set(this.chapterOptions.excludedScanlators);
    return this.chapters.filter((c) => !excluded.has(c.scanlator?.trim() ?? ""));
  }

  get resumeChapter(): Chapter | null {
    let best: Chapter | null = null;
    for (const c of this.readableChapters()) if (!c.read && (best === null || c.index < best.index)) best = c;
    return best;
  }

  get hasStarted(): boolean {
    return this.chapters.some((c) => c.read || c.last_page_read > 0);
  }

  downloadState(chapter: Chapter): ChapterDownloadState {
    if (this.downloading.has(chapter.id)) return "Downloading";
    return chapter.downloaded ? "Downloaded" : "NotDownloaded";
  }

  downloadItem(chapterId: number): DownloadQueueItem | undefined {
    return this.downloading.get(chapterId);
  }

  downloadsChanged(items: DownloadQueueItem[]): void {
    if (items.length === 0 && this.downloading.size === 0) return;
    const next = new Map(items.map((d) => [d.chapter.id, d]));
    const left = [...this.downloading.keys()].filter((id) => !next.has(id));
    const reshaped = left.length > 0 || items.some((d) => this.downloading.get(d.chapter.id)?.state !== d.state);
    this.downloading = next;
    if (!reshaped) return this.changed("progress");
    if (left.length === 0) return this.changed("chapters");
    const finished = left.filter((id) => !this.stopped.has(id));
    for (const id of left) this.stopped.delete(id);
    this.editChapters(finished, (c) => ({ ...c, downloaded: true }));
    this.changed("chapters");
    window.clearTimeout(this.downloadReloadTimer);
    this.downloadReloadTimer = window.setTimeout(() => void this.loadChapters(), DOWNLOAD_RELOAD_DELAY_MS);
  }

  offlineState(chapterId: number): OfflineState | null {
    return this.offline.get(chapterId)?.state ?? null;
  }

  offlineChanged(states: ReadonlyMap<number, OfflineEntry>): void {
    this.offline = states;
    const saved = savedKey(states);
    if (saved !== this.offlineSaved) {
      this.offlineSaved = saved;
      if (this.chapterOptions.downloaded !== "IGNORED") return void this.updateView();
    }
    this.changed("chapters");
  }

  saveOffline(id: number | null): void {
    const picked = this.pickedChapters(id);
    if (id === null) this.clearSelection();
    this.saveToDevice(picked);
  }

  removeOffline(id: number | null): void {
    const picked = this.pickedChapters(id);
    if (id === null) this.clearSelection();
    if (picked.length > 0) removeOffline(picked).catch(errorToast);
  }

  saveUnreadOffline(count: number | null): void {
    const fresh = distinctUnread(this.readableChapters()).filter((c) => !this.offline.has(c.id));
    this.saveToDevice(count === null ? fresh : fresh.slice(0, count));
  }

  private saveToDevice(chapters: Chapter[]): void {
    if (chapters.length > 0) saveOffline(this.mangaId, [...chapters].sort((a, b) => a.index - b.index)).catch(errorToast);
  }

  private pickedChapters(id: number | null): Chapter[] {
    const ids = new Set(this.pickedIds(id));
    return this.chapters.filter((c) => ids.has(c.id));
  }

  downloadChapter(chapterId: number): void {
    ipc.queueChapterDownload(chapterId).catch(errorToast);
  }

  stopDownloadingChapter(chapterId: number): void {
    this.stopped.add(chapterId);
    ipc.stopChapterDownload(chapterId).catch((err) => {
      this.stopped.delete(chapterId);
      errorToast(err);
    });
  }

  deleteDownload(id: number | null): void {
    const ids = this.pickedIds(id).filter((each) => this.chapters.find((c) => c.id === each)?.downloaded);
    if (id === null) this.clearSelection();
    if (ids.length === 0) return;
    this.editChapters(ids, (c) => ({ ...c, downloaded: false }));
    this.changed("chapters");
    ipc.deleteChapterDownloads(ids, [this.mangaId]).then(
      () => this.updateView(),
      (err) => {
        errorToast(err);
        void this.loadChapters();
      },
    );
  }

  downloadChapters(): void {
    const ids = [...this.selection.ids];
    this.clearSelection();
    this.download(ids);
  }

  private notDownloaded(chapters: Chapter[]): Chapter[] {
    return chapters.filter((c) => this.downloadState(c) === "NotDownloaded");
  }

  private inReadingOrder(chapters: Chapter[]): number[] {
    return [...chapters].sort((a, b) => a.index - b.index).map((c) => c.id);
  }

  downloadNext(count: number): void {
    this.download(this.inReadingOrder(this.notDownloaded(this.readableChapters()).filter((c) => !c.read).slice(-count)));
  }

  downloadUnread(): void {
    this.download(this.inReadingOrder(this.notDownloaded(this.readableChapters()).filter((c) => !c.read)));
  }

  downloadAll(): void {
    this.download(this.inReadingOrder(this.notDownloaded(this.chapters)));
  }

  private download(ids: number[]): void {
    if (ids.length === 0) return;
    ipc.batchChapterDownload(ids).catch(errorToast);
  }

  get selectedChapters(): Chapter[] {
    return this.chapters.filter((c) => this.selection.has(c.id));
  }

  get inActionMode(): boolean {
    return this.selection.active;
  }

  readonly tracking: MangaTracking;
  private readonly unsubscribeTracking: () => void;

  start(): void {
    void this.tracking.load();
    void this.reload();
    void this.loadCategories();
  }

  mangaChanged(): void {
    this.reloads.add(true);
  }

  private async reload(): Promise<void> {
    await Promise.all([this.fetchManga(), this.fetchChapters()]);
    await this.updateView();
  }

  async loadManga(): Promise<void> {
    await this.fetchManga();
    await this.updateView();
  }

  async loadChapters(): Promise<void> {
    await this.fetchChapters();
    await this.updateView();
  }

  private async fetchManga(): Promise<void> {
    try {
      this.manga = await ipc.getManga(this.mangaId);
      this.mangaError = null;
      if (!this.manga.initialized && !this.isRefreshing && !this.autoRefreshed) {
        this.autoRefreshed = true;
        void this.refreshManga();
      }
      void this.checkSourceMissing(this.manga);
    } catch (err) {
      if (this.manga) errorToast(err);
      else this.mangaError = err;
    }
    this.isLoading = false;
    this.changed("manga");
  }

  private async fetchChapters(): Promise<void> {
    try {
      this.updateChapters(await ipc.getChapters(this.mangaId));
    } catch (err) {
      errorToast(err);
    }
    this.loadingChapters = false;
  }

  private async loadCategories(): Promise<void> {
    try {
      const [all, mine] = await Promise.all([ipc.getCategories(), ipc.getMangaCategories(this.mangaId)]);
      this.categories = all.filter((c) => c.id !== DEFAULT_CATEGORY_ID);
      this.mangaCategories = mine;
    } catch (err) {
      errorToast(err);
    }
  }

  private updateChapters(chapters: Chapter[]): void {
    this.chapters = [...chapters].sort((a, b) => b.index - a.index);
    const ids = new Set(this.chapters.map((c) => c.id));
    const picked = this.selection.ids;
    this.selection.retain(ids);
    if (this.selection.ids !== picked) this.changed("selection");
  }

  async updateView(): Promise<void> {
    const request = ++this.viewRequest;
    try {
      const view = await ipc.chapterListView(this.mangaId, this.chapterOptions);
      if (request !== this.viewRequest) return;
      this.view = view;
    } catch (err) {
      errorToast(err);
    }
    this.changed("chapters");
  }

  async refreshManga(): Promise<void> {
    if (this.isRefreshing) return;
    this.isRefreshing = true;
    this.changed("refreshing");
    const manga = ipc.refreshManga(this.mangaId).then(
      (manga) => void (this.manga = manga),
      (err) => errorToast(err),
    );
    const chapters = ipc.refreshChapters(this.mangaId).then(
      (chapters) => void (chapters.length > 0 && this.updateChapters(chapters)),
      (err) => errorToast(err),
    );
    await Promise.all([manga, chapters]);
    this.isRefreshing = false;
    this.changed("refreshing", "manga");
    await this.updateView();
  }

  toggleFavorite(): void {
    if (this.favoriteToggle || !this.manga) return;
    const manga = this.manga;
    this.favoriteToggle = (async () => {
      if (manga.in_library) {
        this.manga = { ...manga, in_library: false };
        this.changed("manga");
        try {
          await ipc.removeMangaFromLibrary([manga.id]);
        } catch (err) {
          this.manga = manga;
          errorToast(err);
        }
      } else {
        const duplicates = await ipc.getDuplicateLibraryManga(manga.id, manga.title).catch(() => []);
        if (duplicates.length === 0) await this.chooseCategoriesOrAdd();
        else this.showDuplicates?.(duplicates);
      }
    })().finally(() => {
      this.favoriteToggle = null;
      this.changed("manga");
    });
  }

  chooseCategories: (() => void) | null = null;
  showDuplicates: ((duplicates: Manga[]) => void) | null = null;
  promptSourceMissing: (() => void) | null = null;
  private sourceMissingChecked = false;
  private autoRefreshed = false;

  addAnyway(): void {
    void this.chooseCategoriesOrAdd();
  }

  private async chooseCategoriesOrAdd(): Promise<void> {
    if (this.categories.length === 0) await this.addFavorite([], []);
    else this.chooseCategories?.();
  }

  private async checkSourceMissing(manga: Manga): Promise<void> {
    if (this.sourceMissingChecked || manga.source != null || !manga.in_library) return;
    this.sourceMissingChecked = true;
    const sources = await ipc.getSourceList().catch(() => null);
    if (sources && !sources.some((s) => s.id === manga.source_id) && this.manga?.in_library) this.promptSourceMissing?.();
  }

  async addFavorite(chosen: Category[], old: Category[]): Promise<void> {
    const manga = this.manga;
    if (!manga) return;
    const has = (list: Category[], c: Category) => list.some((x) => x.id === c.id);
    const remove = manga.in_library ? (old.length === 0 ? [DEFAULT_CATEGORY_ID] : old.filter((c) => !has(chosen, c)).map((c) => c.id)) : [];
    if (!manga.in_library) {
      this.manga = { ...manga, in_library: true };
      this.changed("manga");
      try {
        await ipc.addMangaToLibrary(manga.id);
      } catch (err) {
        this.manga = manga;
        this.changed("manga");
        errorToast(err);
        return;
      }
    }
    const add = chosen.length === 0 ? [DEFAULT_CATEGORY_ID] : chosen.filter((c) => !has(old, c)).map((c) => c.id);
    try {
      await ipc.setMangaCategories([manga.id], add, remove);
      this.mangaCategories = await ipc.getMangaCategories(manga.id);
    } catch (err) {
      errorToast(err);
    }
    this.changed("manga");
  }

  private pickedIds(id: number | null): number[] {
    return id !== null ? [id] : [...this.selection.ids];
  }

  private editChapters(ids: number[], change: (c: Chapter) => Chapter): void {
    const set = new Set(ids);
    this.chapters = this.chapters.map((c) => (set.has(c.id) ? change(c) : c));
  }

  private update(ids: number[], patch: { read?: boolean; bookmarked?: boolean }): void {
    if (!this.manga || ids.length === 0) return;
    this.editChapters(ids, (c) => ({ ...c, ...patch }));
    this.clearSelection();
    this.changed("chapters");
    ipc.updateChapters(ids, [this.mangaId], { read: patch.read ?? null, bookmarked: patch.bookmarked ?? null, last_page_read: null }).then(
      () => this.updateView(),
      (err) => {
        errorToast(err);
        void this.loadChapters();
      },
    );
  }

  markRead(id: number | null): void {
    this.update(this.pickedIds(id), { read: true });
  }

  markUnread(id: number | null): void {
    this.update(this.pickedIds(id), { read: false });
  }

  bookmarkChapter(id: number | null): void {
    this.update(this.pickedIds(id), { bookmarked: true });
  }

  unBookmarkChapter(id: number | null): void {
    this.update(this.pickedIds(id), { bookmarked: false });
  }

  markPreviousRead(index: number): void {
    this.update(
      this.chapters.filter((c) => c.index <= index).map((c) => c.id),
      { read: true },
    );
  }

  private get displayedIds(): number[] {
    return this.view.visible;
  }

  createCategory(name: string): Promise<Category | null> {
    return createCategoryOrToast(name, (category) => (this.categories = [...this.categories, category]));
  }

  longPressChapter(id: number): void {
    this.selection.extend(id);
  }

  clearSelection(): void {
    this.selection.clear();
  }

  private editOptions(change: (o: ChapterOptions) => ChapterOptions): void {
    this.setLocal({ kind: "custom", options: change(this.chapterOptions) });
  }

  private setLocal(local: LocalOptions): void {
    this.local = local;
    void this.updateView();
    window.clearTimeout(this.saveTimer);
    this.savePending = true;
    this.saveTimer = window.setTimeout(() => this.saveOptions(), OPTIONS_SAVE_DELAY_MS);
  }

  setUnreadFilter(state: FilterState): void {
    this.editOptions((o) => ({ ...o, unread: state }));
  }

  setDownloadedFilter(state: FilterState): void {
    this.editOptions((o) => ({ ...o, downloaded: state }));
  }

  setBookmarkedFilter(state: FilterState): void {
    this.editOptions((o) => ({ ...o, bookmarked: state }));
  }

  setScanlatorShown(scanlator: string, shown: boolean): void {
    this.editOptions((o) => ({
      ...o,
      excludedScanlators: shown ? o.excludedScanlators.filter((s) => s !== scanlator) : [...o.excludedScanlators, scanlator],
    }));
  }

  showAllScanlators(): void {
    this.editOptions((o) => ({ ...o, excludedScanlators: [] }));
  }

  setSort(sort: ChapterSort): void {
    this.editOptions((o) => (o.sort === sort ? { ...o, descending: !o.descending } : { ...o, sort }));
  }

  setDisplay(display: ChapterDisplay): void {
    this.editOptions((o) => ({ ...o, display }));
  }

  setOptionsAsDefault(): void {
    const defaults = { ...this.chapterOptions, excludedScanlators: [] };
    void store.patchSettings({ chapter_list_defaults: defaults });
    this.changed("chapters");
  }

  resetOptions(): void {
    this.setLocal({ kind: "follow-default" });
  }

  private saveOptions(): void {
    if (!this.savePending || this.local.kind === "stored" || !this.sameServer()) return;
    this.savePending = false;
    const options = this.local.kind === "custom" ? this.local.options : null;
    ipc.setChapterListOptions(this.mangaId, options).catch(errorToast);
  }

  dispose(): void {
    window.clearTimeout(this.saveTimer);
    window.clearTimeout(this.downloadReloadTimer);
    this.reloads.stop();
    this.saveOptions();
    this.unsubscribeTracking();
    this.listeners.clear();
  }
}
