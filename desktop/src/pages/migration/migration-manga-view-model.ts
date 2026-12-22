import type { Manga } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { errorToast } from "../../components/connection-error";
import { onMangaChanged } from "../../state/server-listeners";
import { StateFlow } from "../../utils/state-flow";
import { byTitle, cachedMangaFor } from "./migration-library-view-model";

type MigrationMangaState = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; manga: Manga[] };

const RELOAD_DEBOUNCE_MS = 1000;

export class MigrationMangaViewModel {
  readonly state: StateFlow<MigrationMangaState>;
  private generation = 0;
  private reloadTimer = 0;

  readonly sourceId: string;
  constructor(sourceId: string) {
    this.sourceId = sourceId;
    const cached = cachedMangaFor(sourceId);
    this.state = new StateFlow<MigrationMangaState>(cached ? { kind: "loaded", manga: cached } : { kind: "loading" });
  }

  start(owner: Node): void {
    void this.load(this.state.value.kind === "loaded");
    onMangaChanged(owner, () => {
      window.clearTimeout(this.reloadTimer);
      this.reloadTimer = window.setTimeout(() => void this.load(true), RELOAD_DEBOUNCE_MS);
    });
  }

  get manga(): Manga[] {
    const state = this.state.value;
    return state.kind === "loaded" ? state.manga : [];
  }

  async load(quiet = false): Promise<void> {
    if (!quiet) this.state.value = { kind: "loading" };
    const generation = ++this.generation;
    try {
      const manga = await ipc.getLibraryMangaFromSource(this.sourceId);
      if (generation !== this.generation) return;
      this.state.value = { kind: "loaded", manga: manga.sort(byTitle) };
    } catch (error) {
      if (generation !== this.generation) return;
      if (!quiet || this.state.value.kind !== "loaded") this.state.value = { kind: "failed", error };
      else errorToast(error);
    }
  }

  dispose(): void {
    window.clearTimeout(this.reloadTimer);
  }
}
