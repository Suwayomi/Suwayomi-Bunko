import type { AppSettings, ThemeMode } from "../../api/bindings";
import { openColorPickerDialog } from "../../components/color-picker-dialog";
import { settingRow, settingsSection, switchSetting, syncWithSettings, type Synced } from "../../components/settings-form";
import { icon } from "../../utils/icons";
import { toolbar } from "../../components/toolbar";
import { t, N_ } from "../../i18n";
import { store } from "../../state/store";
import { el } from "../../utils/dom";
import { whileConnected } from "../../utils/lifecycle";
import { isDark, onSystemScheme, THEMES } from "../../utils/theme";

const MODES: Array<[ThemeMode, string]> = [
  ["system", N_("Follow system")],
  ["light", N_("Light")],
  ["dark", N_("Dark")],
];

function themeModeSelector(): Synced<AppSettings> {
  const segments = MODES.map(([mode, label]) => {
    const node = el("button", { class: "segment", role: "radio", onClick: () => void store.patchSettings({ theme_mode: mode }) }, t(label));
    return { mode, node };
  });
  return {
    node: el("div", { class: "segmented", role: "radiogroup" }, ...segments.map((s) => s.node)),
    sync(s) {
      for (const { mode, node } of segments) {
        node.classList.toggle("active", s.theme_mode === mode);
        node.setAttribute("aria-checked", String(s.theme_mode === mode));
      }
    },
  };
}

function themeGrid(): Synced<AppSettings> {
  const options = THEMES.map((theme) => {
    const preview = el(
      "button",
      {
        class: "theme-preview",
        onClick: () => void store.patchSettings({ theme_light: theme.id, theme_dark: theme.id, color_primary: "", color_secondary: "", color_tertiary: "" }),
      },
      el("span", { class: "tp-bar" }),
      el("span", { class: "tp-cards" }, el("span", {}), el("span", {}), el("span", {})),
      el("span", { class: "tp-pill" }),
    );
    return { id: theme.id, preview, node: el("div", { class: "theme-option" }, preview, el("span", {}, t(theme.label))) };
  });
  return {
    node: el("div", { class: "theme-grid" }, ...options.map((o) => o.node)),
    sync(s) {
      const dark = isDark(s);
      for (const { id, preview } of options) {
        const selected = s.theme_dark === id;
        preview.dataset.preview = dark ? id : `${id}-light`;
        preview.classList.toggle("selected", selected);
        preview.setAttribute("aria-pressed", String(selected));
      }
    },
  };
}

type ColorKey = "color_primary" | "color_secondary" | "color_tertiary";

const COLORS: Array<[ColorKey, string, string, string]> = [
  ["color_primary", "--accent", N_("Primary"), N_("Displayed most frequently across your app")],
  ["color_secondary", "--secondary", N_("Secondary"), N_("Accents select parts of the UI")],
  ["color_tertiary", "--tertiary", N_("Tertiary"), N_("Contrasting marks: offline and overdue titles")],
];

function asHex(value: string): string | null {
  const text = value.trim();
  if (/^#[0-9a-f]{6}/i.test(text)) return text.slice(0, 7).toLowerCase();
  const rgb = /^rgba?\(\s*(\d+)[,\s]+(\d+)[,\s]+(\d+)/.exec(text);
  return rgb ? `#${rgb.slice(1, 4).map((n) => Number(n).toString(16).padStart(2, "0")).join("")}` : null;
}

function colorRow(key: ColorKey, token: string, label: string, hint: string): Synced<AppSettings> {
  let shown = "";
  const swatch = el("button", {
    class: "color-swatch",
    type: "button",
    "aria-label": t(label),
    onClick: () => openColorPickerDialog({ title: t(label), initial: shown, onSelected: (hex) => void store.patchSettings({ [key]: hex }) }),
  });
  const reset = el(
    "button",
    { class: "icon-btn", type: "button", title: t("Use the theme's colour"), "aria-label": t("Use the theme's colour"), onClick: () => void store.patchSettings({ [key]: "" }) },
    icon("refresh"),
  ) as HTMLButtonElement;
  const row = settingRow(t(label), t(hint), reset, swatch);
  return {
    node: row.node,
    sync(s) {
      reset.hidden = !s[key];
      requestAnimationFrame(() => {
        shown = s[key] || asHex(getComputedStyle(document.documentElement).getPropertyValue(token)) || "";
        swatch.style.setProperty("background", shown);
      });
    },
  };
}

export function renderAppearanceSettingsPage(host: HTMLElement): void {
  const mode = themeModeSelector();
  const grid = themeGrid();
  const colors = COLORS.map(([key, token, label, hint]) => colorRow(key, token, label, hint));
  const pureBlack = switchSetting(t("Pure black dark mode"), "pure_black_dark_mode", { hint: t("Black backgrounds for OLED screens") });
  const pureBlackCard = el("section", { class: "settings-card" }, pureBlack.node);
  const darkOnly: Synced<AppSettings> = {
    node: pureBlackCard,
    sync(s) {
      pureBlackCard.hidden = !isDark(s);
    },
  };
  const rows = [mode, grid, pureBlack, darkOnly, ...colors];
  rows.forEach((row) => row.sync(store.state.settings));
  whileConnected(
    host,
    syncWithSettings(rows),
    onSystemScheme(() => {
      for (const row of [grid, darkOnly, ...colors]) row.sync(store.state.settings);
    }),
  );
  const body = el("div", { class: "settings-form" }, settingsSection(t("Theme"), mode, grid), pureBlackCard, settingsSection(t("Colors"), ...colors));
  host.append(toolbar({ title: t("Appearance Settings"), back: true }).root, el("div", { class: "page-scroll" }, body));
}
