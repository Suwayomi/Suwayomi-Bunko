import type { DownloadQueueItem, DownloadServiceState } from "../../../api/bindings";
import { emptyState } from "../../../components/empty-state";
import { popupMenu, type MenuItem } from "../../../components/popup-menu";
import { toolbar } from "../../../components/toolbar";
import { t, N_, tn } from "../../../i18n";
import { keyActionOf, matchesKey } from "../../../state/key-bindings";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { mangaCoverUrl, coverImage } from "../../../utils/images";
import { patchKeyed } from "../../../utils/keyed";
import { whileConnected } from "../../../utils/lifecycle";
import type { DownloadsScreenViewModel } from "../view-model";

interface DownloadsScreenHandlers {
  onMangaClick: (mangaId: number) => void;
}

type Move = "top" | "up" | "down" | "bottom";

const KEY_MOVES = { moveUp: "up", moveDown: "down", moveToTop: "top", moveToBottom: "bottom" } as const satisfies Record<string, Move>;

const MOVES: Array<[Move, string]> = [
  ["top", N_("Move to top")],
  ["up", N_("Move up")],
  ["down", N_("Move down")],
  ["bottom", N_("Move to bottom")],
];

function move(vm: DownloadsScreenViewModel, item: DownloadQueueItem, where: Move): void {
  if (where === "top") vm.moveToTop(item.chapter);
  else if (where === "up") vm.moveUp(item.chapter);
  else if (where === "down") vm.moveDown(item.chapter);
  else vm.moveToBottom(item.chapter);
}

function queuedLabel(count: number): string {
  return tn("{n} chapter queued", "{n} chapters queued", count);
}

function statusLine(state: DownloadServiceState): string | null {
  if (state.status === "STARTING") return t("Loading…");
  if (state.status === "STOPPED") return t("Stopped");
  return state.downloader_status === "STARTED" || state.download_queue.length === 0 ? null : t("Paused");
}

function queueControls(vm: DownloadsScreenViewModel): { root: HTMLElement; draw: (state: DownloadServiceState) => void } {
  const title = el("span", { class: "queue-title" });
  const status = el("span", { class: "queue-status" });
  const retry = el("button", { class: "btn btn-text", onClick: () => vm.restartDownloader() }, t("Retry"));
  const toggle = el("button", { class: "btn btn-tonal" });
  const clear = el("button", { class: "icon-btn", title: t("Clear queue"), "aria-label": t("Clear queue"), onClick: () => vm.clear() }, icon("clearAll"));
  const root = el("section", { class: "queue-controls" }, el("div", { class: "queue-text" }, title, status), retry, toggle, clear);
  let running: boolean | null = null;
  const draw = (state: DownloadServiceState) => {
    title.textContent = queuedLabel(state.download_queue.length);
    const line = statusLine(state);
    status.textContent = line ?? "";
    status.hidden = line === null;
    status.classList.toggle("error", state.status === "STOPPED");
    retry.hidden = state.status !== "STOPPED";
    clear.disabled = state.download_queue.length === 0;
    const nowRunning = state.downloader_status === "STARTED";
    toggle.hidden = !nowRunning && state.download_queue.length === 0;
    if (nowRunning === running) return;
    running = nowRunning;
    toggle.replaceChildren(icon(nowRunning ? "pause" : "play"), nowRunning ? t("Pause") : t("Continue"));
    toggle.onclick = () => (nowRunning ? vm.pause() : vm.start());
  };
  return { root, draw };
}

interface RowParts {
  bar: HTMLElement;
  pages: HTMLElement;
  item: DownloadQueueItem;
}

const parts = new WeakMap<Element, RowParts>();

function rowVersion(item: DownloadQueueItem): string {
  return [item.manga.title, item.manga.thumbnail_url, item.manga.thumbnail_url_last_fetched, item.chapter.name].join("|");
}

function drawProgress(node: Element, item: DownloadQueueItem): void {
  const row = parts.get(node);
  if (!row) return;
  row.item = item;
  row.bar.style.transform = `scaleX(${Math.max(0, Math.min(1, item.progress ?? 0))})`;
  node.classList.toggle("failed", item.state === "ERROR");
  node.classList.toggle("active", item.state === "DOWNLOADING");
  const count = item.chapter.page_count;
  row.pages.textContent =
    item.state === "ERROR" ? t("Download failed") : count > 0 ? tn("{done}/{n} page", "{done}/{n} pages", count, { done: Math.floor(count * (item.progress ?? 0)) }) : "";
}

function downloadsItem(vm: DownloadsScreenViewModel, item: DownloadQueueItem, handlers: DownloadsScreenHandlers, drag: DragState): HTMLElement {
  const current = () => parts.get(row)?.item ?? item;
  const img = coverImage(mangaCoverUrl(item.manga));
  const cover = el(
    "button",
    {
      class: "cover",
      tabIndex: -1,
      title: t("Open {title}", { title: item.manga.title }),
      "aria-label": t("Open {title}", { title: item.manga.title }),
      onClick: () => handlers.onMangaClick(item.manga.id),
    },
    img,
  );
  const bar = el("span", { class: "download-bar-fill" });
  const pages = el("span", { class: "download-pages" });

  const more = el("button", { class: "icon-btn", title: t("Move"), "aria-label": t("Move") }, icon("moreVert"));
  const { anchor, open } = popupMenu(more, () => MOVES.map(([where, label]): MenuItem => [t(label), () => move(vm, current(), where)]));

  const row: HTMLElement = el(
    "div",
    {
      class: "download-row",
      role: "listitem",
      tabIndex: 0,
      draggable: true,
      onContextmenu: (ev: MouseEvent) => {
        ev.preventDefault();
        open();
      },
      onKeydown: (ev: KeyboardEvent) => {
        if (ev.target !== ev.currentTarget) return;
        const step = keyActionOf(ev, ["moveUp", "moveDown", "moveToTop", "moveToBottom"]);
        if (step) {
          ev.preventDefault();
          move(vm, current(), KEY_MOVES[step]);
        } else if (matchesKey(ev, "remove")) {
          ev.preventDefault();
          vm.stopDownload(current().chapter);
        } else if (ev.key === "Enter") {
          ev.preventDefault();
          handlers.onMangaClick(current().manga.id);
        } else if (ev.key === "ContextMenu" || (ev.shiftKey && ev.key === "F10")) {
          ev.preventDefault();
          open();
        }
      },
    },
    el("span", { class: "drag-handle", "aria-hidden": "true" }, icon("dragHandle")),
    cover,
    el(
      "div",
      { class: "download-text" },
      el("span", { class: "download-title" }, item.manga.title),
      el("span", { class: "download-chapter" }, item.chapter.name),
      el("span", { class: "download-bar" }, bar),
      pages,
    ),
    el(
      "button",
      { class: "icon-btn", title: t("Cancel"), "aria-label": t("Cancel"), onClick: () => vm.stopDownload(current().chapter) },
      icon("close"),
    ),
    anchor,
  );
  drag.attach(row, () => current().chapter.id);
  parts.set(row, { bar, pages, item });
  drawProgress(row, item);
  return row;
}

class DragState {
  private dragged: number | null = null;
  private marked: HTMLElement | null = null;

  private readonly vm: DownloadsScreenViewModel;
  constructor(vm: DownloadsScreenViewModel) {
    this.vm = vm;
  }

  private unmark(): void {
    this.marked?.classList.remove("drop-before", "drop-after");
    this.marked = null;
  }

  attach(row: HTMLElement, chapterId: () => number): void {
    row.addEventListener("dragstart", (ev) => {
      this.dragged = chapterId();
      row.classList.add("dragging");
      ev.dataTransfer?.setData("text/plain", String(this.dragged));
      if (ev.dataTransfer) ev.dataTransfer.effectAllowed = "move";
    });
    row.addEventListener("dragend", () => {
      row.classList.remove("dragging");
      this.dragged = null;
      this.unmark();
    });
    row.addEventListener("dragover", (ev) => {
      if (this.dragged === null || this.dragged === chapterId()) return;
      ev.preventDefault();
      const box = row.getBoundingClientRect();
      const before = ev.clientY < box.top + box.height / 2;
      if (this.marked !== row) this.unmark();
      this.marked = row;
      row.classList.toggle("drop-before", before);
      row.classList.toggle("drop-after", !before);
    });
    row.addEventListener("drop", (ev) => {
      ev.preventDefault();
      const dragged = this.dragged;
      const before = row.classList.contains("drop-before");
      this.unmark();
      if (dragged === null) return;
      const queue = this.vm.state.value.download_queue;
      const from = queue.findIndex((d) => d.chapter.id === dragged);
      const over = queue.findIndex((d) => d.chapter.id === chapterId());
      if (from === -1 || over === -1) return;
      const slot = before ? over : over + 1;
      this.vm.moveTo(queue[from].chapter, from < slot ? slot - 1 : slot);
    });
  }
}

export function downloadsScreenContent(host: HTMLElement, vm: DownloadsScreenViewModel, handlers: DownloadsScreenHandlers): void {
  const controls = queueControls(vm);
  const list = el("div", { class: "download-list", role: "list", "aria-label": t("Downloads") });
  const empty = emptyState({ message: t("Download queue is empty") });
  const body = el("div", { class: "downloads-body" }, controls.root, list, empty);
  const drag = new DragState(vm);
  host.append(toolbar({ title: t("Downloads"), back: true }).root, body);

  const draw = (state: DownloadServiceState) => {
    controls.draw(state);
    const queue = state.download_queue;
    patchKeyed(list, queue, (d) => String(d.chapter.id), rowVersion, (d) => downloadsItem(vm, d, handlers, drag));
    queue.forEach((item, i) => drawProgress(list.children[i], item));
    empty.hidden = queue.length > 0 || state.status === "STARTING";
  };
  whileConnected(host, vm.state.collect(draw));
}

