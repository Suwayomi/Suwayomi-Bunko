import type { ChapterDisplay, ChapterSort } from "../../../api/bindings";
import { openSideSheet } from "../../../components/sheet";
import { N_, t } from "../../../i18n";
import { el } from "../../../utils/dom";
import type { MangaScreenViewModel } from "../view-model";
import { triStateRow, sortRow, radioRow } from "../../../components/sheet-rows";
import { filterChip } from "../../../components/chip";

const SORTS: Array<[ChapterSort, string]> = [
  ["SOURCE", N_("Source order")],
  ["NUMBER", N_("Chapter number")],
  ["UPLOAD_DATE", N_("Upload date")],
  ["ALPHABETICAL", N_("Alphabetical")],
];

const DISPLAYS: Array<[ChapterDisplay, string]> = [
  ["NAME", N_("Source title")],
  ["NUMBER", N_("Chapter number")],
];

function filterPage(vm: MangaScreenViewModel): HTMLElement {
  const box = el("div", { class: "sheet-list" });
  const draw = () => {
    const o = vm.chapterOptions;
    const scanlators = vm.view.scanlators;
    box.replaceChildren(
      triStateRow(t("Unread"), o.unread, (s) => (vm.setUnreadFilter(s), draw())),
      triStateRow(t("Downloaded"), o.downloaded, (s) => (vm.setDownloadedFilter(s), draw())),
      triStateRow(t("Bookmarked"), o.bookmarked, (s) => (vm.setBookmarkedFilter(s), draw())),
      ...(scanlators.length > 1
        ? [
            el(
              "h3",
              { class: "sheet-heading" },
              t("Scanlators"),
              o.excludedScanlators.length > 0
                ? el("button", { class: "btn btn-text", onClick: () => (vm.showAllScanlators(), draw()) }, t("Show all"))
                : null,
            ),
            el(
              "div",
              { class: "chip-row" },
              ...scanlators.map((name) => {
                const shown = !o.excludedScanlators.includes(name);
                return filterChip(name, shown, () => (vm.setScanlatorShown(name, !shown), draw()), shown ? "check" : null);
              }),
            ),
          ]
        : []),
    );
  };
  draw();
  return box;
}

function sortPage(vm: MangaScreenViewModel): HTMLElement {
  const box = el("div", { class: "sheet-list" });
  const draw = () => {
    const o = vm.chapterOptions;
    box.replaceChildren(
      ...SORTS.map(([sort, label]) => sortRow(t(label), sort === o.sort, !o.descending, () => (vm.setSort(sort), draw()))),
    );
  };
  draw();
  return box;
}

function displayPage(vm: MangaScreenViewModel): HTMLElement {
  const box = el("div", { class: "sheet-list" });
  const draw = () => {
    const o = vm.chapterOptions;
    box.replaceChildren(
      ...DISPLAYS.map(([display, label]) => radioRow(t(label), display === o.display, () => (vm.setDisplay(display), draw()))),
    );
  };
  draw();
  return box;
}

export function openChapterSettingsSheet(vm: MangaScreenViewModel): void {
  let close: () => void = () => undefined;
  const menu = el(
    "div",
    { class: "sheet-menu" },
    el("button", { class: "btn btn-text", onClick: () => vm.setOptionsAsDefault() }, t("Set as default")),
    el("button", { class: "btn btn-text", onClick: () => (vm.resetOptions(), close()) }, t("Reset to default")),
  );
  close = openSideSheet(
    t("Chapters"),
    [
      { label: t("Filter"), render: () => filterPage(vm) },
      { label: t("Sort"), render: () => sortPage(vm) },
      { label: t("Display"), render: () => displayPage(vm) },
    ],
    { headerActions: [menu] },
  );
}
