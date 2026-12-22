import type { TrackRecord, TrackSearch, Tracker } from "../../../api/bindings";
import { popupMenu } from "../../../components/popup-menu";
import { openSideSheet } from "../../../components/sheet";
import { t } from "../../../i18n";
import { ipc } from "../../../api/ipc";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import type { MangaTracking, TrackerItem, TrackingState } from "./manga-tracking";
import { chaptersDialog, choiceDialog, removeDialog, scoreDialog } from "./track-dialogs";
import { trackSearchContent } from "./track-search-content";
import { trackerLogo } from "./tracker-logo";
import { connectionErrorState } from "../../../components/connection-error";

function chapterProgress(record: TrackRecord): string {
  const read = String(record.last_chapter_read ?? 0);
  return record.total_chapters > 0 ? `${read} / ${record.total_chapters}` : read;
}

function trackCell(label: string, value: string | null, onClick: () => void): HTMLElement {
  return el(
    "button",
    { class: "track-cell", type: "button", onClick },
    el("span", { class: "track-cell-label" }, label),
    el("span", { class: `track-cell-value${value ? "" : " unset"}` }, value ?? t("Not set")),
  );
}

function trackRecordCard(tracking: MangaTracking, tracker: Tracker, record: TrackRecord): HTMLElement {
  const more = el("button", { class: "icon-btn", type: "button", title: t("More actions"), "aria-label": t("More actions") }, icon("moreVert")) as HTMLButtonElement;
  const { anchor } = popupMenu(more, () => [
    ...(record.remote_url.trim() ? ([[t("Open in Browser"), () => void ipc.openUrl(record.remote_url)]] as Array<[string, () => void]>) : []),
    [t("Remove"), () => removeDialog(tracker.name, tracker.supports_track_deletion, (deleteRemote) => tracking.unbind(record, deleteRemote))],
  ]);
  anchor.prepend(more);
  const status = tracker.statuses.find((s) => s.value === record.status)?.name ?? null;
  return el(
    "div",
    { class: "track-card" },
    el("div", { class: "track-card-head" }, el("span", { class: "track-card-title", title: record.title }, record.title), anchor),
    el(
      "div",
      { class: "track-cells" },
      trackCell(t("Status"), status, () =>
        choiceDialog(
          t("Status"),
          tracker.statuses.map((s) => s.name),
          tracker.statuses.findIndex((s) => s.value === record.status),
          (i) => tracking.update(record, { status: tracker.statuses[i].value, score: null, last_chapter_read: null }),
        ),
      ),
      trackCell(t("Chapters"), chapterProgress(record), () =>
        chaptersDialog(Math.trunc(record.last_chapter_read ?? 0), record.total_chapters, (n) => tracking.update(record, { status: null, score: null, last_chapter_read: n })),
      ),
      tracker.scores.length > 0
        ? trackCell(t("Score"), record.display_score.trim() ? record.display_score : null, () =>
            scoreDialog(tracker.scores, record.display_score, (score) => tracking.update(record, { status: null, score, last_chapter_read: null })),
          )
        : null,
    ),
  );
}

function trackerRow(tracking: MangaTracking, item: TrackerItem, mangaTitle: string): HTMLElement {
  return el(
    "div",
    { class: "tracker-item" },
    trackerLogo(item.tracker.icon, item.tracker.name),
    item.record
      ? trackRecordCard(tracking, item.tracker, item.record)
      : el("button", { class: "btn btn-tonal track-add", type: "button", onClick: () => tracking.openSearch(item.tracker, mangaTitle) }, t("Add tracking")),
  );
}

function sheetMessage(message: string, action: string, onAction: () => void): HTMLElement {
  return el("div", { class: "sheet-message" }, el("p", {}, message), el("button", { class: "btn btn-text", type: "button", onClick: onAction }, action));
}

function trackingHome(tracking: MangaTracking, state: TrackingState, mangaTitle: string, onOpenSettings: () => void): HTMLElement {
  switch (state.kind) {
    case "loading":
      return el("div", { class: "tracker-items skeleton", "aria-hidden": "true" }, ...Array.from({ length: 2 }, () => el("div", { class: "tracker-item shimmer" })));
    case "failed": {
      return connectionErrorState(state.error, () => void tracking.load());
    }
    case "loaded":
      if (state.items.length === 0) return sheetMessage(t("No trackers are logged in on the server"), t("Open tracking settings"), onOpenSettings);
      return el("div", { class: "tracker-items" }, ...state.items.map((item) => trackerRow(tracking, item, mangaTitle)));
  }
}

export function openTrackingSheet(tracking: MangaTracking, mangaTitle: string, onOpenSettings: () => void): () => void {
  const content = el("div", { class: "tracking-sheet" });
  let selected: TrackSearch | null = null;
  const draw = () => {
    const search = tracking.search.value;
    if (search) {
      if (search.results.kind !== "loaded") selected = null;
      content.replaceChildren(trackSearchContent(tracking, search, selected, (result) => ((selected = result), draw())));
    } else {
      selected = null;
      content.replaceChildren(trackingHome(tracking, tracking.state.value, mangaTitle, () => (close(), onOpenSettings())));
    }
  };
  const unsubscribe = [tracking.state.subscribe(draw), tracking.search.subscribe(draw)];
  const close = openSideSheet(t("Tracking"), [{ label: t("Tracking"), render: () => content }], {
    onClose: () => {
      unsubscribe.forEach((u) => u());
      tracking.closeSearch();
    },
  });
  draw();
  return close;
}
