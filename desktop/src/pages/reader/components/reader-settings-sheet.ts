import { SETTING_BOUNDS, type ReaderBackground } from "../../../api/bindings";
import { switchSetting } from "../../../components/settings-form";
import { openSideSheet } from "../../../components/sheet";
import { N_, t } from "../../../i18n";
import { store } from "../../../state/store";
import { el } from "../../../utils/dom";
import { whileConnected } from "../../../utils/lifecycle";
import type { ReaderMenuViewModel } from "../view-model";
import { readerModeGrid } from "./reader-pickers";

const BACKGROUND_LABELS: Array<[ReaderBackground, string]> = [
  ["Black", N_("Black")],
  ["Gray", N_("Gray")],
  ["White", N_("White")],
  ["System", N_("Automatic")],
];

function sheetHeading(text: string): HTMLElement {
  return el("h3", { class: "sheet-heading" }, text);
}

function sliderSetting(label: string, valueLabel: (v: number) => string, key: "reader_auto_scroll_speed" | "reader_dimmer", step: number): HTMLElement {
  const [min, max] = SETTING_BOUNDS[key];
  const value = store.state.settings[key] ?? min;
  const badge = el("span", { class: "value-badge" }, valueLabel(value));
  const input = el("input", { type: "range", min: String(min), max: String(max), step: String(step), value: String(value) }) as HTMLInputElement;
  input.addEventListener("input", () => {
    const v = Number(input.value);
    badge.textContent = valueLabel(v);
    store.previewSettings({ [key]: v });
  });
  input.addEventListener("change", () => void store.patchSettings({ [key]: Number(input.value) }));
  return el("div", { class: "slider-item" }, el("div", { class: "slider-head" }, el("span", {}, label), badge), input);
}

function seriesModeGrid(vm: ReaderMenuViewModel): HTMLElement {
  const build = () => readerModeGrid(vm.readerModes, vm.seriesReaderMode, (mode) => vm.setMangaReaderMode(mode));
  const grid = build();
  whileConnected(grid, vm.manga.subscribe(() => grid.replaceChildren(...build().childNodes)));
  return grid;
}

function backgroundChips(vm: ReaderMenuViewModel): HTMLElement {
  const chips = BACKGROUND_LABELS.map(
    ([background, label]) => [background, el("button", { class: "chip filter-chip", onClick: () => vm.setBackground(background) }, t(label))] as const,
  );
  const draw = () => {
    for (const [background, chip] of chips) chip.classList.toggle("selected", background === store.state.settings.reader_background);
  };
  draw();
  const row = el("div", { class: "chip-row" }, ...chips.map(([, chip]) => chip));
  whileConnected(row, store.select((s) => [s.settings.reader_background] as const, draw));
  return row;
}

export function openReaderSettingsSheet(vm: ReaderMenuViewModel): void {
  const modePage = () =>
    el(
      "div",
      { class: "sheet-section" },
      sheetHeading(t("For this series")),
      seriesModeGrid(vm),
      sheetHeading(t("Background")),
      backgroundChips(vm),
    );
  const generalPage = () =>
    el(
      "div",
      { class: "sheet-section" },
      sliderSetting(t("Auto-scroll speed"), (v) => String(v), "reader_auto_scroll_speed", 1),
      switchSetting(t("Show page number"), "reader_show_page_number").node,
    );
  const filterPage = () =>
    el(
      "div",
      { class: "sheet-section" },
      sliderSetting(t("Dim pages"), (v) => `${Math.round(v * 100)}%`, "reader_dimmer", 0.01),
    );
  openSideSheet(t("Reader settings"), [
    { label: t("Reading mode"), render: modePage },
    { label: t("General"), render: generalPage },
    { label: t("Filter"), render: filterPage, clearScrim: true },
  ]);
}
