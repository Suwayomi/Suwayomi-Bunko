import type { Source } from "../api/bindings";
import { store } from "./store";
import { compareText } from "../utils/collate";

export const LOCAL_SOURCE_LANG = "localsourcelang";

export function enabledLanguages(): string[] {
  const stored = store.state.settings.enabled_langs;
  if (stored) return stored;
  const system = navigator.language.split("-")[0];
  return [...new Set(["en", system].filter(Boolean))];
}

export function byLangThenName(a: Source, b: Source): number {
  return compareText(a.lang, b.lang) || compareText(a.name, b.name);
}

const known = new Map<string, Source>();

export function rememberSource(source: Source): void {
  known.set(source.id, source);
}

export function knownSource(id: string): Source | undefined {
  return known.get(id);
}
