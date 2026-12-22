import type { Chapter, ChapterDisplay, DownloadQueueItem, OfflineState } from "../../../api/bindings";
import { popupMenu } from "../../../components/popup-menu";
import { t } from "../../../i18n";
import { isActivation } from "../../../state/key-bindings";
import { store } from "../../../state/store";
import { getDateFormat } from "../../../utils/date-handler";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import type { ChapterDownloadState } from "../view-model";

interface ChapterItemHandlers {
  onClick: (chapter: Chapter, ev: MouseEvent) => void;
  onContextMenu: (chapter: Chapter, ev: MouseEvent) => void;
  onClickDownload: (chapter: Chapter) => void;
  onClickStop: (chapter: Chapter) => void;
  onClickDelete: (chapter: Chapter) => void;
  onSaveOffline: (chapter: Chapter) => void;
  onRemoveOffline: (chapter: Chapter) => void;
}

export interface ChapterDownload {
  state: ChapterDownloadState;
  item: DownloadQueueItem | undefined;
  offline: OfflineState | null;
}

function formatDate(ms: number): string {
  return getDateFormat(store.state.settings.date_format)(ms);
}

function chapterTitle(chapter: Chapter, display: ChapterDisplay): string {
  const n = chapter.chapter_number ?? -1;
  if (display !== "NUMBER" || n < 0) return chapter.name;
  return t("Chapter {number}", { number: String(n) });
}

export function chapterVersion(chapter: Chapter, display: ChapterDisplay, download: ChapterDownload): string {
  return [chapter.name, chapter.read, chapter.bookmarked, chapter.last_page_read, chapter.upload_date, chapter.scanlator, display, download.state, download.item?.state ?? "", download.offline?.kind ?? ""].join("|");
}

function chapterDownloadIcon(chapter: Chapter, download: ChapterDownload, handlers: ChapterItemHandlers): HTMLElement {
  if (download.state === "NotDownloaded") {
    return el(
      "button",
      {
        class: "icon-btn chapter-download",
        title: t("Download"),
        "aria-label": t("Download"),
        onClick: (ev: MouseEvent) => {
          ev.stopPropagation();
          handlers.onClickDownload(chapter);
        },
      },
      el("span", { class: "download-glyph" }, icon("arrowDownward")),
    );
  }
  if (download.state === "Downloaded") {
    const button = el("button", { class: "icon-btn chapter-download", title: t("Downloaded"), "aria-label": t("Downloaded") }, el("span", { class: "downloaded-glyph" }, icon("check")));
    return popupMenu(button, () => [[t("Delete"), () => handlers.onClickDelete(chapter)]]).anchor;
  }
  const ring = el("span", { class: "ring small queued", "data-chapter-id": String(chapter.id) });
  const button = el("button", { class: "icon-btn chapter-download", title: t("Cancel"), "aria-label": t("Cancel") }, ring);
  drawDownloadRing(ring, download.item);
  return popupMenu(button, () => [[t("Cancel"), () => handlers.onClickStop(chapter)]]).anchor;
}

function offlineChapterButton(chapter: Chapter, state: OfflineState | null, handlers: ChapterItemHandlers): HTMLElement {
  if (state === null) {
    const label = t("Save to this computer");
    return el(
      "button",
      {
        class: "icon-btn chapter-offline",
        title: label,
        "aria-label": label,
        onClick: (ev: MouseEvent) => {
          ev.stopPropagation();
          handlers.onSaveOffline(chapter);
        },
      },
      icon("desktopOutline"),
    );
  }
  if (state.kind === "Downloading") {
    const ring = el("span", { class: "ring small queued offline-ring" });
    const button = el(
      "button",
      {
        class: "icon-btn chapter-offline",
        title: t("Remove from this computer"),
        "aria-label": t("Remove from this computer"),
        onClick: (ev: MouseEvent) => {
          ev.stopPropagation();
          handlers.onRemoveOffline(chapter);
        },
      },
      ring,
    );
    drawOfflineRing(ring, state.progress ?? 0);
    return button;
  }
  const label = t("Saved on this computer");
  const button = el("button", { class: "icon-btn chapter-offline saved", title: label, "aria-label": label }, icon("desktop"));
  return popupMenu(button, () => [[t("Remove from this computer"), () => handlers.onRemoveOffline(chapter)]]).anchor;
}

function drawOfflineRing(ring: HTMLElement, progress: number): void {
  ring.classList.toggle("waiting", progress <= 0);
  ring.style.setProperty("--p", String(progress));
  const button = ring.parentElement;
  if (button) {
    const label = t("Saving to this computer {percent}%", { percent: Math.round(progress * 100) });
    button.title = label;
    button.setAttribute("aria-label", label);
  }
}

export function syncChapterItem(row: Element, selected: boolean, download: ChapterDownload): void {
  if (row.classList.contains("selected") !== selected) {
    row.classList.toggle("selected", selected);
    row.setAttribute("aria-selected", String(selected));
  }
  if (download.item) {
    const ring = row.querySelector<HTMLElement>(".chapter-download .ring");
    if (ring) drawDownloadRing(ring, download.item);
  }
  if (download.offline?.kind === "Downloading") {
    const ring = row.querySelector<HTMLElement>(".offline-ring");
    if (ring) drawOfflineRing(ring, download.offline.progress ?? 0);
  }
}

function drawDownloadRing(ring: HTMLElement, item: DownloadQueueItem | undefined): void {
  const progress = item?.state === "DOWNLOADING" ? (item.progress ?? 0) : 0;
  ring.classList.toggle("waiting", progress <= 0);
  ring.style.setProperty("--p", String(progress));
  const label = progress > 0 ? t("Downloading {percent}%", { percent: Math.round(progress * 100) }) : t("Queued");
  const button = ring.parentElement;
  if (button) {
    button.title = label;
    button.setAttribute("aria-label", label);
  }
}

export function chapterItem(chapter: Chapter, display: ChapterDisplay, selected: boolean, download: ChapterDownload, handlers: ChapterItemHandlers): HTMLElement {
  const inProgress = !chapter.read && chapter.last_page_read > 0;
  const details = [chapter.upload_date > 0 ? formatDate(chapter.upload_date) : null, chapter.scanlator?.trim() || null]
    .filter(Boolean)
    .join(" • ");
  return el(
    "div",
    {
      class: `chapter-item${chapter.read ? " read" : ""}${selected ? " selected" : ""}`,
      role: "listitem",
      tabIndex: 0,
      "aria-selected": String(selected),
      onClick: (ev: MouseEvent) => handlers.onClick(chapter, ev),
      onContextmenu: (ev: MouseEvent) => handlers.onContextMenu(chapter, ev),
      onKeydown: (ev: KeyboardEvent) => {
        if (!isActivation(ev)) return;
        ev.preventDefault();
        (ev.currentTarget as HTMLElement).click();
      },
    },
    el(
      "div",
      { class: "chapter-text" },
      el(
        "div",
        { class: "chapter-title" },
        chapter.read ? null : el("span", { class: "unread-dot" }),
        chapter.bookmarked ? el("span", { class: "bookmark", title: t("Bookmarked") }, icon("bookmark")) : null,
        el("span", { class: "chapter-name" }, chapterTitle(chapter, display)),
      ),
      inProgress || details
        ? el(
            "div",
            { class: "chapter-sub" },
            inProgress ? el("span", { class: "progress" }, t("Page {page}", { page: chapter.last_page_read + 1 })) : null,
            inProgress && details ? " • " : null,
            details || null,
          )
        : null,
    ),
    offlineChapterButton(chapter, download.offline, handlers),
    chapterDownloadIcon(chapter, download, handlers),
  );
}
