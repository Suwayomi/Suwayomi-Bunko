import type { Manga } from "../../../api/bindings";
import { connectionErrorState } from "../../../components/connection-error";
import { emptyState } from "../../../components/empty-state";
import { skeletonGrid } from "../../../components/skeleton";
import { setCount } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { store } from "../../../state/store";
import { el } from "../../../utils/dom";
import { keyedNode, patchKeyed, resetKeyed } from "../../../utils/keyed";
import { filterActive, matchesSearch, searchWords } from "../model";
import type { LibraryScreenViewModel } from "../view-model";
import { mangaCard, mangaVersion, openManga, syncCardSelected, type MangaCardHandlers } from "./library-manga-grid";

interface LibraryPager {
  root: HTMLElement;
  draw(): void;
  drawSearch(): void;
  drawSelection(): void;
  reset(): void;
}

export function libraryPager(vm: LibraryScreenViewModel, count: HTMLElement, openSheet: () => void): LibraryPager {
  const grid = el("div", { class: "manga-grid", role: "list" });
  const noMatch = el("div", { class: "library-no-match", hidden: true });
  const root = el("div", { class: "library-body" }, grid, noMatch);
  let marked = new Set<number>();

  const handlers: MangaCardHandlers = {
    onClick: (m, ev) => {
      if (!vm.selection.click(m.id, ev)) openManga(m);
    },
    onContextMenu: (m, ev) => {
      ev.preventDefault();
      vm.selection.extend(m.id);
    },
  };

  const applyGridVars = () => {
    const s = store.state.settings;
    grid.dataset.mode = s.display_mode;
    grid.style.setProperty("--grid-size", `${s.grid_size}px`);
    grid.style.setProperty("--grid-columns", String(s.grid_columns));
    grid.toggleAttribute("data-columns", s.grid_columns > 0);
  };

  const showState = (node: Node) => {
    resetKeyed(grid);
    marked = new Set();
    noMatch.hidden = true;
    grid.replaceChildren(node);
  };

  const noMatchState = () => {
    const query = vm.query.trim();
    return emptyState({
      message: t("No matches for your search or filters"),
      icon: "searchOff",
      action: query
        ? { label: t("Search globally"), onClick: () => store.navigate("global-search", { query }) }
        : filterActive(store.state.settings)
          ? { label: t("Filters"), onClick: openSheet }
          : undefined,
    });
  };

  const applySearch = (shown: readonly Manga[]) => {
    const words = searchWords(vm.query);
    let matches = 0;
    for (const m of shown) {
      const node = keyedNode(grid, String(m.id)) as HTMLElement | undefined;
      const hit = matchesSearch(m, words);
      if (hit) matches++;
      if (node && node.hidden === hit) node.hidden = !hit;
    }
    const none = shown.length > 0 && matches === 0;
    if (none) noMatch.replaceChildren(noMatchState());
    noMatch.hidden = !none;
  };

  return {
    root,
    draw() {
      applyGridVars();
      const category = vm.current();
      const all = category ? vm.mangaOf(category.id) : undefined;
      if (!category || !all) {
        setCount(count, null);
        const tabError = category && vm.tabError(category.id);
        if (vm.load.kind === "failed") showState(connectionErrorState(vm.load.error, () => void vm.loadAll(true)));
        else if (tabError) showState(connectionErrorState(tabError.error, () => vm.loadTab()));
        else if (!grid.firstElementChild?.classList.contains("skeleton")) showState(skeletonGrid());
        return;
      }
      setCount(count, all.length);
      const shown = vm.shown(category);
      if (shown.length === 0) {
        const filtered = all.length > 0;
        showState(
          emptyState({
            message: filtered ? t("No titles match your filters.") : t("This category is empty."),
            icon: filtered ? "searchOff" : "collectionsBookmarkOutline",
            action: filtered && filterActive(store.state.settings) ? { label: t("Filters"), onClick: openSheet } : undefined,
          }),
        );
        return;
      }
      if (grid.firstElementChild && !grid.firstElementChild.matches(".manga-card, .manga-row")) {
        grid.replaceChildren();
        resetKeyed(grid);
      }
      const s = store.state.settings;
      const picked = vm.selection;
      patchKeyed(
        grid,
        shown,
        (m) => String(m.id),
        (m) => mangaVersion(m, s),
        (m) => mangaCard(m, s, picked.has(m.id), handlers),
        (m, node) => syncCardSelected(node, picked.has(m.id)),
      );
      marked = new Set(picked.ids);
      applySearch(shown);
    },
    drawSearch() {
      applySearch(vm.shown());
    },
    drawSelection() {
      const picked = vm.selection.ids;
      for (const id of new Set([...marked, ...picked])) {
        const node = keyedNode(grid, String(id));
        if (node) syncCardSelected(node, picked.has(id));
      }
      marked = new Set(picked);
    },
    reset() {
      root.scrollTop = 0;
      resetKeyed(grid);
      marked = new Set();
      grid.replaceChildren();
    },
  };
}
