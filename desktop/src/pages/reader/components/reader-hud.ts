import { DEFAULT_READER_MODE, type ImageScale, type ReaderModeSettings } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { popupMenu, type MenuItem } from "../../../components/popup-menu";
import { N_, t } from "../../../i18n";
import { store } from "../../../state/store";
import { isVertical } from "../../../utils/direction";
import { el, setText } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { sameValues } from "../../../utils/same";
import type { ReaderItem } from "../model/reader-item";
import { indexOfItem, type ReaderMenuViewModel } from "../view-model";
import { readerModePickerDialog } from "./reader-pickers";
import { openReaderSettingsSheet } from "./reader-settings-sheet";

const QUICK_SCALES: Array<[ImageScale, string]> = [
  ["FitScreen", N_("Fit Screen")],
  ["FitWidth", N_("Fit to width")],
  ["FitHeight", N_("Fit to height")],
  ["OriginalSize", N_("Original size")],
];

function hudButton(iconName: Parameters<typeof icon>[0], label: string, onClick?: () => void, active = false): HTMLButtonElement {
  return el("button", { class: `icon-btn hud-btn${active ? " active" : ""}`, title: label, "aria-label": label, onClick }, icon(iconName));
}

export interface HudBar {
  element: HTMLElement;
  update: () => void;
}

export function readerTopBar(vm: ReaderMenuViewModel, onBack: () => void): HudBar {
  const bar = el("div", { class: "reader-top-bar" });
  let shown: unknown[] | null = null;
  const update = () => {
    const chapter = vm.chapter?.chapter;
    const realUrl = chapter?.real_url ?? null;
    const incognito = store.state.settings.incognito;
    const next = [vm.mangaTitle, chapter?.id, chapter?.name, realUrl, incognito];
    if (sameValues(shown, next)) return;
    shown = next;
    bar.replaceChildren(
      hudButton("back", t("Back"), onBack),
      el("div", { class: "reader-titles" }, el("div", { class: "reader-title" }, vm.mangaTitle), el("div", { class: "reader-subtitle" }, chapter?.name ?? "")),
      ...[
        incognito ? el("span", { class: "reader-incognito", title: t("Incognito mode") }, icon("incognito")) : null,
        realUrl ? hudButton("globe", t("Open in browser"), () => void ipc.openUrl(realUrl)) : null,
      ].filter((node): node is HTMLElement => node !== null),
      hudButton("fullscreen", t("Full screen"), () => void ipc.toggleFullscreen()),
    );
  };
  update();
  return { element: bar, update };
}

function chapterPages(vm: ReaderMenuViewModel): { pages: ReaderItem[]; currentIndex: number } {
  const chapter = vm.chapter;
  const all = vm.pages.value;
  const pages = all.filter((p) => p.kind === "page" && p.chapter === chapter);
  const current = vm.currentPage.value;
  let currentIndex = 0;
  if (current?.kind === "page" && current.chapter === chapter) currentIndex = current.index2;
  else if (current?.kind === "separator" && current.previousChapter === chapter) currentIndex = pages.length - 1;
  return { pages, currentIndex };
}

export function readerPageNumber(vm: ReaderMenuViewModel): HudBar {
  const element = el("div", { class: "reader-page-number", "aria-hidden": "true" });
  const update = () => {
    const current = vm.currentPage.value;
    const { pages, currentIndex } = chapterPages(vm);
    const shown = store.state.settings.reader_show_page_number && !vm.readerSettingsMenuOpen.value && pages.length > 0 && current !== null;
    element.classList.toggle("shown", shown);
    if (shown) setText(element, `${currentIndex + 1} / ${pages.length}`);
  };
  update();
  return { element, update };
}

interface Updating {
  element: HTMLElement;
  update: (currentIndex: number) => void;
}

function chapterNavigator(vm: ReaderMenuViewModel, isRtl: boolean, pages: ReaderItem[]): Updating {
  const left = hudButton("skipPrevious", isRtl ? t("Next chapter") : t("Previous chapter"), () => (isRtl ? vm.moveNextChapter() : vm.movePrevChapter()));
  const right = hudButton("skipNext", isRtl ? t("Previous chapter") : t("Next chapter"), () => (isRtl ? vm.movePrevChapter() : vm.moveNextChapter()));
  const slider = pages.length > 1 ? pageSlider(vm, pages, isRtl) : null;
  const update = (currentIndex: number) => {
    const hasPrevious = vm.previousChapter !== null;
    const hasNext = vm.nextChapter !== null;
    left.disabled = isRtl ? !hasNext : !hasPrevious;
    right.disabled = isRtl ? !hasPrevious : !hasNext;
    slider?.update(currentIndex);
  };
  return { element: el("div", { class: "chapter-navigator" }, left, slider?.element ?? el("div", { class: "slider-spacer" }), right), update };
}

function pageSlider(vm: ReaderMenuViewModel, pages: ReaderItem[], isRtl: boolean): Updating {
  const count = pages.length;
  const current = el("span", { class: "page-number" });
  const input = el("input", { type: "range", min: "0", max: String(count - 1), step: "1", "aria-label": t("Page") }) as HTMLInputElement;
  if (isRtl) input.dir = "rtl";
  let dragging = false;
  let lastSent = -1;
  const finish = () => {
    dragging = false;
    lastSent = -1;
  };
  input.addEventListener("pointerdown", () => (dragging = true));
  input.addEventListener("input", () => {
    dragging = true;
    const index = Number(input.value);
    current.textContent = String(index + 1);
    if (index === lastSent) return;
    lastSent = index;
    vm.navigateTo(indexOfItem(vm.pages.value, pages[index]));
  });
  input.addEventListener("change", finish);
  input.addEventListener("pointerup", finish);
  input.addEventListener("pointercancel", finish);
  const update = (currentIndex: number) => {
    if (dragging) return;
    const index = Math.min(Math.max(currentIndex, 0), count - 1);
    input.value = String(index);
    current.textContent = String(index + 1);
  };
  return { element: el("div", { class: `page-slider${isRtl ? " rtl" : ""}` }, current, input, el("span", { class: "page-number" }, String(count))), update };
}

function scalePicker(selected: ImageScale, onSelect: (scale: ImageScale) => void): HTMLElement {
  const items = () => QUICK_SCALES.map(([scale, label]): MenuItem => [t(label), () => onSelect(scale), scale === selected]);
  return popupMenu(hudButton("fitScreen", t("Image Scale")), items, { above: true }).anchor;
}

function quickActions(vm: ReaderMenuViewModel, mode: ReaderModeSettings): HTMLElement {
  const series = vm.seriesReaderMode;
  const vertical = isVertical(mode.direction);
  return el(
    "div",
    { class: "quick-actions" },
    hudButton(
      mode.continuous ? "viewDay" : "book",
      t("Reader Mode"),
      () => readerModePickerDialog(vm.readerModes, series, (picked) => vm.setMangaReaderMode(picked)),
      series !== DEFAULT_READER_MODE,
    ),
    mode.continuous
      ? vertical
        ? hudButton(vm.autoScroll.value ? "pause" : "play", t("Auto-scroll"), () => vm.setAutoScroll(!vm.autoScroll.value), vm.autoScroll.value)
        : null
      : scalePicker(mode.image_scale, (scale) => vm.setImageScale(scale)),
    hudButton("settingsOutline", t("Reader settings"), () => openReaderSettingsSheet(vm)),
  );
}

export function readerBottomBar(vm: ReaderMenuViewModel): HudBar {
  const bar = el("div", { class: "reader-bottom-bar" });
  let shownMode: ReaderModeSettings | null = null;
  let shown: unknown[] | null = null;
  let navigator: Updating | null = null;
  const update = () => {
    const mode = vm.readerModeSettings.value;
    if (!mode) return;
    const { pages, currentIndex } = chapterPages(vm);
    const next = [vm.seriesReaderMode, vm.autoScroll.value, vm.chapter?.chapter.id, pages.length];
    if (!navigator || !sameValues(shownMode, mode) || !sameValues(shown, next)) {
      shownMode = mode;
      shown = next;
      navigator = chapterNavigator(vm, mode.direction === "Left", pages);
      bar.replaceChildren(navigator.element, quickActions(vm, mode));
    }
    navigator.update(currentIndex);
  };
  update();
  return { element: bar, update };
}
