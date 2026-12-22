import { type ConnectionError, IMAGE_CONNECTION_HEADER, IMAGE_FRESH_PARAM } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { t } from "../../../i18n";
import { store } from "../../../state/store";
import { el } from "../../../utils/dom";
import { imageUrl } from "../../../utils/images";
import { StateFlow } from "../../../utils/state-flow";
import type { ReaderChapter } from "../model/reader-chapter";
import { ReaderPage } from "../model/reader-page";
import type { ReaderFailure } from "../reader-failure";
import { PageLoader, type PagesState } from "./page-loader";

const PRELOAD_BEHIND = 2;
const SERVER_RETRY_DELAY_MS = 400;
const KEEP_MARGIN = 2;

interface PriorityPage {
  page: ReaderPage;
  priority: number;
  identifier: number;
}

let idGenerator = 1;

class PageFailure extends Error {
  readonly failure: ReaderFailure;
  constructor(failure: ReaderFailure) {
    super(failure.kind);
    this.failure = failure;
  }
}

function toPageFailure(err: unknown): ReaderFailure {
  return err instanceof PageFailure ? err.failure : { kind: "Server", connection: null };
}

interface Decoded {
  objectUrl: string;
  width: number;
  height: number;
}

function pageImage(): HTMLImageElement {
  return el("img", { class: "reader-image", draggable: false, alt: "" });
}

function placeholderSource(width: number, height: number): string {
  return `data:image/svg+xml,${encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}"/>`)}`;
}

export class ServerPageLoader extends PageLoader {
  private readonly pagesFlow = new StateFlow<PagesState>({ kind: "Loading" });
  private queue: PriorityPage[] = [];
  private readonly queued = new Map<number, PriorityPage>();
  private wanted = new Set<number>();
  private keptFrom = Infinity;
  private keptTo = -Infinity;
  private readonly active = new Map<number, AbortController>();
  private readonly fresh = new Set<number>();
  private readonly shown = new Map<number, Decoded>();
  private readonly holds = new Map<number, number>();
  private readonly redecoding = new Map<number, AbortController>();
  private running = 0;
  private offline = false;

  readonly chapter: ReaderChapter;
  constructor(chapter: ReaderChapter) {
    super();
    this.chapter = chapter;
  }

  private get threads(): number {
    return store.state.settings.reader_threads;
  }

  private get preloadSize(): number {
    return store.state.settings.reader_preload;
  }

  getPages(): StateFlow<PagesState> {
    if (this.pagesFlow.value.kind === "Loading") void this.fetchPages();
    return this.pagesFlow;
  }

  private async fetchPages(): Promise<void> {
    let urls: string[] | null = null;
    let error: unknown = null;
    try {
      const pages = await ipc.getChapterPages(this.chapter.chapter.manga_id, this.chapter.chapter.id);
      this.offline = pages.offline;
      urls = pages.urls;
    } catch (err) {
      error = err;
    }
    if (this.isRecycled) return;
    this.pagesFlow.value =
      urls && urls.length > 0
        ? { kind: "Success", pages: urls.map((url, index) => new ReaderPage(url, index, this.chapter)) }
        : { kind: "Empty", error: error ?? new Error(t("No pages found")) };
  }

  private get pages(): ReaderPage[] {
    const state = this.pagesFlow.value;
    return state.kind === "Success" ? state.pages : [];
  }

  private pump(): void {
    while (!this.isRecycled && this.running < this.threads && this.queue.length > 0) {
      const next = this.queue.shift();
      if (!next) break;
      const { page } = next;
      this.queued.delete(page.index2);
      if (!this.wanted.has(page.index2) || page.status.value !== "QUEUE") continue;
      page.status.value = "WORKING";
      this.running += 1;
      void this.fetchTracked(page).finally(() => {
        this.running -= 1;
        this.pump();
      });
    }
  }

  private async fetchTracked(page: ReaderPage): Promise<void> {
    const job = new AbortController();
    this.active.set(page.index2, job);
    try {
      await this.fetchImage(page, job.signal);
    } finally {
      if (this.active.get(page.index2) === job) this.active.delete(page.index2);
      if (job.signal.aborted && page.status.value === "WORKING") page.status.value = "QUEUE";
    }
  }

  private async fetchImage(page: ReaderPage, signal: AbortSignal): Promise<void> {
    const fresh = this.fresh.delete(page.index2);
    let lastError: unknown = null;
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        const image = page.image.value ?? pageImage();
        const decoded = await this.decode(page, fresh && attempt === 0, signal, image);
        this.commit(page, image, decoded);
        page.error.value = null;
        page.status.value = "READY";
        this.trim(page);
        return;
      } catch (err) {
        if (signal.aborted) return;
        lastError = err;
        const retryable = err instanceof PageFailure && err.failure.kind === "Server" && !this.offline;
        if (!retryable || attempt > 0) break;
        await new Promise((resolve) => setTimeout(resolve, SERVER_RETRY_DELAY_MS));
        if (signal.aborted) return;
      }
    }
    this.forget(page);
    page.status.value = "ERROR";
    page.error.value = toPageFailure(lastError);
  }

  private async decode(page: ReaderPage, fresh: boolean, signal: AbortSignal, into: HTMLImageElement): Promise<Decoded> {
    const base = imageUrl(page.url);
    const url = fresh && !this.offline ? `${base}${base.includes("?") ? "&" : "?"}${IMAGE_FRESH_PARAM}` : base;
    let response: Response;
    try {
      response = await fetch(url, { signal });
    } catch (err) {
      if (signal.aborted) {
        if (!this.offline) ipc.cancelImage(url).catch(() => undefined);
        throw err;
      }
      throw new PageFailure({ kind: "Server", connection: "Unreachable" });
    }
    if (!response.ok && this.offline) throw new PageFailure({ kind: "OfflinePageMissing" });
    if (!response.ok) {
      const named = response.headers.get(IMAGE_CONNECTION_HEADER) as ConnectionError | null;
      throw new PageFailure({ kind: "Server", connection: named ?? (response.status === 502 ? "Unreachable" : null) });
    }
    const blob = await response.blob();
    signal.throwIfAborted();
    const objectUrl = URL.createObjectURL(blob);
    const before = into.getAttribute("src");
    const undo = () => {
      URL.revokeObjectURL(objectUrl);
      if (into.getAttribute("src") !== objectUrl) return;
      if (before === null) into.removeAttribute("src");
      else into.src = before;
    };
    into.src = objectUrl;
    try {
      await into.decode();
    } catch {
      undo();
      signal.throwIfAborted();
      throw new PageFailure({ kind: "Decode" });
    }
    if (signal.aborted) {
      undo();
      signal.throwIfAborted();
    }
    return { objectUrl, width: into.naturalWidth, height: into.naturalHeight };
  }

  private commit(page: ReaderPage, image: HTMLImageElement, decoded: Decoded): void {
    const previous = this.shown.get(page.index2);
    this.shown.set(page.index2, decoded);
    if (page.image.value !== image) page.image.value = image;
    if (previous && previous.objectUrl !== decoded.objectUrl) URL.revokeObjectURL(previous.objectUrl);
  }

  private forget(page: ReaderPage): void {
    const decoded = this.shown.get(page.index2);
    this.shown.delete(page.index2);
    page.image.value = null;
    if (decoded) URL.revokeObjectURL(decoded.objectUrl);
  }

  private kept(index: number): boolean {
    return (this.holds.get(index) ?? 0) > 0 || (index >= this.keptFrom && index <= this.keptTo);
  }

  private trim(page: ReaderPage): void {
    if (this.kept(page.index2)) return;
    this.redecoding.get(page.index2)?.abort();
    const decoded = this.shown.get(page.index2);
    const image = page.image.value;
    if (!decoded || !image) return;
    this.shown.delete(page.index2);
    image.src = placeholderSource(decoded.width, decoded.height);
    URL.revokeObjectURL(decoded.objectUrl);
  }

  private trimAll(): void {
    const pages = this.pages;
    for (const index of [...this.shown.keys(), ...this.redecoding.keys()]) {
      const page = pages[index];
      if (page) this.trim(page);
    }
  }

  private redecode(page: ReaderPage): void {
    const index = page.index2;
    const image = page.image.value;
    if (this.isRecycled || page.status.value !== "READY" || !image || this.shown.has(index) || this.redecoding.has(index)) return;
    const job = new AbortController();
    this.redecoding.set(index, job);
    void this.decode(page, false, job.signal, image)
      .then(
        (decoded) => {
          if (this.isRecycled || page.status.value !== "READY" || page.image.value !== image) {
            URL.revokeObjectURL(decoded.objectUrl);
            return;
          }
          this.shown.set(index, decoded);
        },
        (err: unknown) => {
          if (job.signal.aborted || this.isRecycled || page.status.value !== "READY") return;
          this.forget(page);
          page.status.value = "ERROR";
          page.error.value = toPageFailure(err);
        },
      )
      .finally(() => {
        if (this.redecoding.get(index) === job) this.redecoding.delete(index);
      });
  }

  override holdImage(page: ReaderPage): void {
    if (this.isRecycled) return;
    this.holds.set(page.index2, (this.holds.get(page.index2) ?? 0) + 1);
    this.redecode(page);
  }

  override releaseImage(page: ReaderPage): void {
    const left = (this.holds.get(page.index2) ?? 0) - 1;
    if (left > 0) this.holds.set(page.index2, left);
    else this.holds.delete(page.index2);
    if (!this.isRecycled) this.trim(page);
  }

  private preloadAround(currentPage: ReaderPage, amount: number): void {
    const pages = this.pages;
    const pageIndex = Math.min(Math.max(currentPage.index2, 0), pages.length);
    const ahead = pages.slice(Math.min(pageIndex + 1, pages.length), Math.min(pageIndex + 1 + amount, pages.length));
    const behind = pages.slice(Math.max(pageIndex - PRELOAD_BEHIND, 0), pageIndex).reverse();
    this.setWanted(new Set([currentPage.index2, ...ahead.map((p) => p.index2), ...behind.map((p) => p.index2)]));
    this.redecode(currentPage);
    this.enqueue(ahead, 0);
    this.enqueue(behind, -1);
  }

  private want(indices: Set<number>): void {
    this.wanted = indices;
    let low = Infinity;
    let high = -Infinity;
    for (const index of indices) {
      if (index < low) low = index;
      if (index > high) high = index;
    }
    this.keptFrom = low - KEEP_MARGIN;
    this.keptTo = high + KEEP_MARGIN;
  }

  private setWanted(indices: Set<number>): void {
    this.want(indices);
    for (const [index, job] of this.active) if (!indices.has(index)) job.abort();
    if (this.queue.some((entry) => !indices.has(entry.page.index2))) {
      this.queue = this.queue.filter((entry) => indices.has(entry.page.index2));
      this.queued.clear();
      for (const entry of this.queue) this.queued.set(entry.page.index2, entry);
    }
    this.trimAll();
  }

  override cancelPending(): void {
    this.setWanted(new Set());
  }

  private enqueue(pages: ReaderPage[], priority: number): void {
    for (const page of pages) {
      if (page.status.value === "QUEUE") this.push(page, priority);
      else this.redecode(page);
    }
  }

  private push(page: ReaderPage, priority: number): void {
    if (this.isRecycled) return;
    const waiting = this.queued.get(page.index2);
    if (waiting && waiting.priority >= priority) return;
    if (waiting) this.queue.splice(this.queue.indexOf(waiting), 1);
    const entry = { page, priority, identifier: idGenerator++ };
    const at = this.queue.findIndex((queued) => queued.priority < priority);
    this.queue.splice(at < 0 ? this.queue.length : at, 0, entry);
    this.queued.set(page.index2, entry);
  }

  override preloadFirstPages(count: number): void {
    const first = this.pages.slice(0, count);
    this.want(new Set([...this.wanted, ...first.map((p) => p.index2)]));
    this.enqueue(first, 0);
    this.pump();
  }

  loadPage(page: ReaderPage): void {
    if (page.status.value === "ERROR") page.status.value = "QUEUE";
    this.preloadAround(page, this.preloadSize);
    if (page.status.value === "QUEUE") this.push(page, 1);
    this.pump();
  }

  override retryPage(page: ReaderPage): void {
    this.want(new Set([...this.wanted, page.index2]));
    this.redecoding.get(page.index2)?.abort();
    if (page.status.value === "ERROR" || page.status.value === "READY") {
      this.fresh.add(page.index2);
      page.status.value = "QUEUE";
    }
    this.push(page, 2);
    this.pump();
  }

  override recycle(): void {
    super.recycle();
    this.want(new Set());
    for (const job of this.active.values()) job.abort();
    for (const job of this.redecoding.values()) job.abort();
    this.queue = [];
    this.queued.clear();
    for (const page of this.pages) page.image.value = null;
    for (const decoded of this.shown.values()) URL.revokeObjectURL(decoded.objectUrl);
    this.shown.clear();
    this.holds.clear();
  }
}
