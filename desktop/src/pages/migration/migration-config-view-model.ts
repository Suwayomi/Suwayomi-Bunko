import { LOCAL_SOURCE_ID, type Source } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { store } from "../../state/store";
import { StateFlow } from "../../utils/state-flow";
import { errorToast } from "../../components/connection-error";
import { enabledLanguages, byLangThenName } from "../../state/sources";

export interface MigrationTargetSource {
  source: Source;
  selected: boolean;
}

type MigrationConfigState = { kind: "loading" } | { kind: "loaded"; sources: MigrationTargetSource[] };

export class MigrationConfigViewModel {
  private readonly installed = new StateFlow<Source[] | null>(null);
  private shown: { installed: Source[]; key: string; state: MigrationConfigState } | null = null;

  constructor() {
    ipc.getSourceList().then(
      (sources) => this.loaded(sources),
      (err) => {
        errorToast(err);
        this.installed.value = [];
      },
    );
  }

  private loaded(sources: Source[]): void {
    if (store.state.settings.migration_sources == null) {
      const pinned = store.state.settings.pinned_sources;
      void store.patchSettings({ migration_sources: sources.filter((s) => pinned.includes(s.id)).map((s) => s.id) });
    }
    this.installed.value = sources;
  }

  subscribe(listener: () => void): () => void {
    return this.installed.subscribe(listener);
  }

  get state(): MigrationConfigState {
    const installed = this.installed.value;
    if (installed == null) return { kind: "loading" };
    const languages = enabledLanguages();
    const pickedIds = store.state.settings.migration_sources ?? [];
    const key = `${languages.join(",")}|${pickedIds.join(",")}`;
    if (this.shown?.installed === installed && this.shown.key === key) return this.shown.state;
    const available = installed.filter((s) => s.id !== LOCAL_SOURCE_ID && languages.includes(s.lang));
    const byId = new Map(available.map((s) => [s.id, s]));
    const picked = [...new Set(pickedIds)].flatMap((id) => byId.get(id) ?? []);
    const pickedSet = new Set(picked);
    const rest = available.filter((s) => !pickedSet.has(s)).sort(byLangThenName);
    const state: MigrationConfigState = { kind: "loaded", sources: [...picked.map((source) => ({ source, selected: true })), ...rest.map((source) => ({ source, selected: false }))] };
    this.shown = { installed, key, state };
    return state;
  }

  selectedIds(): string[] {
    const state = this.state;
    return state.kind === "loaded" ? state.sources.filter((s) => s.selected).map((s) => s.source.id) : [];
  }

  private select(ids: string[]): void {
    void store.patchSettings({ migration_sources: ids });
  }

  private stored(): string[] {
    return [...new Set(store.state.settings.migration_sources ?? [])];
  }

  toggle(id: string): void {
    const stored = this.stored();
    this.select(stored.includes(id) ? stored.filter((s) => s !== id) : [...stored, id]);
  }

  move(id: string, by: number): void {
    const current = this.selectedIds();
    const from = current.indexOf(id);
    const to = from + by;
    if (from < 0 || to < 0 || to >= current.length) return;
    const stored = this.stored();
    const a = stored.indexOf(id);
    const b = stored.indexOf(current[to]);
    if (a < 0 || b < 0) return;
    [stored[a], stored[b]] = [stored[b], stored[a]];
    this.select(stored);
  }

  selectAll(): void {
    const state = this.state;
    this.select(state.kind === "loaded" ? state.sources.map((s) => s.source.id) : []);
  }

  selectNone(): void {
    this.select([]);
  }

  selectPinned(): void {
    const state = this.state;
    const pinned = store.state.settings.pinned_sources;
    this.select(state.kind === "loaded" ? state.sources.map((s) => s.source.id).filter((id) => pinned.includes(id)) : []);
  }
}
