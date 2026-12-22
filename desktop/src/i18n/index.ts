import { ipc } from "../api/ipc";

let activeLang = "en";
let strings: Record<string, string> = {};

export function applyI18n(code: string, table: Record<string, string>): void {
  activeLang = code || "en";
  strings = table;
}

export async function initI18n(): Promise<void> {
  try {
    activeLang = (await ipc.uiLanguage()) || "en";
    strings = await ipc.languageStrings(activeLang);
  } catch {
    activeLang = "en";
    strings = {};
  }
}

export function uiLocale(): string {
  return activeLang;
}

export function languageName(code: string): string {
  try {
    return languageNames().of(code) ?? code;
  } catch {
    return code;
  }
}

let displayNames: { lang: string; names: Intl.DisplayNames } | null = null;

function languageNames(): Intl.DisplayNames {
  if (displayNames?.lang !== activeLang) displayNames = { lang: activeLang, names: new Intl.DisplayNames([activeLang], { type: "language" }) };
  return displayNames.names;
}

export function languageLabel(code: string): string {
  return code === "all" ? t("All") : languageName(code);
}

export function t(key: string, vars?: Record<string, string | number>): string {
  return fill(strings[key] ?? key, vars);
}

let pluralRules: { lang: string; rules: Intl.PluralRules } | null = null;

function plurals(): Intl.PluralRules {
  if (pluralRules?.lang !== activeLang) pluralRules = { lang: activeLang, rules: new Intl.PluralRules(activeLang) };
  return pluralRules.rules;
}

export function tn(one: string, other: string, n: number, vars?: Record<string, string | number>): string {
  const category = plurals().select(n);
  const text = strings[`${other}.${category}`] ?? strings[`${other}.other`] ?? (category === "one" ? one : other);
  return fill(text, { n: n.toLocaleString(activeLang), ...vars });
}

function fill(text: string, vars?: Record<string, string | number>): string {
  let out = text;
  if (vars) {
    for (const [k, v] of Object.entries(vars)) {
      out = out.replaceAll(`{${k}}`, String(v));
    }
  }
  return out;
}

export const N_ = (key: string): string => key;
