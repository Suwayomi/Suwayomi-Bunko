import { type ChapterProgress, type MangaAndChapter, type OfflineChapterEntry, READ_HISTORY_PAGE_SIZE as PAGE_SIZE } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { StateFlow } from "../../utils/state-flow";
import { groupByDay, withProgress, type HistoryDay, type HistoryEntry } from "./history-entry";
import { errorToast } from "../../components/connection-error";
import { serverScope } from "../../state/server-scope";

export type State =
  | { kind: "loading" }
  | { kind: "failed"; error: unknown }
  | { kind: "loaded"; pending: HistoryEntry[]; days: HistoryDay[]; hasMore: boolean };

type Server =
  | { kind: "loading" }
  | { kind: "failed"; error: unknown }
  | { kind: "loaded"; clearedAt: number; entries: MangaAndChapter[]; offset: number; hasMore: boolean };

const RELOAD_DEBOUNCE_MS = 2000;

let lastLoaded: { scope: string; server: Extract<Server, { kind: "loaded" }> } | null = null;

function cached(): Extract<Server, { kind: "loaded" }> | null {
  if (lastLoaded && lastLoaded.scope !== serverScope()) lastLoaded = null;
  return lastLoaded?.server ?? null;
}


function withTop(loaded: Extract<Server, { kind: "loaded" }>, top: MangaAndChapter[], hasNext: boolean): Extract<Server, { kind: "loaded" }> | null {
  if (!hasNext) return { ...loaded, entries: top, offset: PAGE_SIZE, hasMore: false };
  const oldest = top[top.length - 1]?.chapter.last_read_at;
  if (oldest == null) return null;
  const onTop = new Set(top.map((e) => e.chapter.id));
  const rest = loaded.entries.filter((e) => !onTop.has(e.chapter.id));
  if (rest.some((e) => e.chapter.last_read_at === oldest)) return null;
  const tail = rest.filter((e) => (e.chapter.last_read_at ?? 0) < oldest);
  return { ...loaded, entries: [...top, ...tail], offset: PAGE_SIZE + tail.length, hasMore: tail.length > 0 ? loaded.hasMore : hasNext };
}

function isEmpty(state: State): boolean {
  return state.kind === "loaded" && state.pending.length === 0 && state.days.length === 0;
}

export class ReadHistoryViewModel {
  readonly state = new StateFlow<State>({ kind: "loading" });
  readonly loadMoreFailed = new StateFlow(false);
  private server: Server = cached() ?? { kind: "loading" };
  private queued = new Map<number, ChapterProgress>();
  private offline = new Map<number, OfflineChapterEntry>();
  private request = 0;
  private busy = false;
  private reloadTimer = 0;
  private disposed = false;
  private readonly scope = serverScope();

  start(): void {
    this.present();
    void this.loadQueued(false);
    this.reload(this.server.kind === "loaded");
  }

  dispose(): void {
    this.disposed = true;
    window.clearTimeout(this.reloadTimer);
  }

  queueChanged(): void {
    void this.loadQueued(true);
  }

  isEmpty(): boolean {
    return isEmpty(this.state.value);
  }

  get canClear(): boolean {
    const state = this.state.value;
    return state.kind === "loaded" && state.days.length > 0;
  }

  scheduleReload(): void {
    window.clearTimeout(this.reloadTimer);
    this.reloadTimer = window.setTimeout(() => this.reload(true, true), RELOAD_DEBOUNCE_MS);
  }

  reload(keepLoaded = false, silent = false): void {
    const current = this.server;
    if (keepLoaded && current.kind === "loaded" && current.offset > PAGE_SIZE) return this.reloadTop(current, silent);
    const count = keepLoaded && current.kind === "loaded" ? Math.max(current.offset, PAGE_SIZE) : PAGE_SIZE;
    if (!keepLoaded) this.setServer({ kind: "loading" });
    const request = this.begin();
    void (async () => {
      try {
        const clearedAt = await ipc.historyClearedAt();
        const page = await ipc.readHistoryPage(clearedAt, 0, count);
        if (!this.finish(request)) return;
        this.setServer({ kind: "loaded", clearedAt, entries: page.entries, offset: count, hasMore: page.has_next_page });
      } catch (error) {
        if (!this.finish(request)) return;
        if (this.server.kind !== "loaded") this.setServer({ kind: "failed", error });
        else if (!silent) errorToast(error);
      }
    })();
  }

  private reloadTop(current: Extract<Server, { kind: "loaded" }>, silent: boolean): void {
    const request = this.begin();
    void (async () => {
      try {
        const [clearedAt, page] = await Promise.all([ipc.historyClearedAt(), ipc.readHistoryPage(current.clearedAt, 0, PAGE_SIZE)]);
        if (request !== this.request) return;
        const latest = this.server;
        const merged = latest.kind === "loaded" && clearedAt === latest.clearedAt ? withTop(latest, page.entries, page.has_next_page) : null;
        if (!merged) {
          this.finish(request);
          return this.reload(false);
        }
        if (!this.finish(request)) return;
        this.setServer(merged);
      } catch (error) {
        if (this.finish(request) && !silent) errorToast(error);
      }
    })();
  }

  loadMore(retry = false): void {
    const current = this.server;
    if (current.kind !== "loaded" || !current.hasMore || this.busy) return;
    if (this.loadMoreFailed.value && !retry) return;
    const request = this.begin();
    void (async () => {
      try {
        const page = await ipc.readHistoryPage(current.clearedAt, current.offset, PAGE_SIZE);
        const latest = this.server;
        if (!this.finish(request) || latest.kind !== "loaded") return;
        const seen = new Set(latest.entries.map((e) => e.chapter.id));
        this.setServer({
          ...latest,
          entries: [...latest.entries, ...page.entries.filter((e) => !seen.has(e.chapter.id))],
          offset: current.offset + PAGE_SIZE,
          hasMore: page.has_next_page,
        });
      } catch (err) {
        if (!this.finish(request)) return;
        errorToast(err);
        this.loadMoreFailed.value = true;
      }
    })();
  }

  private begin(): number {
    this.busy = true;
    this.loadMoreFailed.value = false;
    return ++this.request;
  }

  private finish(request: number): boolean {
    if (request !== this.request) return false;
    this.busy = false;
    return true;
  }

  remove(entry: HistoryEntry): void {
    const current = this.server;
    if (current.kind !== "loaded") return;
    this.setServer({ ...current, entries: current.entries.filter((e) => e.chapter.id !== entry.chapter.id) });
    ipc.removeFromHistory(entry.chapter.id, entry.chapter.manga_id, entry.chapter.last_read_at).catch((err) => {
      errorToast(err);
      this.reload(true, true);
    });
  }

  clear(): void {
    const current = this.server;
    if (current.kind !== "loaded") return;
    const newest = current.entries[0]?.chapter.last_read_at;
    if (newest == null) return;
    this.setServer({ ...current, entries: [], hasMore: false });
    ipc.clearHistory(newest).then(
      () => this.reload(),
      (err) => {
        errorToast(err);
        this.reload();
      },
    );
  }

  private async loadQueued(reloadOnChange: boolean): Promise<void> {
    let list: ChapterProgress[];
    try {
      list = await ipc.queuedProgress();
    } catch {
      return;
    }
    if (this.disposed) return;
    const before = [...this.queued.keys()].sort().join(",");
    this.queued = new Map(list.map((p) => [p.chapter_id, p]));
    const saved = await ipc.offlineChapterEntries(list.map((p) => ({ manga_id: p.manga_id, chapter_id: p.chapter_id }))).catch(() => []);
    if (this.disposed) return;
    this.offline = new Map(saved.map((e) => [e.meta.chapter.id, e]));
    this.present();
    if (reloadOnChange && before !== [...this.queued.keys()].sort().join(",")) this.scheduleReload();
  }

  private setServer(server: Server): void {
    this.server = server;
    if (server.kind === "loaded") lastLoaded = { scope: this.scope, server };
    this.present();
  }

  private present(): void {
    if (this.disposed) return;
    const server = this.server;
    if (server.kind !== "loaded") {
      this.state.value = server;
      return;
    }
    const toEntry = (e: MangaAndChapter, pending: boolean): HistoryEntry => ({
      mangaTitle: e.manga.title,
      manga: e.manga,
      cover: null,
      chapter: withProgress(e.chapter, this.queued.get(e.chapter.id)),
      readAt: e.chapter.last_read_at,
      pending,
    });
    const pending: HistoryEntry[] = [];
    const synced: HistoryEntry[] = [];
    for (const e of server.entries) {
      if (this.queued.has(e.chapter.id)) pending.push(toEntry(e, true));
      else synced.push(toEntry(e, false));
    }
    const listed = new Set(server.entries.map((e) => e.chapter.id));
    for (const p of this.queued.values()) {
      const saved = listed.has(p.chapter_id) ? undefined : this.offline.get(p.chapter_id);
      if (!saved) continue;
      pending.push({ mangaTitle: saved.meta.manga_title, manga: null, cover: saved.cover, chapter: withProgress(saved.meta.chapter, p), readAt: null, pending: true });
    }
    this.state.value = { kind: "loaded", pending, days: groupByDay(synced), hasMore: server.hasMore };
  }
}

