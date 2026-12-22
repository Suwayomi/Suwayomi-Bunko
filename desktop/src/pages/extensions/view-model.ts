import type { Extension } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { t, languageName, tn } from "../../i18n";
import { updateSources } from "../../state/server-listeners";
import { serverScope } from "../../state/server-scope";
import { store } from "../../state/store";
import { StateFlow } from "../../utils/state-flow";
import { showToast } from "../../components/toast";
import { errorToast } from "../../components/connection-error";
import { compareText } from "../../utils/collate";

interface ExtensionsState {
  extensionList: Extension[] | null;
  error: unknown;
  searchQuery: string;
  workingExtensions: string[];
}

export type ExtensionUI = { kind: "header"; header: string } | { kind: "extension"; extension: Extension; isWorking: boolean };

let lastLoaded: { scope: string; extensions: Extension[] } | null = null;
let lastQuery = "";

function cached(): Extension[] | null {
  if (lastLoaded && lastLoaded.scope !== serverScope()) lastLoaded = null;
  return lastLoaded?.extensions ?? null;
}

export function extensionLanguages(): string[] {
  const stored = store.state.settings.enabled_langs;
  if (stored) return stored;
  const system = navigator.language.split("-")[0];
  return [...new Set(["all", "en", system].filter(Boolean))];
}

const byName = (a: Extension, b: Extension) => compareText(a.name, b.name);

const SEARCH_DEBOUNCE_MS = 150;

const lowerNames = new WeakMap<Extension, string>();

function lowerName(extension: Extension): string {
  let name = lowerNames.get(extension);
  if (name === undefined) {
    name = extension.name.toLocaleLowerCase();
    lowerNames.set(extension, name);
  }
  return name;
}

export function extensionItems(list: Extension[], languages: string[], query: string, working: string[]): ExtensionUI[] {
  const words = query
    .split(" ")
    .filter((w) => w !== "")
    .map((w) => w.toLocaleLowerCase());
  const enabled = new Set(languages);
  const busy = new Set(working);
  const shown = list.filter((e) => enabled.has(e.lang) && words.every((w) => lowerName(e).includes(w)));
  const items: ExtensionUI[] = [];
  const section = (header: string, extensions: Extension[]) => {
    if (extensions.length === 0) return;
    items.push({ kind: "header", header });
    for (const extension of extensions) items.push({ kind: "extension", extension, isWorking: busy.has(extension.pkg_name) });
  };
  const installed = shown.filter((e) => e.installed);
  const updates = installed.filter((e) => e.has_update && !e.obsolete).sort(byName);
  const rest = installed.filter((e) => !(e.has_update && !e.obsolete)).sort((a, b) => Number(b.obsolete) - Number(a.obsolete) || byName(a, b));
  section(tn("Update available ({n})", "Updates available ({n})", updates.length), updates);
  section(t("Installed"), rest);
  const all = t("All");
  const groups = new Map<string, Extension[]>();
  for (const e of shown.filter((e) => !e.installed)) {
    const key = e.lang === "all" ? all : languageName(e.lang);
    const group = groups.get(key);
    if (group) group.push(e);
    else groups.set(key, [e]);
  }
  const sorted = [...groups.entries()].sort(
    ([a], [b]) => (a === all ? 1 : 2) - (b === all ? 1 : 2) || compareText(a, b),
  );
  for (const [lang, extensions] of sorted) section(t("Available · {language}", { language: lang }), extensions.sort(byName));
  return items;
}

export class ExtensionsScreenViewModel {
  readonly state = new StateFlow<ExtensionsState>({ extensionList: cached(), error: null, searchQuery: lastQuery, workingExtensions: [] });
  private request = 0;
  private queryTimer = 0;

  get isLoading(): boolean {
    return this.state.value.extensionList == null && this.state.value.error == null;
  }

  availableLangs(): string[] {
    return [...new Set((this.state.value.extensionList ?? []).map((e) => e.lang))];
  }

  async getExtensions(): Promise<void> {
    const request = ++this.request;
    const scope = serverScope();
    try {
      const list = await ipc.getExtensionList();
      if (request !== this.request) return;
      lastLoaded = { scope, extensions: list };
      this.state.update((s) => ({ ...s, extensionList: list, error: null }));
    } catch (error) {
      if (request !== this.request) return;
      if (this.state.value.extensionList != null) errorToast(error);
      else this.state.update((s) => ({ ...s, error }));
    }
  }

  async installFile(path: string): Promise<void> {
    try {
      await ipc.installExtensionFile(path);
    } catch (error) {
      errorToast(error);
    }
    await this.getExtensions();
    updateSources();
  }

  install(extension: Extension): void {
    this.runExtensionAction(extension, t("{name} installed", { name: extension.name }), () => ipc.installExtension(extension));
  }

  update(extension: Extension): void {
    this.runExtensionAction(extension, t("{name} updated", { name: extension.name }), () => ipc.updateExtension(extension));
  }

  uninstall(extension: Extension): void {
    this.runExtensionAction(extension, t("{name} uninstalled", { name: extension.name }), () => ipc.uninstallExtension(extension));
  }

  private runExtensionAction(extension: Extension, success: string, action: () => Promise<unknown>): void {
    const pkg = extension.pkg_name;
    if (this.state.value.workingExtensions.includes(pkg)) return;
    this.state.update((s) => ({ ...s, workingExtensions: [...s.workingExtensions, pkg] }));
    void (async () => {
      let failed = false;
      try {
        await action();
      } catch (error) {
        failed = true;
        errorToast(error);
      }
      await this.getExtensions();
      updateSources();
      this.state.update((s) => ({ ...s, workingExtensions: s.workingExtensions.filter((p) => p !== pkg) }));
      if (!failed) showToast({ title: success, detail: null, ok: true });
    })();
  }

  setEnabledLanguages(langs: string[]): void {
    void store.patchSettings({ enabled_langs: langs });
  }

  setQuery(query: string): void {
    lastQuery = query;
    window.clearTimeout(this.queryTimer);
    this.queryTimer = window.setTimeout(() => this.state.update((s) => ({ ...s, searchQuery: query })), SEARCH_DEBOUNCE_MS);
  }
}
