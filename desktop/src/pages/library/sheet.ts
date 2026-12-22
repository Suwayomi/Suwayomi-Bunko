import type { SettingsPatch, Sort } from "../../api/bindings";
import { gridSlider } from "../../components/grid-zoom";
import { openSideSheet } from "../../components/sheet";
import { t, N_ } from "../../i18n";
import { store } from "../../state/store";
import { el } from "../../utils/dom";
import { triStateRow, sortRow, radioRow, checkRow } from "../../components/sheet-rows";
import { DISPLAY_MODES } from "../../utils/choices";

type FilterKey = "filter_downloaded" | "filter_unread" | "filter_completed" | "filter_started" | "filter_bookmarked";

const FILTERS: Array<[FilterKey, string]> = [
  ["filter_downloaded", N_("Downloaded")],
  ["filter_unread", N_("Unread")],
  ["filter_started", N_("Started")],
  ["filter_bookmarked", N_("Bookmarked")],
  ["filter_completed", N_("Completed")],
];

const SORTS: Array<[Sort, string]> = [
  ["ALPHABETICAL", N_("Alphabetically")],
  ["UNREAD", N_("Unread count")],
  ["DATE_ADDED", N_("Date added")],
  ["LAST_READ", N_("Last read")],
  ["LATEST_CHAPTER", N_("Latest uploaded chapter")],
  ["LATEST_FETCHED", N_("Latest fetched chapter")],
  ["LAST_UPDATE_CHECK", N_("Last update check")],
  ["TOTAL_CHAPTERS", N_("Total chapters")],
  ["DOWNLOADED", N_("Downloaded chapters")],
];

function filterTab(): HTMLElement {
  const list = el("div", { class: "sheet-list" });
  const draw = () => {
    list.replaceChildren(
      ...FILTERS.map(([key, label]) => triStateRow(t(label), store.state.settings[key], (next) => (void store.patchSettings({ [key]: next }), draw()))),
    );
  };
  draw();
  return list;
}

function sortTab(): HTMLElement {
  const list = el("div", { class: "sheet-list" });
  const draw = () => {
    const { sort_mode, sort_ascending } = store.state.settings;
    list.replaceChildren(
      ...SORTS.map(([sort, label]) =>
        sortRow(t(label), sort === sort_mode, sort_ascending, () => (void store.patchSettings(sort === sort_mode ? { sort_ascending: !sort_ascending } : { sort_mode: sort, sort_ascending: true }), draw())),
      ),
    );
  };
  draw();
  return list;
}

function displayTab(): HTMLElement {
  const box = el("div", { class: "sheet-list" });
  const draw = () => {
    const s = store.state.settings;
    const fixed = s.grid_columns > 0;
    const slider = fixed ? gridSlider("grid_columns", t("Columns")) : gridSlider("grid_size", t("Cover size"));
    const check = (label: string, value: boolean, patch: (v: boolean) => SettingsPatch) => checkRow(label, value, (v) => void store.patchSettings(patch(v)));
    box.replaceChildren(
      el("h3", { class: "sheet-heading" }, t("Display mode")),
      ...DISPLAY_MODES.map(([mode, label]) => radioRow(t(label), mode === s.display_mode, () => (void store.patchSettings({ display_mode: mode }), draw()))),
      el("h3", { class: "sheet-heading" }, fixed ? t("Columns") : t("Cover size"), el("span", { class: "muted" }, t("Ctrl + scroll"))),
      el("div", { class: "sheet-row" }, slider),
      el("h3", { class: "sheet-heading" }, t("Badges")),
      check(t("Unread chapters"), s.unread_badge, (v) => ({ unread_badge: v })),
      check(t("Downloaded chapters"), s.download_badge, (v) => ({ download_badge: v })),
      check(t("Language"), s.language_badge, (v) => ({ language_badge: v })),
      check(t("Local manga"), s.local_badge, (v) => ({ local_badge: v })),
      el("h3", { class: "sheet-heading" }, t("Other")),
      check(t("Show continue reading"), s.show_continue_reading, (v) => ({ show_continue_reading: v })),
    );
  };
  draw();
  return box;
}

export function openLibrarySheet(): void {
  openSideSheet(t("Library"), [
    { label: t("Filter"), render: filterTab },
    { label: t("Sort"), render: sortTab },
    { label: t("Display"), render: displayTab },
  ]);
}
