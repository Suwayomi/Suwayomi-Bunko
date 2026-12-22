import { LOCAL_SOURCE_ID, type Source } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { errorToast } from "../../../components/connection-error";
import { serverScope } from "../../../state/server-scope";
import { t, languageName } from "../../../i18n";
import { store } from "../../../state/store";
import { StateFlow } from "../../../utils/state-flow";
import { LOCAL_SOURCE_LANG } from "../../../state/sources";
import { compareText } from "../../../utils/collate";

export type SourceUI = { kind: "header"; header: string } | { kind: "source"; source: Source; isPinned: boolean };

export type State = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; sources: Source[] };

let lastLoaded: { scope: string; sources: Source[] } | null = null;

function cached(): Source[] | null {
  if (lastLoaded && lastLoaded.scope !== serverScope()) lastLoaded = null;
  return lastLoaded?.sources ?? null;
}

function displayLang(source: Source): string {
  return source.id === LOCAL_SOURCE_ID ? "other" : source.lang;
}

const byName = (a: Source, b: Source) => compareText(a.name, b.name);

export function sourceItems(installed: Source[], languages: string[], pinnedIds: string[]): SourceUI[] {
  const all = t("All");
  const other = t("Other");
  const seen = new Set<string>();
  const visible = installed.filter((s) => {
    if (seen.has(s.id)) return false;
    seen.add(s.id);
    return languages.includes(s.lang) || s.id === LOCAL_SOURCE_ID;
  });
  const pinned = visible.filter((s) => pinnedIds.includes(s.id)).sort(byName);
  const unpinned = visible.filter((s) => !pinnedIds.includes(s.id)).sort(byName);
  const groups = new Map<string, Source[]>();
  for (const source of unpinned) {
    const lang = displayLang(source);
    const key = lang === "all" ? all : lang === "other" ? other : languageName(lang);
    const group = groups.get(key);
    if (group) group.push(source);
    else groups.set(key, [source]);
  }
  const rank = (key: string) => (key === all ? 1 : key === other ? 3 : 2);
  const sections = [...groups.entries()].sort(
    ([a], [b]) => rank(a) - rank(b) || compareText(a, b),
  );
  const items: SourceUI[] = [];
  if (pinned.length > 0) {
    items.push({ kind: "header", header: t("Pinned") });
    for (const source of pinned) items.push({ kind: "source", source, isPinned: true });
  }
  for (const [header, sources] of sections) {
    items.push({ kind: "header", header });
    for (const source of sources) items.push({ kind: "source", source, isPinned: false });
  }
  return items;
}

function initialState(): State {
  const sources = cached();
  return sources ? { kind: "loaded", sources } : { kind: "loading" };
}

export class SourceHomeScreenViewModel {
  readonly state = new StateFlow<State>(initialState());
  private request = 0;

  load(): void {
    const request = ++this.request;
    const scope = serverScope();
    void ipc.getSourceList().then(
      (sources) => {
        if (request !== this.request) return;
        lastLoaded = { scope, sources };
        this.state.value = { kind: "loaded", sources };
      },
      (error) => {
        if (request !== this.request) return;
        if (this.state.value.kind === "loaded" && cached()) errorToast(error);
        else this.state.value = { kind: "failed", error };
      },
    );
  }

  sourceLanguages(): string[] {
    const state = this.state.value;
    if (state.kind !== "loaded") return [];
    return [...new Set(state.sources.map((s) => s.lang))].filter((l) => l !== LOCAL_SOURCE_LANG);
  }

  setEnabledLanguages(langs: string[]): void {
    void store.patchSettings({ enabled_langs: langs });
  }

  togglePinned(source: Source): void {
    const pinned = store.state.settings.pinned_sources;
    const next = pinned.includes(source.id) ? pinned.filter((id) => id !== source.id) : [...pinned, source.id];
    void store.patchSettings({ pinned_sources: next });
  }
}
