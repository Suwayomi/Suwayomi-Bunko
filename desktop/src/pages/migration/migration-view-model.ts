import type { Chapter, Manga, MigrationOptions } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { showToast } from "../../components/toast";
import { N_, t } from "../../i18n";
import { store } from "../../state/store";
import { stillOnServer } from "../../state/server-scope";
import { StateFlow } from "../../utils/state-flow";
import { errorToast } from "../../components/connection-error";
import { connectionHint } from "../../utils/connection-hint";

export type ChapterSummary =
  | { kind: "loading" }
  | { kind: "failed" }
  | { kind: "loaded"; count: number; latestNumber: number | null; latestUpload: number | null };

export function chapterSummaryOf(chapters: Chapter[] | null): ChapterSummary {
  if (chapters == null) return { kind: "failed" };
  let latestNumber: number | null = null;
  let latestUpload = 0;
  for (const chapter of chapters) {
    const n = chapter.chapter_number ?? -1;
    if (n >= 0 && (latestNumber == null || n > latestNumber)) latestNumber = n;
    if (chapter.upload_date > latestUpload) latestUpload = chapter.upload_date;
  }
  return { kind: "loaded", count: chapters.length, latestNumber, latestUpload: latestUpload > 0 ? latestUpload : null };
}

export type MigrationOptionSetting = "migrate_chapters" | "migrate_categories" | "migrate_tracking" | "migrate_entry_settings" | "migrate_delete_downloads";

export const MIGRATION_OPTIONS: ReadonlyArray<{ key: MigrationOptionSetting; label: string; hint?: string }> = [
  { key: "migrate_chapters", label: N_("Read chapters and bookmarks") },
  { key: "migrate_categories", label: N_("Categories") },
  { key: "migrate_tracking", label: N_("Tracking") },
  { key: "migrate_entry_settings", label: N_("Reader & chapter settings") },
  { key: "migrate_delete_downloads", label: N_("Delete downloads of the old entry"), hint: N_("Only applies to Migrate") },
];

export function migrationOptions(): MigrationOptions {
  const s = store.state.settings;
  return {
    chapters: s.migrate_chapters,
    categories: s.migrate_categories,
    tracking: s.migrate_tracking,
    entry_settings: s.migrate_entry_settings,
    delete_downloads: s.migrate_delete_downloads,
  };
}

export function migrationFailed(err: unknown): void {
  const hint = connectionHint(err);
  showToast({ title: t("Migration failed: {reason}", { reason: hint.title }), detail: hint.detail, ok: false });
}

export class MigrationViewModel {
  readonly from = new StateFlow<Manga | null>(null);
  readonly fromChapters = new StateFlow<ChapterSummary>({ kind: "loading" });
  readonly target = new StateFlow<Manga | null>(null);
  readonly targetChapters = new StateFlow<ChapterSummary>({ kind: "loading" });
  readonly running = new StateFlow(false);
  onFinished: ((target: Manga) => void) | null = null;
  private readonly loadedTargetSummaries = new Map<number, ChapterSummary>();
  private readonly targetChapterFetches = new Map<number, Promise<void>>();
  private readonly sameServer = stillOnServer();

  readonly mangaId: number;
  constructor(
    mangaId: number,
    targetId: number | null,
  ) {
    this.mangaId = mangaId;
    ipc.getManga(mangaId).then((manga) => (this.from.value = manga), errorToast);
    ipc.getChapters(mangaId).then(
      (chapters) => (this.fromChapters.value = chapterSummaryOf(chapters)),
      () => (this.fromChapters.value = { kind: "failed" }),
    );
    if (targetId != null) {
      ipc.getManga(targetId).then((target) => {
        if (this.target.value == null) this.selectTarget(target);
      }, errorToast);
    }
  }

  selectTarget(manga: Manga | null): void {
    this.target.value = manga;
    if (!manga) return;
    const cached = this.loadedTargetSummaries.get(manga.id);
    this.targetChapters.value = cached ?? { kind: "loading" };
    if (cached || this.targetChapterFetches.has(manga.id)) return;
    const fetch = (manga.id === this.mangaId ? ipc.getChapters(manga.id) : ipc.refreshChapters(manga.id))
      .then(
        (chapters) => chapterSummaryOf(chapters),
        (): ChapterSummary => ({ kind: "failed" }),
      )
      .then((summary) => {
        if (summary.kind === "loaded") this.loadedTargetSummaries.set(manga.id, summary);
        if (this.target.value?.id === manga.id) this.targetChapters.value = summary;
      })
      .finally(() => this.targetChapterFetches.delete(manga.id));
    this.targetChapterFetches.set(manga.id, fetch);
  }

  async migrate(target: Manga, replace: boolean): Promise<void> {
    if (target.id === this.mangaId) {
      showToast({ title: t("That is the entry being migrated"), detail: null, ok: false });
      return;
    }
    if (this.running.value) return;
    this.running.value = true;
    await this.targetChapterFetches.get(target.id);
    try {
      if (!this.sameServer()) return;
      await ipc.migrateManga(this.mangaId, target.id, migrationOptions(), replace);
      showToast({ title: replace ? t("Migrated to {title}", { title: target.title }) : t("Copied to {title}", { title: target.title }), detail: null, ok: true });
      this.target.value = null;
      this.onFinished?.(target);
    } catch (err) {
      migrationFailed(err);
    } finally {
      this.running.value = false;
    }
  }
}
