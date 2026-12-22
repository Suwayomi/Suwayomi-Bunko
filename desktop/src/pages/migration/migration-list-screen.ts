import type { Manga } from "../../api/bindings";
import { connectionErrorState } from "../../components/connection-error";
import { openDialog } from "../../components/dialog";
import { emptyState } from "../../components/empty-state";
import { popupMenu } from "../../components/popup-menu";
import { toolbar } from "../../components/toolbar";
import { t, tn } from "../../i18n";
import { store, type Route } from "../../state/store";
import { el } from "../../utils/dom";
import { icon } from "../../utils/icons";
import { mangaCoverUrl, coverImage } from "../../utils/images";
import { patchKeyed, resetKeyed } from "../../utils/keyed";
import { whileConnected } from "../../utils/lifecycle";
import { localDateOf, relativeDate } from "../../utils/relative-date";
import { matchedEntries, MigrationListViewModel, type MigrationEntry, type MigrationProgress } from "./migration-list-view-model";
import { migrationProgressDialog } from "./components/migration-progress-dialog";
import type { ChapterSummary } from "./migration-view-model";

const screens = new WeakMap<Route, MigrationListViewModel>();

function chapterLines(chapters: ChapterSummary): HTMLElement[] {
  if (chapters.kind === "loading") return [el("span", { class: "shimmer line" })];
  if (chapters.kind === "failed") return [];
  const { count, latestNumber, latestUpload } = chapters;
  const counted = tn("{n} chapter", "{n} chapters", count);
  const lines = [el("span", { class: "migration-card-line" }, latestNumber != null ? t("{chapters} · latest {number}", { chapters: counted, number: String(latestNumber) }) : counted)];
  if (latestUpload) lines.push(el("span", { class: "migration-card-line" }, t("Last chapter {date}", { date: relativeDate(localDateOf(latestUpload)) })));
  return lines;
}

function entryCard(manga: Manga, sourceName: string | null, chapters: ChapterSummary): HTMLElement {
  const img = coverImage(mangaCoverUrl(manga));
  return el(
    "button",
    { class: "migration-card", title: manga.title, onClick: () => store.navigate("manga", { mangaId: String(manga.id) }) },
    el("span", { class: "migration-card-top" }, el("span", { class: "cover" }, img), el("span", { class: "migration-card-title" }, manga.title)),
    el("span", { class: "migration-card-line" }, sourceName ?? t("Unknown")),
    ...chapterLines(chapters),
  );
}

function placeholder(text: string): HTMLElement {
  return el("div", { class: "migration-placeholder" }, el("span", {}, text));
}

function searchingCard(): HTMLElement {
  return el(
    "span",
    { class: "migration-card skeleton", role: "status", "aria-busy": "true", "aria-label": t("Searching…") },
    el("span", { class: "migration-card-top" }, el("span", { class: "cover shimmer" }), el("span", { class: "shimmer line wide" })),
    el("span", { class: "shimmer line short" }),
    el("span", { class: "shimmer line" }),
  );
}

function entryVersion(entry: MigrationEntry): string {
  const m = entry.match;
  return JSON.stringify([entry.manga.title, entry.manga.thumbnail_url_last_fetched, entry.sourceName, entry.chapters, m.kind, m.kind === "found" ? [m.manga.id, m.manga.title, m.sourceName, m.chapters] : null]);
}

export function renderMigrationListPage(host: HTMLElement, params: Record<string, string>): void {
  const route = store.getRoute();
  let vm = screens.get(route);
  if (!vm) {
    const ids = (params.mangaIds ?? "").split(",").map(Number).filter((n) => Number.isInteger(n) && n >= 0);
    vm = new MigrationListViewModel(ids, (params.sourceIds ?? "").split(",").filter((s) => s !== ""));
    screens.set(route, vm);
  } else {
    void vm.onShown();
  }
  const model = vm;

  const barSlot = el("div");
  const list = el("div", { class: "migration-list", role: "list" });
  const body = el("div", { class: "history-body" });
  host.append(el("div", { class: "library-screen" }, barSlot, body));

  const leave = () => {
    if (store.getRoute() === route) store.goBack(true);
  };
  const confirmStop = () =>
    openDialog({
      title: t("Stop migrating?"),
      body: [el("p", {}, t("The matches found so far will be lost."))],
      confirm: { label: t("Stop"), onClick: leave },
      dismissText: t("Cancel"),
    });
  const confirmAll = (replace: boolean) => {
    const matched = matchedEntries(model.state).length;
    openDialog({
      body: [
        el(
          "p",
          {},
          replace ? tn("Migrate {n} entry?", "Migrate {n} entries?", matched) : tn("Copy {n} entry?", "Copy {n} entries?", matched),
        ),
      ],
      confirm: { label: replace ? t("Migrate") : t("Copy"), onClick: () => void model.migrateAll(replace) },
      dismissText: t("Cancel"),
    });
  };

  function drawToolbar(): void {
    const state = model.state;
    const searched = state.kind === "loaded" ? state.searched : 0;
    const total = state.kind === "loaded" ? state.total : 0;
    const ready = !model.searching && matchedEntries(state).length > 0 && model.progress.value == null;
    const bar = toolbar({
      title: t("Migration ({searched}/{total})", { searched, total }),
      back: true,
      actions: [
        { icon: "contentCopy", label: t("Copy all"), onClick: () => confirmAll(false) },
        { icon: "doneAll", label: t("Migrate all"), onClick: () => confirmAll(true) },
      ],
    });
    for (const button of bar.actions.querySelectorAll("button")) button.disabled = !ready;
    barSlot.replaceChildren(bar.root);
  }

  const entryMenu = (entry: MigrationEntry) => {
    const button = el("button", { class: "icon-btn", title: t("More actions"), "aria-label": t("More actions") }, icon("moreVert"));
    const found = entry.match.kind === "found";
    return popupMenu(button, () => [
      [
        t("Search manually"),
        () => {
          model.searchManually(entry.manga.id);
          store.navigate("migration-search", { mangaId: String(entry.manga.id), title: entry.manga.title });
        },
      ],
      [t("Don't migrate"), () => model.skip(entry.manga.id)],
      ...(found
        ? ([
            [t("Migrate now"), () => void model.migrateNow(entry.manga.id, true)],
            [t("Copy now"), () => void model.migrateNow(entry.manga.id, false)],
          ] as Array<[string, () => void]>)
        : []),
    ]);
  };

  const row = (entry: MigrationEntry) => {
    const match = entry.match;
    const menu = entryMenu(entry);
    const node = el(
      "div",
      { class: "migration-entry", role: "listitem" },
      entryCard(entry.manga, entry.sourceName, entry.chapters),
      el("span", { class: "migration-arrow" }, icon("arrowForward")),
      match.kind === "searching"
        ? searchingCard()
        : match.kind === "notFound"
          ? placeholder(match.failure ?? t("No match found"))
          : entryCard(match.manga, match.sourceName, match.chapters),
      menu.anchor,
    );
    node.addEventListener("contextmenu", (ev) => {
      ev.preventDefault();
      menu.open();
    });
    return node;
  };

  function draw(): void {
    drawToolbar();
    const state = model.state;
    if (state.kind === "loading") {
      resetKeyed(list);
      body.replaceChildren(el("div", { class: "migration-list", "aria-hidden": "true" }, ...Array.from({ length: 4 }, () => el("div", { class: "migration-entry skeleton" }, el("span", { class: "shimmer migration-card" }), el("span", { class: "shimmer migration-card" })))));
      return;
    }
    if (state.kind === "failed") {
      resetKeyed(list);
      body.replaceChildren(connectionErrorState(state.error, () => model.retry()));
      return;
    }
    if (state.entries.length === 0) {
      resetKeyed(list);
      body.replaceChildren(emptyState({ message: t("Nothing to migrate"), icon: "swap" }));
      return;
    }
    if (list.parentElement !== body) body.replaceChildren(list);
    patchKeyed(list, state.entries, (e) => String(e.manga.id), entryVersion, row);
  }

  let progress: ReturnType<typeof migrationProgressDialog> | null = null;
  const drawProgress = (p: MigrationProgress | null) => {
    if (p && !progress) progress = migrationProgressDialog(p);
    else if (p) progress?.update(p);
    else {
      progress?.close();
      progress = null;
    }
    drawToolbar();
  };

  model.onFinished = leave;
  requestAnimationFrame(() => (body.scrollTop = model.scrollTop));
  body.addEventListener("scroll", () => (model.scrollTop = body.scrollTop), { passive: true });
  whileConnected(
    host,
    model.subscribe(draw),
    model.progress.subscribe(drawProgress),
    store.interceptBack(() => {
      if (model.progress.value) return true;
      if (!model.searching) return false;
      confirmStop();
      return true;
    }),
    store.select((s) => [s.settings.migration_hide_unmatched, s.settings.migration_hide_not_newer] as const, draw),
    () => {
      progress?.close();
      if (!store.isOnStack(route)) model.dispose();
    },
  );
  draw();
  drawProgress(model.progress.value);
}
