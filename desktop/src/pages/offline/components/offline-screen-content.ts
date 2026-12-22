import type { OfflineChapterMeta, OfflineManga } from "../../../api/bindings";
import { emptyState } from "../../../components/empty-state";
import { toolbar } from "../../../components/toolbar";
import { t, tn } from "../../../i18n";
import { isActivation, matchesKey } from "../../../state/key-bindings";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { imageUrl, coverImage } from "../../../utils/images";
import { patchKeyed, resetKeyed } from "../../../utils/keyed";
import { whileConnected } from "../../../utils/lifecycle";
import type { OfflineScreenViewModel, State } from "../view-model";

interface OfflineScreenHandlers {
  onOpen: (meta: OfflineChapterMeta) => void;
  onDelete: (meta: OfflineChapterMeta) => void;
}

type Row = { kind: "manga"; manga: OfflineManga; expanded: boolean } | { kind: "chapter"; meta: OfflineChapterMeta };

const expanded = new Set<number>();

function chaptersLabel(count: number): string {
  return tn("{n} chapter", "{n} chapters", count);
}

function offlineMangaRow(manga: OfflineManga, open: boolean, onClick: () => void): HTMLElement {
  const cover = el("span", { class: "cover" });
  if (manga.cover) {
    const img = coverImage(imageUrl(manga.cover));
    cover.append(img);
  }
  return el(
    "button",
    { class: "offline-manga-row", "aria-expanded": String(open), onClick },
    cover,
    el("span", { class: "offline-manga-text" }, el("span", { class: "offline-manga-title", title: manga.title }, manga.title), el("span", { class: "offline-manga-count" }, chaptersLabel(manga.chapters.length))),
    icon(open ? "chevronUp" : "chevronDown"),
  );
}

function offlineChapterRow(meta: OfflineChapterMeta, handlers: OfflineScreenHandlers): HTMLElement {
  const remove = t("Remove from this computer");
  return el(
    "div",
    {
      class: "offline-chapter-row",
      role: "listitem",
      tabIndex: 0,
      onClick: () => handlers.onOpen(meta),
      onKeydown: (ev: KeyboardEvent) => {
        if (isActivation(ev)) {
          ev.preventDefault();
          handlers.onOpen(meta);
        } else if (ev.target === ev.currentTarget && matchesKey(ev, "remove")) {
          ev.preventDefault();
          handlers.onDelete(meta);
        }
      },
    },
    el("span", { class: "offline-chapter-name", title: meta.chapter.name }, meta.chapter.name),
    el(
      "button",
      {
        class: "icon-btn",
        title: remove,
        "aria-label": remove,
        onClick: (ev: MouseEvent) => {
          ev.stopPropagation();
          handlers.onDelete(meta);
        },
      },
      icon("trash"),
    ),
  );
}

function skeleton(): HTMLElement {
  return el("div", { class: "offline-list skeleton", "aria-hidden": "true" }, ...Array.from({ length: 4 }, () => el("div", { class: "offline-manga-row" }, el("span", { class: "cover shimmer" }), el("span", { class: "shimmer line" }))));
}

export function offlineScreenContent(host: HTMLElement, vm: OfflineScreenViewModel, handlers: OfflineScreenHandlers): void {
  const list = el("div", { class: "offline-list", role: "list", "aria-label": t("Offline") });
  const body = el("div", { class: "page-scroll offline-body" });
  host.append(toolbar({ title: t("Offline"), back: true }).root, body);

  let last: State = vm.series.value;
  const draw = (state: State) => {
    last = state;
    if (state.kind === "loading") {
      body.replaceChildren(skeleton());
      return;
    }
    if (state.series.length === 0) {
      resetKeyed(list);
      list.replaceChildren();
      body.replaceChildren(emptyState({ message: t("No chapters saved on this computer yet"), icon: "offlinePin" }));
      return;
    }
    if (list.parentElement !== body) body.replaceChildren(list);
    const rows: Row[] = [];
    for (const manga of state.series) {
      const open = expanded.has(manga.id);
      rows.push({ kind: "manga", manga, expanded: open });
      if (open) for (const meta of manga.chapters) rows.push({ kind: "chapter", meta });
    }
    patchKeyed(
      list,
      rows,
      (row) => (row.kind === "manga" ? `manga-${row.manga.id}` : `chapter-${row.meta.chapter.id}`),
      (row) => (row.kind === "manga" ? [row.manga.title, row.manga.cover, row.manga.chapters.length, row.expanded].join("|") : row.meta.chapter.name),
      (row) =>
        row.kind === "manga"
          ? offlineMangaRow(row.manga, row.expanded, () => {
              if (expanded.has(row.manga.id)) expanded.delete(row.manga.id);
              else expanded.add(row.manga.id);
              draw(last);
            })
          : offlineChapterRow(row.meta, handlers),
    );
  };
  whileConnected(host, vm.series.collect(draw));
}
