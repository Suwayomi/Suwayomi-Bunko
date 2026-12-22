import type { Manga, MigrationMatch, Source } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { showToast } from "../../components/toast";
import { t, tn } from "../../i18n";
import { store } from "../../state/store";
import { stillOnServer } from "../../state/server-scope";
import { StateFlow } from "../../utils/state-flow";
import { chapterSummaryOf, migrationFailed, migrationOptions, type ChapterSummary } from "./migration-view-model";
import { connectionHint } from "../../utils/connection-hint";
import { compareText } from "../../utils/collate";

type MigrationMatchState =
  | { kind: "searching" }
  | { kind: "notFound"; failure: string | null }
  | { kind: "found"; manga: Manga; sourceName: string | null; chapters: ChapterSummary };

export interface MigrationEntry {
  manga: Manga;
  sourceName: string | null;
  chapters: ChapterSummary;
  match: MigrationMatchState;
}

type MigrationListState =
  | { kind: "loading" }
  | { kind: "failed"; error: unknown }
  | { kind: "loaded"; entries: MigrationEntry[]; searched: number; total: number };

export interface MigrationProgress {
  done: number;
  total: number;
}

const CONCURRENT_ENTRIES = 2;

function isAheadOf(target: ChapterSummary, current: ChapterSummary): boolean {
  if (target.kind !== "loaded" || current.kind !== "loaded") return true;
  if (target.latestNumber != null && current.latestNumber != null) return target.latestNumber > current.latestNumber;
  return target.count > current.count;
}

function isHidden(entry: MigrationEntry, hideUnmatched: boolean, hideNotNewer: boolean): boolean {
  switch (entry.match.kind) {
    case "searching":
      return false;
    case "notFound":
      return hideUnmatched;
    case "found":
      return hideNotNewer && !isAheadOf(entry.match.chapters, entry.chapters);
  }
}

export function matchedEntries(state: MigrationListState): MigrationEntry[] {
  return state.kind === "loaded" ? state.entries.filter((e) => e.match.kind === "found") : [];
}

export class MigrationListViewModel {
  private readonly entries = new StateFlow<MigrationEntry[] | null>(null);
  private readonly loadError = new StateFlow<{ error: unknown } | null>(null);
  readonly progress = new StateFlow<MigrationProgress | null>(null);
  onFinished: (() => void) | null = null;
  private sourceNames = new Map<string, string>();
  private manualSearch: number | null = null;
  private readonly cancelled = new Set<number>();
  private disposed = false;
  private shown: { entries: MigrationEntry[]; hideUnmatched: boolean; hideNotNewer: boolean; state: MigrationListState } | null = null;
  scrollTop = 0;

  private readonly mangaIds: number[];
  private readonly sourceIds: string[];
  constructor(
    mangaIds: number[],
    sourceIds: string[],
  ) {
    this.mangaIds = mangaIds;
    this.sourceIds = sourceIds;
    void this.init();
  }

  subscribe(listener: () => void): () => void {
    const stopEntries = this.entries.subscribe(listener);
    const stopError = this.loadError.subscribe(listener);
    return () => {
      stopEntries();
      stopError();
    };
  }

  get state(): MigrationListState {
    const entries = this.entries.value;
    const failed = this.loadError.value;
    if (entries == null) return failed ? { kind: "failed", error: failed.error } : { kind: "loading" };
    const { migration_hide_unmatched: hideUnmatched, migration_hide_not_newer: hideNotNewer } = store.state.settings;
    const last = this.shown;
    if (last && last.entries === entries && last.hideUnmatched === hideUnmatched && last.hideNotNewer === hideNotNewer) return last.state;
    const state: MigrationListState = {
      kind: "loaded",
      entries: entries.filter((e) => !isHidden(e, hideUnmatched, hideNotNewer)),
      searched: entries.filter((e) => e.match.kind !== "searching").length,
      total: entries.length,
    };
    this.shown = { entries, hideUnmatched, hideNotNewer, state };
    return state;
  }

  get searching(): boolean {
    const state = this.state;
    return state.kind === "loading" || (state.kind === "loaded" && state.searched < state.total);
  }

  retry(): void {
    if (this.entries.value != null || !this.loadError.value) return;
    this.loadError.value = null;
    void this.init();
  }

  private async init(): Promise<void> {
    let sources: Source[];
    let manga: Manga[];
    try {
      [sources, manga] = await Promise.all([ipc.getSourceList(), ipc.getMangas([...new Set(this.mangaIds)])]);
    } catch (error) {
      this.loadError.value = { error };
      return;
    }
    this.sourceNames = new Map(sources.map((s) => [s.id, s.display_name]));
    manga.sort((a, b) => compareText(a.title, b.title));
    this.entries.value = manga.map((m) => ({ manga: m, sourceName: this.sourceNames.get(m.source_id) ?? null, chapters: { kind: "loading" }, match: { kind: "searching" } }));
    const queue = [...manga];
    const worker = async () => {
      for (let next = queue.shift(); next && !this.disposed; next = queue.shift()) {
        if (!this.cancelled.has(next.id)) await this.search(next);
      }
    };
    for (let i = 0; i < CONCURRENT_ENTRIES; i++) void worker();
  }

  private async search(manga: Manga): Promise<void> {
    const chapters = chapterSummaryOf(await ipc.getChapters(manga.id).catch(() => null));
    this.update(manga.id, (e) => ({ ...e, chapters }));
    const s = store.state.settings;
    const match: MigrationMatchState = await ipc
      .findMigrationMatch(manga.title, manga.source_id, this.sourceIds, s.migration_keywords, s.migration_by_chapter_number)
      .then(
        (found) => (found ? this.toState(found) : { kind: "notFound", failure: null }),
        (err) => {
          const hint = connectionHint(err);
          return { kind: "notFound", failure: hint.kind === "Unauthorized" ? hint.title : hint.detail };
        },
      );
    this.update(manga.id, (e) => ({ ...e, match }));
  }

  private toState(match: MigrationMatch): MigrationMatchState {
    return {
      kind: "found",
      manga: match.manga,
      sourceName: this.sourceNames.get(match.manga.source_id) ?? match.manga.source?.display_name ?? null,
      chapters: { kind: "loaded", count: match.chapter_count, latestNumber: match.latest_chapter, latestUpload: match.latest_upload },
    };
  }

  searchManually(mangaId: number): void {
    this.manualSearch = mangaId;
  }

  async onShown(): Promise<void> {
    const mangaId = this.manualSearch;
    if (mangaId == null) return;
    this.manualSearch = null;
    const manga = await ipc.getManga(mangaId).catch(() => null);
    if (!manga) return;
    if (!manga.in_library) {
      this.remove(mangaId);
      return;
    }
    const chapters = chapterSummaryOf(await ipc.getChapters(mangaId).catch(() => null));
    this.update(mangaId, (e) => ({ ...e, manga, chapters }));
  }

  skip(mangaId: number): void {
    this.remove(mangaId);
  }

  async migrateNow(mangaId: number, replace: boolean): Promise<void> {
    const entry = this.entries.value?.find((e) => e.manga.id === mangaId);
    if (!entry || entry.match.kind !== "found" || this.progress.value) return;
    const target = entry.match.manga;
    this.progress.value = { done: 0, total: 1 };
    try {
      await ipc.migrateManga(entry.manga.id, target.id, migrationOptions(), replace);
      showToast({ title: replace ? t("Migrated to {title}", { title: target.title }) : t("Copied to {title}", { title: target.title }), detail: null, ok: true });
      this.remove(mangaId);
    } catch (err) {
      migrationFailed(err);
    }
    this.progress.value = null;
  }

  async migrateAll(replace: boolean): Promise<void> {
    const pairs = matchedEntries(this.state).flatMap((e) => (e.match.kind === "found" ? [[e.manga, e.match.manga] as const] : []));
    if (pairs.length === 0 || this.progress.value) return;
    this.progress.value = { done: 0, total: pairs.length };
    const options = migrationOptions();
    const sameServer = stillOnServer();
    const succeeded = new Set<number>();
    for (const [index, [from, to]] of pairs.entries()) {
      if (!sameServer()) break;
      await ipc.migrateManga(from.id, to.id, options, replace).then(
        () => succeeded.add(from.id),
        () => undefined,
      );
      this.progress.value = { done: index + 1, total: pairs.length };
    }
    const done = succeeded.size;
    const failed = pairs.length - done;
    showToast({
      title: t("{done}, {failed}", {
        done: replace ? tn("{n} migrated", "{n} migrated", done) : tn("{n} copied", "{n} copied", done),
        failed: tn("{n} failed", "{n} failed", failed),
      }),
      detail: null,
      ok: failed === 0,
    });
    this.progress.value = null;
    if (failed === 0) return this.onFinished?.();
    for (const id of succeeded) this.cancelled.add(id);
    this.entries.value = (this.entries.value ?? []).filter((e) => !succeeded.has(e.manga.id));
  }

  private remove(mangaId: number): void {
    this.cancelled.add(mangaId);
    const left = (this.entries.value ?? []).filter((e) => e.manga.id !== mangaId);
    this.entries.value = left;
    if (left.length === 0) this.onFinished?.();
  }

  private update(mangaId: number, change: (entry: MigrationEntry) => MigrationEntry): void {
    const entries = this.entries.value;
    if (!entries) return;
    this.entries.value = entries.map((e) => (e.manga.id === mangaId ? change(e) : e));
  }

  dispose(): void {
    this.disposed = true;
  }
}
