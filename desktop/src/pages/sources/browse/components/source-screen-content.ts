import type { Manga } from "../../../../api/bindings";
import { emptyState } from "../../../../components/empty-state";
import { gridZoom } from "../../../../components/grid-zoom";
import { toolbar } from "../../../../components/toolbar";
import { t } from "../../../../i18n";
import { matchesKey } from "../../../../state/key-bindings";
import { store } from "../../../../state/store";
import { el } from "../../../../utils/dom";
import { icon } from "../../../../utils/icons";
import { patchKeyed, resetKeyed } from "../../../../utils/keyed";
import { onWindow, whileConnected } from "../../../../utils/lifecycle";
import type { SourcePager } from "../source-pager";
import type { SourceScreenViewModel } from "../view-model";
import { activeCountOf } from "../filter/model";
import { filterCountBadge, openSourceFiltersSheet } from "../filter/source-filters-sheet";
import type { SourceFiltersViewModel } from "../filter/view-model";
import { libraryToggle } from "./library-toggle";
import { sourceMangaCard, sourceMangaVersion } from "./source-manga-grid";
import { popupMenu, type MenuItem } from "../../../../components/popup-menu";
import { filterChip } from "../../../../components/chip";
import { skeletonGrid } from "../../../../components/skeleton";
import { DISPLAY_MODES } from "../../../../utils/choices";
import { FrameBatch } from "../../../../utils/frame-batch";

const LOAD_AHEAD_PX = 800;

type Phase = "loading" | "failed" | "empty" | "loaded";

function displayModeMenu(vm: SourceScreenViewModel): HTMLElement {
  const button = el("button", { class: "icon-btn", title: t("Display mode"), "aria-label": t("Display mode") }, icon(vm.displayMode === "List" ? "rows" : "grid"));
  return popupMenu(button, () => DISPLAY_MODES.map(([mode, label]): MenuItem => [t(label), () => vm.selectDisplayMode(mode), mode === vm.displayMode])).anchor;
}

export function sourceScreenContent(
  host: HTMLElement,
  vm: SourceScreenViewModel,
  filterVm: SourceFiltersViewModel,
  onMangaClick: (manga: Manga) => void,
): void {
  const source = vm.source;
  const bar = toolbar({
    title: source.name,
    back: true,
    search: {
      placeholder: t("Search {source}", { source: source.name }),
      label: t("Search"),
      value: vm.sourceSearchQuery.value ?? "",
      onInput: (value) => vm.search(value),
      onSubmit: () => vm.submitSearch(),
      onClear: () => vm.clearSearch(),
    },
    actions: [
      { icon: "search", label: t("Search"), shortcut: "search", onClick: () => bar.search?.open() },
      ...(source.is_configurable
        ? [{ icon: "settings" as const, label: t("Source settings"), onClick: () => store.navigate("source-settings", { sourceId: source.id, name: source.display_name }) }]
        : []),
    ],
  });

  const chips = el("div", { class: "source-chips-row" });
  const grid = el("div", { class: "manga-grid", role: "list" });
  const footer = el("div", { class: "source-footer" });
  const sentinel = el("div", { class: "history-sentinel", "aria-hidden": "true" });
  const body = el("div", { class: "library-body source-body" });
  host.append(el("div", { class: "library-screen" }, bar.root, chips, body));

  const onLongClick = libraryToggle({
    categories: () => vm.categories.value,
    findDuplicates: (manga) => vm.libraryActions.duplicates(manga),
    onAdd: (manga, categories) => vm.addToLibrary(manga, categories),
    onCreateCategory: (name) => vm.createCategory(name),
    onRemove: (manga) => vm.removeFromLibrary(manga),
  });

  const setMode = (latest: boolean) => {
    if (vm.activeFilters.value > 0) filterVm.resetFilters();
    vm.activeFilters.value = 0;
    vm.setMode(latest);
  };
  const applyFilters = () => {
    const applied = structuredClone(filterVm.filters.value);
    vm.activeFilters.value = activeCountOf(applied);
    vm.updateFilters(applied);
    vm.setUsingFilters(true);
    closeFilters?.();
    vm.submitSearch();
  };
  const resetFilters = () => {
    filterVm.resetFilters();
    vm.updateFilters([]);
    vm.setUsingFilters(false);
    if (vm.activeFilters.value > 0) vm.submitSearch();
    vm.activeFilters.value = 0;
  };
  let closeFilters: (() => void) | null = null;
  const showFilters = () => {
    closeFilters = openSourceFiltersSheet(filterVm, applyFilters, resetFilters);
  };

  const drawChips = () => {
    const latest = vm.isLatest.value;
    const searching = vm.isSearching.value;
    const active = vm.activeFilters.value;
    const filters =
      filterVm.filterButtonEnabled && !latest
        ? filterChip(t("Filter"), filterVm.showingFilters.value || active > 0, showFilters, "filter")
        : null;
    if (filters && active > 0) filters.append(filterCountBadge(active));
    chips.replaceChildren(
      el(
        "div",
        { class: "chip-scroll" },
        filterChip(t("Popular"), !latest && !searching, () => setMode(false), "favoriteFilled"),
        source.supports_latest ? filterChip(t("Latest"), latest && !searching, () => setMode(true), "newReleases") : null,
        filters,
      ),
      displayModeMenu(vm),
    );
  };

  const applyGridVars = () => {
    const s = store.state.settings;
    grid.dataset.mode = s.catalog_display_mode;
    grid.style.setProperty("--grid-size", `${s.grid_size}px`);
  };

  let phase: Phase | null = null;
  const showPhase = (next: Phase, build: () => Node[]) => {
    if (phase === next) return;
    phase = next;
    resetKeyed(grid);
    body.replaceChildren(...build());
  };

  const drawFooter = (pager: SourcePager) => {
    if (!pager.hasNextPage.value) {
      footer.replaceChildren();
      return;
    }
    if (pager.pageFailed.value) {
      footer.replaceChildren(
        el("p", { class: "muted" }, t("Something went wrong. Try again")),
        el("button", { class: "btn btn-tonal", onClick: retry }, t("Retry")),
      );
      return;
    }
    footer.replaceChildren(el("div", { class: "manga-grid source-more", "data-mode": store.state.settings.catalog_display_mode }, skeletonGrid(6)));
    footer.querySelector<HTMLElement>(".manga-grid")?.style.setProperty("--grid-size", `${store.state.settings.grid_size}px`);
  };

  const retry = () => {
    vm.loadNextPage();
    if (!filterVm.loading.value && filterVm.filters.value.length === 0) filterVm.resetFilters();
  };

  let restored = false;
  const draw = (pager: SourcePager) => {
    applyGridVars();
    const mangas = pager.mangas.value;
    if (pager.loading.value) {
      showPhase("loading", () => {
        const skeleton = el("div", { class: "manga-grid", "data-mode": store.state.settings.catalog_display_mode }, skeletonGrid());
        skeleton.style.setProperty("--grid-size", `${store.state.settings.grid_size}px`);
        return [skeleton];
      });
      return;
    }
    if (mangas.length === 0 && pager.pageFailed.value) {
      showPhase("failed", () => [emptyState({ error: true, message: t("Something went wrong. Try again"), action: { label: t("Retry"), onClick: retry } })]);
      return;
    }
    if (mangas.length === 0) {
      showPhase("empty", () => [emptyState({ message: t("No results found"), icon: "searchOff", action: { label: t("Retry"), onClick: () => vm.refresh() } })]);
      return;
    }
    showPhase("loaded", () => [grid, footer, sentinel]);
    const mode = store.state.settings.catalog_display_mode;
    patchKeyed(grid, mangas, (m) => String(m.id), (m) => sourceMangaVersion(m, mode), (m) => sourceMangaCard(m, mode, { onClick: onMangaClick, onLongClick }));
    drawFooter(pager);
    if (!restored) {
      restored = true;
      body.scrollTop = vm.scrollTop;
    }
    checkNearEnd();
  };

  const nearEnd = new IntersectionObserver(
    (seen) => {
      if (seen.some((s) => s.isIntersecting) && !vm.pager.value.pageFailed.value) vm.loadNextPage();
    },
    { root: body, rootMargin: `0px 0px ${LOAD_AHEAD_PX}px 0px` },
  );
  nearEnd.observe(sentinel);
  const checkNearEnd = () => {
    const pager = vm.pager.value;
    if (pager.pageFailed.value || !pager.hasNextPage.value) return;
    if (body.scrollHeight - body.scrollTop - body.clientHeight < LOAD_AHEAD_PX) vm.loadNextPage();
  };
  body.addEventListener("scroll", () => (vm.scrollTop = body.scrollTop), { passive: true });

  const batch = new FrameBatch<"grid" | "chips">((parts) => {
    if (!host.isConnected) return;
    if (parts.has("chips")) drawChips();
    if (parts.has("grid")) draw(vm.pager.value);
  });
  const redraw = () => batch.mark("grid");
  const redrawChips = () => batch.mark("chips");

  let unsubscribePager: Array<() => void> = [];
  const watchPager = (pager: SourcePager) => {
    for (const off of unsubscribePager) off();
    restored = false;
    unsubscribePager = [pager.mangas.subscribe(redraw), pager.loading.subscribe(redraw), pager.hasNextPage.subscribe(redraw), pager.pageFailed.subscribe(redraw)];
    redraw();
  };

  whileConnected(
    host,
    vm.pager.collect(watchPager),
    vm.isLatest.subscribe(redrawChips),
    vm.isSearching.subscribe(redrawChips),
    vm.activeFilters.subscribe(redrawChips),
    filterVm.filters.subscribe(redrawChips),
    filterVm.showingFilters.subscribe(redrawChips),
    () => unsubscribePager.forEach((off) => off()),
    () => nearEnd.disconnect(),
    () => batch.cancel(),
    store.select(
      (s) => [s.settings.catalog_display_mode, s.settings.grid_size] as const,
      () => batch.mark("chips", "grid"),
    ),
  );
  batch.mark("chips", "grid");
  batch.flush();

  const onKey = (ev: KeyboardEvent) => {
    if (matchesKey(ev, "search")) {
      ev.preventDefault();
      bar.search?.open();
    } else if (matchesKey(ev, "refresh")) {
      ev.preventDefault();
      vm.refresh();
    }
  };
  whileConnected(host, onWindow("keydown", onKey));

  gridZoom(body, { columns: false });
}

