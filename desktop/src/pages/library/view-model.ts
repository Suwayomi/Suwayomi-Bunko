import { type Category, type Chapter, type LibraryChanged, type Manga } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { createCategoryOrToast } from "../../components/category-select-dialog";
import { errorToast } from "../../components/connection-error";
import { SelectionModel } from "../../components/selection";
import { showToast } from "../../components/toast";
import { t } from "../../i18n";
import { offlineStates, removeOffline, savedKey } from "../../state/offline-chapters";
import { onLibraryChanged } from "../../state/server-listeners";
import { serverScope, stillOnServer } from "../../state/server-scope";
import { store } from "../../state/store";
import { ReloadQueue } from "../../utils/reload-queue";
import { mangaCover } from "../manga/components/cover-accent";
import { libraryBatchActions } from "./library-batch-actions";
import { libraryResume } from "./library-resume";
import { matchesSearch, searchWords, shownKey, shownManga } from "./model";

export type LibraryPart = "tabs" | "grid" | "search" | "selection" | "resume";

type LibraryLoad = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded" };

type ReloadKey = number | "categories" | "resume" | "all";

const RELOAD_DELAY_MS = 250;

interface Kept {
  scope: string;
  categories: Category[] | null;
  manga: Map<number, Manga[]>;
}

let lastLoaded: Kept | null = null;
let lastQuery = "";

function cached(): Kept {
  const scope = serverScope();
  if (lastLoaded?.scope !== scope) lastLoaded = { scope, categories: null, manga: new Map() };
  return lastLoaded;
}

const precached = new Set<string>();

function precacheNew(manga: readonly Manga[]): void {
  const covers = manga.map(mangaCover).filter((c) => {
    const key = `${c.id}|${c.thumbnail_url}|${c.thumbnail_url_last_fetched}`;
    if (precached.has(key)) return false;
    precached.add(key);
    return true;
  });
  if (covers.length > 0) void ipc.precacheCoverAccents(covers).catch(() => undefined);
}

interface Shown {
  list: readonly Manga[];
  onDevice: ReadonlySet<number> | null;
  key: string;
  shown: Manga[];
}

export class LibraryScreenViewModel {
  private readonly kept = cached();
  categories: Category[] = this.kept.categories ?? [];
  selectedIndex = Math.max(0, store.state.settings.last_used_category);
  query = lastQuery;
  load: LibraryLoad = this.kept.categories ? { kind: "loaded" } : { kind: "loading" };
  onDeviceIds: ReadonlySet<number> | null = null;
  readonly selection = new SelectionModel(
    () => this.visible().map((m) => m.id),
    () => this.notify("selection"),
  );
  private readonly listeners = new Set<(part: LibraryPart) => void>();
  private readonly reloads = new ReloadQueue<ReloadKey>(RELOAD_DELAY_MS, (keys) => this.reload(keys));
  private readonly shownCache = new Map<number, Shown>();
  private onDeviceRequest = 0;
  private readonly tabLoading = new Set<number>();
  private readonly tabErrors = new Map<number, { error: unknown }>();
  private onDeviceSaved = savedKey(offlineStates.value);

  subscribe(listener: (part: LibraryPart) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private notify(...parts: LibraryPart[]): void {
    for (const listener of this.listeners) for (const part of parts) listener(part);
  }

  start(owner: Node): void {
    void this.loadAll(false);
    void libraryResume.refresh();
    onLibraryChanged(owner, (change) => this.changed(change));
    if (store.state.settings.on_device_only) void this.loadOnDeviceIds();
  }

  dispose(): void {
    this.reloads.stop();
    this.listeners.clear();
  }

  private changed(change: LibraryChanged): void {
    switch (change.scope) {
      case "all":
        return this.reloads.add("all");
      case "category_manga":
        return this.reloads.add("categories", "resume", ...change.ids);
      case "manga": {
        const ids = new Set(change.ids);
        const holding = [...this.kept.manga].filter(([, list]) => list.some((m) => ids.has(m.id))).map(([id]) => id);
        return this.reloads.add("resume", ...holding);
      }
    }
  }

  syncChanged(): void {
    this.reloads.add("resume");
  }

  private async reload(keys: ReadonlySet<ReloadKey>): Promise<void> {
    if (keys.has("resume") || keys.has("all")) void libraryResume.refresh();
    if (keys.has("all")) return this.loadAll(false);
    const ids = new Set([...keys].filter((k): k is number => typeof k === "number"));
    if (keys.has("categories")) {
      const next = await ipc.getCategories().catch(() => null);
      if (next) {
        this.setCategories(next);
        for (const c of this.shownCategories()) if (!this.kept.manga.has(c.id)) ids.add(c.id);
      }
    }
    const reloading = this.categories.filter((c) => ids.has(c.id));
    await Promise.all(reloading.map((c) => this.loadCategory(c).catch((error) => this.tabFailed(c, error))));
  }

  private setCategories(next: Category[]): void {
    const ids = new Set(next.map((c) => c.id));
    for (const id of this.kept.manga.keys()) if (!ids.has(id)) this.kept.manga.delete(id);
    this.categories = next;
    this.kept.categories = next;
    this.notify("tabs", "grid");
  }

  shownCategories(): Category[] {
    const all = this.categories;
    const visible = all.filter((c) => !(c.default && c.id === 0 && (this.kept.manga.get(c.id)?.length ?? c.size) === 0));
    return visible.length > 0 ? visible : all.slice(0, 1);
  }

  current(): Category | undefined {
    const shown = this.shownCategories();
    if (this.selectedIndex >= shown.length) this.selectedIndex = 0;
    return shown[this.selectedIndex];
  }

  mangaOf(categoryId: number): readonly Manga[] | undefined {
    return this.kept.manga.get(categoryId);
  }

  shown(category = this.current()): Manga[] {
    const list = category ? this.kept.manga.get(category.id) : undefined;
    if (!category || !list) return [];
    const key = shownKey(store.state.settings);
    const cached = this.shownCache.get(category.id);
    if (cached && cached.list === list && cached.onDevice === this.onDeviceIds && cached.key === key) return cached.shown;
    const shown = shownManga(list, store.state.settings, this.onDeviceIds);
    this.shownCache.set(category.id, { list, onDevice: this.onDeviceIds, key, shown });
    return shown;
  }

  visible(): Manga[] {
    const words = searchWords(this.query);
    const shown = this.shown();
    return words.length === 0 ? shown : shown.filter((m) => matchesSearch(m, words));
  }

  setQuery(query: string): void {
    if (query === this.query) return;
    this.query = query;
    lastQuery = query;
    this.notify("search");
  }

  selectTab(index: number): void {
    if (index === this.selectedIndex) return;
    this.selectedIndex = index;
    void store.patchSettings({ last_used_category: index });
    this.notify("tabs", "grid");
    this.loadTab();
  }

  tabError(categoryId: number): { error: unknown } | undefined {
    return this.tabErrors.get(categoryId);
  }

  loadTab(): void {
    const category = this.current();
    if (this.load.kind !== "loaded" || !category || this.kept.manga.has(category.id) || this.tabLoading.has(category.id)) return;
    if (this.tabErrors.delete(category.id)) this.notify("grid");
    void this.loadCategory(category).catch((error) => this.tabFailed(category, error));
  }

  private tabFailed(category: Category, error: unknown): void {
    if (this.kept.manga.has(category.id)) return;
    this.tabErrors.set(category.id, { error });
    if (this.current()?.id === category.id) this.notify("grid");
  }

  toggleOnDeviceOnly(): void {
    void store.patchSettings({ on_device_only: !store.state.settings.on_device_only });
  }

  async loadOnDeviceIds(): Promise<void> {
    const request = ++this.onDeviceRequest;
    const ids = store.state.settings.on_device_only ? await ipc.offlineMangaIds().catch(() => [] as number[]) : null;
    if (request !== this.onDeviceRequest) return;
    this.onDeviceIds = ids && new Set(ids);
    this.notify("grid");
  }

  offlineChanged(): void {
    const saved = savedKey(offlineStates.value);
    if (saved === this.onDeviceSaved) return;
    this.onDeviceSaved = saved;
    if (store.state.settings.on_device_only) void this.loadOnDeviceIds();
  }

  async loadAll(fresh: boolean): Promise<void> {
    if (fresh && this.categories.length === 0) {
      this.load = { kind: "loading" };
      this.notify("grid");
    }
    try {
      this.setCategories(await ipc.getCategories());
      const shown = this.shownCategories();
      const first = shown[this.selectedIndex];
      if (first) await this.loadCategory(first);
      this.load = { kind: "loaded" };
      this.notify("grid", "resume");
      const rest = shown.filter((c) => c !== first);
      await Promise.all(rest.map((c) => this.loadCategory(c).catch((error) => this.tabFailed(c, error))));
    } catch (error) {
      const category = this.current();
      if (category && this.kept.manga.has(category.id)) {
        errorToast(error, t("Couldn't refresh the library"));
      } else {
        this.load = { kind: "failed", error };
        this.notify("grid", "resume");
      }
    }
  }

  private async loadCategory(category: Category): Promise<void> {
    this.tabLoading.add(category.id);
    const manga = await ipc.getCategoryManga(category.id).finally(() => this.tabLoading.delete(category.id));
    this.kept.manga.set(category.id, manga);
    this.tabErrors.delete(category.id);
    precacheNew(manga);
    this.notify("tabs");
    if (this.current()?.id === category.id) this.notify("grid");
  }

  private snapshot(): Map<number, Manga[]> {
    return new Map(this.kept.manga);
  }

  private restore(before: Map<number, Manga[]>): void {
    for (const [id, items] of before) this.kept.manga.set(id, items);
    this.notify("tabs", "grid");
  }

  private setShown(change: (items: Manga[]) => Manga[]): void {
    for (const [id, items] of this.kept.manga) this.kept.manga.set(id, change(items));
    this.notify("tabs", "grid");
  }

  removeManga(mangaIds: ReadonlySet<number>): void {
    if (mangaIds.size === 0) return;
    const before = this.snapshot();
    this.setShown((items) => items.filter((m) => !mangaIds.has(m.id)));
    ipc.removeMangaFromLibrary([...mangaIds]).catch((err) => {
      errorToast(err);
      this.restore(before);
    });
  }

  async deleteDownloads(mangaIds: ReadonlySet<number>): Promise<void> {
    if (mangaIds.size === 0) return;
    const before = this.snapshot();
    this.setShown((items) => items.map((m) => (mangaIds.has(m.id) ? { ...m, download_count: 0 } : m)));
    const unlisted = new Set<number>();
    const sameServer = stillOnServer();
    const listed = await ipc.getMangasChapters([...mangaIds]).catch(() => {
      for (const id of mangaIds) unlisted.add(id);
      return [] as Chapter[];
    });
    if (!sameServer()) return;
    const downloaded = listed.filter((c) => c.downloaded);
    if (unlisted.size > 0) showToast({ title: t("Some series couldn't be checked, their downloads were kept"), detail: null, ok: false });
    let failed = false;
    if (downloaded.length > 0) {
      await ipc.deleteChapterDownloads(downloaded.map((c) => c.id), [...new Set(downloaded.map((c) => c.manga_id))]).catch((err) => {
        failed = true;
        errorToast(err);
      });
    }
    const offline = [...offlineStates.value]
      .filter(([, entry]) => entry.state.kind === "Downloaded" && mangaIds.has(entry.mangaId))
      .map(([id, entry]) => ({ manga_id: entry.mangaId, id }));
    if (offline.length > 0) await removeOffline(offline).catch(errorToast);
    if (failed) this.restore(before);
    else if (unlisted.size > 0) {
      const original = new Map([...before.values()].flat().filter((m) => unlisted.has(m.id)).map((m) => [m.id, m] as const));
      this.setShown((items) => items.map((m) => original.get(m.id) ?? m));
    }
  }

  setRead(mangaIds: ReadonlySet<number>, read: boolean): void {
    void libraryBatchActions.setRead(mangaIds, read, errorToast);
  }

  downloadUnread(mangaIds: ReadonlySet<number>): void {
    void libraryBatchActions.downloadUnread(mangaIds, errorToast);
  }

  categoriesOf(mangaIds: ReadonlySet<number>): Promise<Category[] | null> {
    return libraryBatchActions.sharedCategories(mangaIds, errorToast);
  }

  setMangaCategories(mangaIds: ReadonlySet<number>, chosen: Category[], old: Category[]): void {
    void libraryBatchActions.setCategories(mangaIds, chosen, old, errorToast);
  }

  createCategory(name: string): Promise<Category | null> {
    return createCategoryOrToast(name, (category) => (this.categories = [...this.categories, category]));
  }

  updateLibrary(): void {
    void ipc.updateLibrary().catch((err) => errorToast(err, t("Couldn't start the update")));
  }

  stopUpdate(): void {
    void ipc.stopUpdate().catch((err) => errorToast(err, t("Couldn't stop the update")));
  }

  updateCategory(): void {
    const category = this.current();
    if (category) void ipc.updateCategory(category.id).catch((err) => errorToast(err, t("Couldn't start the update")));
  }

  randomManga(): Manga | undefined {
    const items = this.visible();
    return items[Math.floor(Math.random() * items.length)];
  }
}
