import type { Manga, Source } from "../../../../api/bindings";
import { connectionErrorState } from "../../../../components/connection-error";
import { emptyState } from "../../../../components/empty-state";
import { toolbar } from "../../../../components/toolbar";
import { t, languageLabel } from "../../../../i18n";
import { el } from "../../../../utils/dom";
import { icon } from "../../../../utils/icons";
import { imageUrl, coverImage } from "../../../../utils/images";
import { patchKeyed } from "../../../../utils/keyed";
import { whileConnected } from "../../../../utils/lifecycle";
import { store } from "../../../../state/store";
import { libraryToggle } from "../../browse/components/library-toggle";
import { sourceMangaCard, sourceMangaVersion } from "../../browse/components/source-manga-grid";
import type { GlobalSearchViewModel, Search } from "../view-model";
import { filterChip } from "../../../../components/chip";
import { LOCAL_SOURCE_LANG } from "../../../../state/sources";

interface GlobalSearchHandlers {
  onSourceClick: (source: Source) => void;
  onMangaClick: (manga: Manga) => void;
  onMangaLongClick?: (manga: Manga) => void;
  title?: string;
}

function skeleton(): HTMLElement {
  return el(
    "div",
    { class: "global-search-row skeleton", "aria-hidden": "true" },
    ...Array.from({ length: 4 }, () => el("div", { class: "global-search-skeleton" }, el("span", { class: "shimmer cover-block" }), el("span", { class: "shimmer line" }), el("span", { class: "shimmer line short" }))),
  );
}

function searchVersion(search: Search): string {
  if (search.kind === "success") return `s:${search.mangaList.map((m) => sourceMangaVersion(m, "ComfortableGrid")).join(",")}`;
  if (search.kind === "failure") return `f:${search.message}`;
  return "searching";
}

function globalSearchItem(source: Source, search: Search, handlers: GlobalSearchHandlers, onLongClick: (m: Manga) => void): HTMLElement {
  const header = el(
    "button",
    { class: "global-search-source", onClick: () => handlers.onSourceClick(source), title: t("Open {source}", { source: source.name }) },
    el("span", { class: "source-icon small" }, coverImage(imageUrl(source.icon_url))),
    el(
      "span",
      { class: "source-text" },
      el("span", { class: "source-name" }, source.name),
      source.lang !== LOCAL_SOURCE_LANG ? el("span", { class: "muted small" }, languageLabel(source.lang)) : null,
    ),
    icon("arrowForward"),
  );
  let results: HTMLElement;
  if (search.kind === "searching") results = skeleton();
  else if (search.kind === "failure")
    results = el("div", { class: "global-search-failure" }, icon(search.noResults ? "searchOff" : "errorOutline"), el("span", {}, search.message));
  else
    results = el(
      "div",
      { class: "global-search-row", role: "list" },
      ...search.mangaList.map((m) => sourceMangaCard(m, "ComfortableGrid", { onClick: handlers.onMangaClick, onLongClick })),
    );
  return el("section", { class: "global-search-item" }, header, results);
}

export function globalSearchScreenContent(host: HTMLElement, vm: GlobalSearchViewModel, handlers: GlobalSearchHandlers): void {
  const bar = toolbar({
    title: handlers.title ?? t("Global search"),
    back: true,
    search: { placeholder: t("Search"), value: vm.query.value, alwaysOpen: true, onInput: (value) => vm.setQuery(value), onSubmit: (value) => vm.startSearch(value) },
  });
  const chips = el("div", { class: "source-chips-row" });
  const list = el("div", { class: "global-search-list" });
  const body = el("div", { class: "history-body global-search-body" }, list);
  host.append(el("div", { class: "library-screen" }, bar.root, chips, body));

  const onLongClick = handlers.onMangaLongClick ?? libraryToggle({
    categories: () => vm.categories.value,
    findDuplicates: (manga) => vm.libraryActions.duplicates(manga),
    onAdd: (manga, categories) => vm.addToLibrary(manga, categories),
    onCreateCategory: (name) => vm.createCategory(name),
    onRemove: (manga) => vm.removeFromLibrary(manga),
  });

  const drawChips = () =>
    chips.replaceChildren(
      el(
        "div",
        { class: "chip-scroll" },
        filterChip(t("All"), !vm.pinnedOnly, () => vm.setPinnedOnly(false), "extension"),
        filterChip(t("Pinned"), vm.pinnedOnly, () => vm.setPinnedOnly(true), "pinFilled"),
      ),
    );

  let empty: HTMLElement | null = null;
  let shownError: { err: unknown } | null = null;
  const draw = () => {
    const failed = vm.sourcesError.value;
    if (failed) {
      if (failed !== shownError) {
        shownError = failed;
        empty = connectionErrorState(failed.err, () => vm.retrySources());
        body.replaceChildren(empty);
      }
      return;
    }
    if (shownError) {
      shownError = null;
      empty = null;
      body.replaceChildren(list);
    }
    const sources = vm.sources();
    if (vm.pinnedOnly && !vm.isLoading.value && sources.length === 0) {
      if (!empty) {
        empty = emptyState({ message: t("No pinned sources yet. Pin a source in Browse to search it here"), icon: "pinFilled" });
        body.replaceChildren(empty);
      }
      return;
    }
    if (empty) {
      empty = null;
      body.replaceChildren(list);
    }
    const results = vm.results.value;
    const state = (s: Source): Search => results.get(s.id) ?? { kind: "searching" };
    const ordered = [
      ...sources.filter((s) => state(s).kind === "success"),
      ...sources.filter((s) => state(s).kind === "searching"),
      ...sources.filter((s) => state(s).kind === "failure"),
    ];
    const atTop = body.scrollTop === 0;
    patchKeyed(
      list,
      ordered,
      (s) => s.id,
      (s) => `${s.name}|${s.icon_url}|${searchVersion(state(s))}`,
      (s) => globalSearchItem(s, state(s), handlers, onLongClick),
    );
    if (atTop) body.scrollTop = 0;
  };

  drawChips();
  draw();
  requestAnimationFrame(() => (body.scrollTop = vm.scrollTop));
  body.addEventListener("scroll", () => (vm.scrollTop = body.scrollTop), { passive: true });
  whileConnected(
    host,
    vm.results.subscribe(draw),
    vm.isLoading.subscribe(draw),
    vm.sourcesError.subscribe(draw),
    vm.installedSources.subscribe(draw),
    store.select(
      (s) => [s.settings.global_search_pinned_only, s.settings.pinned_sources, s.settings.enabled_langs] as const,
      () => {
        drawChips();
        draw();
      },
    ),
  );
  if (vm.query.value === "") bar.search?.input.focus();
}
