import { N_ } from "../i18n";
import { THEME_PRESETS, type AppSettings, type CustomColors, type ThemePreset } from "../api/bindings";
import { ipc } from "../api/ipc";
import { store } from "../state/store";

const LABELS: Record<ThemePreset, string> = {
  default: N_("Default"),
  washi: N_("Washi"),
  matcha: N_("Matcha"),
  yozakura: N_("Yozakura"),
  aizome: N_("Aizome"),
  kintsugi: N_("Kintsugi"),
  arcade: N_("Arcade"),
  newsprint: N_("Newsprint"),
  "coral-reef": N_("Coral Reef"),
};

export const THEMES = THEME_PRESETS.map((id) => ({ id, label: LABELS[id] }));

const darkQuery = window.matchMedia("(prefers-color-scheme: dark)");

export function isDark(settings: AppSettings): boolean {
  if (settings.theme_mode === "dark") return true;
  if (settings.theme_mode === "light") return false;
  return darkQuery.matches;
}

export function themeChoice(settings: AppSettings): { preset: ThemePreset; dark: boolean; pureBlack: boolean } {
  const dark = isDark(settings);
  return { preset: dark ? settings.theme_dark : settings.theme_light, dark, pureBlack: dark && settings.pure_black_dark_mode };
}

export function customColors(settings: AppSettings): CustomColors {
  return { primary: settings.color_primary, secondary: settings.color_secondary, tertiary: settings.color_tertiary };
}

export function hasCustomColors(settings: AppSettings): boolean {
  return Boolean(settings.color_primary || settings.color_secondary || settings.color_tertiary);
}

let customRun = 0;
let customNames: string[] = [];

function applyTheme(settings: AppSettings): void {
  const root = document.documentElement;
  const { preset, dark, pureBlack } = themeChoice(settings);
  root.dataset.theme = dark ? preset : `${preset}-light`;
  if (pureBlack) root.dataset.black = "";
  else delete root.dataset.black;
  const run = ++customRun;
  const clear = () => {
    for (const name of customNames) root.style.removeProperty(name);
    customNames = [];
  };
  if (!hasCustomColors(settings)) return clear();
  void ipc.customThemeTokens(preset, dark, pureBlack, customColors(settings)).then(
    (tokens) => {
      if (run !== customRun) return;
      clear();
      for (const [name, value] of tokens) root.style.setProperty(name, value);
      customNames = tokens.map(([name]) => name);
    },
    () => run === customRun && clear(),
  );
}

export function followTheme(): void {
  const apply = () => applyTheme(store.state.settings);
  apply();
  store.select(
    (s) =>
      [
        s.settings.theme_mode,
        s.settings.theme_light,
        s.settings.theme_dark,
        s.settings.pure_black_dark_mode,
        s.settings.color_primary,
        s.settings.color_secondary,
        s.settings.color_tertiary,
      ] as const,
    apply,
  );
  darkQuery.addEventListener("change", apply);
}

export function onSystemScheme(listener: () => void): () => void {
  darkQuery.addEventListener("change", listener);
  return () => darkQuery.removeEventListener("change", listener);
}
