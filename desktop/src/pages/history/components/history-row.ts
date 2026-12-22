import { t } from "../../../i18n";
import { isActivation, matchesKey } from "../../../state/key-bindings";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { imageUrl, mangaCoverUrl, coverImage } from "../../../utils/images";
import { formatTime } from "../../../utils/relative-date";
import type { HistoryEntry } from "../history-entry";

export interface HistoryRowHandlers {
  onResume: (entry: HistoryEntry) => void;
  onOpenManga: (entry: HistoryEntry) => void;
  onRemove: ((entry: HistoryEntry) => void) | null;
}

function progressLine(entry: HistoryEntry): string {
  const time = entry.readAt !== null ? formatTime(entry.readAt * 1000) : null;
  const progress = entry.chapter.read ? t("Read") : t("Page {page}", { page: entry.chapter.last_page_read + 1 });
  return [time, progress].filter(Boolean).join(" · ");
}

export function historyRowVersion(entry: HistoryEntry): string {
  const m = entry.manga;
  return [entry.mangaTitle, m?.thumbnail_url, m?.thumbnail_url_last_fetched, entry.cover, entry.chapter.name, entry.chapter.read, entry.chapter.last_page_read, entry.readAt, entry.pending].join("|");
}

function cover(entry: HistoryEntry, onOpen: () => void): HTMLElement {
  const src = entry.manga ? mangaCoverUrl(entry.manga) : imageUrl(entry.cover);
  if (!src) return el("span", { class: "cover" });
  const img = coverImage(src);
  return el(
    "button",
    {
      class: "cover",
      tabIndex: -1,
      title: t("Open {title}", { title: entry.mangaTitle }),
      "aria-label": t("Open {title}", { title: entry.mangaTitle }),
      onClick: (ev: MouseEvent) => {
        ev.stopPropagation();
        onOpen();
      },
    },
    img,
  );
}

export function historyRow(entry: HistoryEntry, handlers: HistoryRowHandlers): HTMLElement {
  const { onRemove } = handlers;
  return el(
    "div",
    {
      class: `history-row${entry.pending ? " pending" : ""}`,
      role: "listitem",
      tabIndex: 0,
      onClick: () => handlers.onResume(entry),
      onKeydown: (ev: KeyboardEvent) => {
        if (isActivation(ev)) {
          ev.preventDefault();
          handlers.onResume(entry);
        } else if (ev.target === ev.currentTarget && matchesKey(ev, "remove") && onRemove) {
          ev.preventDefault();
          focusNeighbour(ev.currentTarget as HTMLElement);
          onRemove(entry);
        }
      },
    },
    cover(entry, () => handlers.onOpenManga(entry)),
    el(
      "span",
      { class: "history-text" },
      el("span", { class: "history-title", title: entry.mangaTitle }, entry.mangaTitle),
      el("span", { class: "history-chapter", title: entry.chapter.name }, entry.chapter.name),
      el("span", { class: "history-progress" }, progressLine(entry)),
    ),
    onRemove
      ? el(
          "button",
          {
            class: "icon-btn",
            title: t("Remove from history"),
            "aria-label": t("Remove from history"),
            onClick: (ev: MouseEvent) => {
              ev.stopPropagation();
              onRemove(entry);
            },
          },
          icon("trashOutline"),
        )
      : null,
  );
}

function focusNeighbour(row: HTMLElement): void {
  const rows = [...(row.parentElement?.querySelectorAll<HTMLElement>(".history-row") ?? [])];
  const i = rows.indexOf(row);
  (rows[i + 1] ?? rows[i - 1])?.focus();
}

export function historySkeleton(rows = 8): HTMLElement {
  return el(
    "div",
    { class: "history-skeleton skeleton", "aria-busy": "true" },
    ...Array.from({ length: rows }, () =>
      el(
        "div",
        { class: "history-row" },
        el("span", { class: "cover shimmer" }),
        el("span", { class: "history-text" }, el("span", { class: "line shimmer wide" }), el("span", { class: "line shimmer" }), el("span", { class: "line shimmer short" })),
      ),
    ),
  );
}
