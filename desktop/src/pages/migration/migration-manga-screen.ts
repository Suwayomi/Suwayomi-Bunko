import type { Manga } from "../../api/bindings";
import { emptyState } from "../../components/empty-state";
import { toolbar } from "../../components/toolbar";
import { t, tn } from "../../i18n";
import { isActivation, matchesKey } from "../../state/key-bindings";
import { store } from "../../state/store";
import { el } from "../../utils/dom";
import { mangaCoverUrl, coverImage } from "../../utils/images";
import { keyedNode, patchKeyed, resetKeyed } from "../../utils/keyed";
import { onWindow, whileConnected } from "../../utils/lifecycle";
import { sourceMissingLabel } from "./components/source-missing-label";
import { quietDays } from "../../utils/release-activity";
import { MigrationMangaViewModel } from "./migration-manga-view-model";
import { connectionErrorState } from "../../components/connection-error";
import { SelectionModel, selectionToolbar } from "../../components/selection";

function cover(manga: Manga): HTMLElement {
  const img = coverImage(mangaCoverUrl(manga));
  return el("span", { class: "cover" }, img);
}

function skeleton(): HTMLElement {
  return el(
    "div",
    { class: "history-skeleton skeleton", "aria-hidden": "true" },
    ...Array.from({ length: 8 }, () => el("div", { class: "history-row migration-manga-row" }, el("span", { class: "shimmer cover" }), el("span", { class: "history-text" }, el("span", { class: "shimmer line" })))),
  );
}

export function renderMigrationMangaPage(host: HTMLElement, params: Record<string, string>): void {
  const sourceId = params.sourceId ?? "";
  const sourceName = params.name || null;
  const vm = new MigrationMangaViewModel(sourceId);
  const titles = () => vm.manga;
  const selection = new SelectionModel(() => titles().map((m) => m.id), () => drawSelection());

  const barSlot = el("div");
  const list = el("div", { class: "history-list", role: "list" });
  const body = el("div", { class: "history-body" });
  host.append(el("div", { class: "library-screen" }, barSlot, body));

  const migrate = () => {
    const all = titles().map((m) => m.id);
    const ids = selection.active ? all.filter((id) => selection.has(id)) : all;
    if (ids.length === 0) return;
    selection.clear();
    store.navigate("migration-config", { mangaIds: ids.join(",") });
  };

  function drawToolbar(): void {
    const selecting = selection.active;
    const action = { icon: "swap" as const, label: selecting ? t("Migrate selected") : t("Migrate all"), onClick: migrate, disabled: titles().length === 0 };
    if (selecting) {
      barSlot.replaceChildren(selectionToolbar(selection, [action]));
      return;
    }
    const bar = toolbar({ title: sourceName ?? t("Unknown source ({id})", { id: sourceId }), back: true, count: titles().length || null, actions: [action] });
    barSlot.replaceChildren(bar.root, ...(sourceName == null ? [sourceMissingLabel(t("Not installed"))] : []));
  }

  const syncSelected = (node: Element, selected: boolean) => {
    if (node.classList.contains("selected") === selected) return;
    node.classList.toggle("selected", selected);
    node.setAttribute("aria-selected", String(selected));
  };

  const row = (manga: Manga, selected: boolean) => {
    const quiet = quietDays(manga, manga.latest_upload_at, Date.now());
    const node = el(
      "div",
      {
        class: `history-row migration-manga-row${selected ? " selected" : ""}`,
        role: "listitem",
        tabindex: "0",
        "aria-selected": String(selected),
        onClick: (ev: MouseEvent) => {
          if (!selection.click(manga.id, ev)) store.navigate("migration-search", { mangaId: String(manga.id), title: manga.title });
        },
      },
      cover(manga),
      el(
        "span",
        { class: "history-text" },
        el("span", { class: "migration-manga-title" }, manga.title),
        quiet != null ? el("span", { class: "quiet-text small" }, tn("No new chapter in {n} day", "No new chapter in {n} days", quiet)) : null,
      ),
    );
    node.addEventListener("contextmenu", (ev) => {
      ev.preventDefault();
      if (selection.active && ev.shiftKey) selection.extend(manga.id);
      else selection.toggle(manga.id);
    });
    node.addEventListener("keydown", (ev) => {
      if (!isActivation(ev)) return;
      ev.preventDefault();
      node.click();
    });
    return node;
  };

  function drawSelection(): void {
    drawToolbar();
    for (const manga of titles()) {
      const node = keyedNode(list, String(manga.id));
      if (node) syncSelected(node, selection.has(manga.id));
    }
  }

  function draw(): void {
    const state = vm.state.value;
    selection.retain(titles().map((m) => m.id));
    drawToolbar();
    if (state.kind === "loading") {
      resetKeyed(list);
      body.replaceChildren(skeleton());
      return;
    }
    if (state.kind === "failed") {
      resetKeyed(list);
      body.replaceChildren(connectionErrorState(state.error, () => void vm.load()));
      return;
    }
    const entries = titles();
    if (entries.length === 0) {
      resetKeyed(list);
      body.replaceChildren(emptyState({ message: t("No library entries to migrate"), icon: "swap" }));
      return;
    }
    if (list.parentElement !== body) body.replaceChildren(list);
    patchKeyed(
      list,
      entries,
      (m) => String(m.id),
      (m) => JSON.stringify([m.title, m.thumbnail_url, m.thumbnail_url_last_fetched, m.latest_upload_at, m.status]),
      (m) => row(m, selection.has(m.id)),
      (m, node) => syncSelected(node, selection.has(m.id)),
    );
  }

  const onKey = (ev: KeyboardEvent) => {
    if (ev.defaultPrevented) return;
    if (matchesKey(ev, "refresh")) {
      ev.preventDefault();
      void vm.load();
    }
  };
  const stopKeys = onWindow("keydown", onKey);
  selection.bindKeys(host);
  whileConnected(
    host,
    vm.state.subscribe(draw),
    stopKeys,
    () => vm.dispose(),
  );
  draw();
  vm.start(host);
}
