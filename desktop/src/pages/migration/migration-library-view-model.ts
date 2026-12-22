import type { Manga, Source } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { onMangaChanged } from "../../state/server-listeners";
import { serverScope } from "../../state/server-scope";
import { quietDays } from "../../utils/release-activity";
import { StateFlow } from "../../utils/state-flow";
import { errorToast } from "../../components/connection-error";
import { compareText } from "../../utils/collate";

export interface MigrationSource {
  sourceId: string;
  source: Source | null;
  manga: Manga[];
  quiet: number;
}

export type MigrationLibraryState = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; sources: MigrationSource[] };

const RELOAD_DEBOUNCE_MS = 1000;

function sourceName(item: MigrationSource): string {
  return item.source?.display_name ?? item.sourceId;
}

export const byTitle = (a: Manga, b: Manga) => compareText(a.title, b.title);

let lastLoaded: { scope: string; sources: MigrationSource[] } | null = null;

function cached(): MigrationSource[] | null {
  if (lastLoaded && lastLoaded.scope !== serverScope()) lastLoaded = null;
  return lastLoaded?.sources ?? null;
}

function initialState(): MigrationLibraryState {
  const sources = cached();
  return sources ? { kind: "loaded", sources } : { kind: "loading" };
}

export class MigrationLibraryViewModel {
  readonly state = new StateFlow<MigrationLibraryState>(initialState());
  private started = false;
  private generation = 0;
  private reloadTimer = 0;

  start(owner: Node): void {
    if (this.started) return;
    this.started = true;
    void this.load(this.state.value.kind === "loaded");
    onMangaChanged(owner, () => {
      window.clearTimeout(this.reloadTimer);
      this.reloadTimer = window.setTimeout(() => void this.load(true), RELOAD_DEBOUNCE_MS);
    });
  }

  async load(quiet = false): Promise<void> {
    if (!quiet) this.state.value = { kind: "loading" };
    const generation = ++this.generation;
    const scope = serverScope();
    let library: Manga[];
    let sources: Map<string, Source>;
    try {
      library = await ipc.getLibraryManga();
      sources = new Map((await ipc.getSourceList()).map((s) => [s.id, s]));
    } catch (error) {
      if (generation !== this.generation) return;
      if (!quiet || this.state.value.kind !== "loaded") this.state.value = { kind: "failed", error };
      else errorToast(error);
      return;
    }
    if (generation !== this.generation) return;
    const now = Date.now();
    const bySource = new Map<string, Manga[]>();
    for (const manga of library) {
      const list = bySource.get(manga.source_id);
      if (list) list.push(manga);
      else bySource.set(manga.source_id, [manga]);
    }
    const grouped = [...bySource].map(
      ([sourceId, manga]): MigrationSource => ({
        sourceId,
        source: sources.get(sourceId) ?? null,
        manga: manga.sort(byTitle),
        quiet: manga.filter((m) => quietDays(m, m.latest_upload_at, now) != null).length,
      }),
    );
    grouped.sort((a, b) => Number(a.source == null) - Number(b.source == null) || compareText(sourceName(a), sourceName(b)));
    lastLoaded = { scope, sources: grouped };
    this.state.value = { kind: "loaded", sources: grouped };
  }

  dispose(): void {
    window.clearTimeout(this.reloadTimer);
  }
}

export function cachedMangaFor(sourceId: string): Manga[] | null {
  return cached()?.find((s) => s.sourceId === sourceId)?.manga ?? null;
}
