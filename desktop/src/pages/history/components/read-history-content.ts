import { openDialog } from "../../../components/dialog";
import { emptyState } from "../../../components/empty-state";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { patchKeyed, resetKeyed } from "../../../utils/keyed";
import { whileConnected } from "../../../utils/lifecycle";
import { relativeDate } from "../../../utils/relative-date";
import type { HistoryEntry } from "../history-entry";
import type { ReadHistoryViewModel, State } from "../view-model";
import { historyRow, historyRowVersion, historySkeleton, type HistoryRowHandlers } from "./history-row";
import { connectionErrorState } from "../../../components/connection-error";

interface ReadHistoryHandlers {
  onResume: (entry: HistoryEntry) => void;
  onOpenManga: (entry: HistoryEntry) => void;
}

type Item =
  | { key: string; kind: "header"; text: string }
  | { key: string; kind: "row"; entry: HistoryEntry; removable: boolean };

const LOAD_AHEAD_PX = 600;

let savedScroll = 0;

function items(state: Extract<State, { kind: "loaded" }>): Item[] {
  const out: Item[] = [];
  if (state.pending.length > 0) {
    out.push({ key: "pending", kind: "header", text: t("Waiting to sync") });
    for (const entry of state.pending) out.push({ key: `p${entry.chapter.id}`, kind: "row", entry, removable: false });
  }
  for (const day of state.days) {
    out.push({ key: `d${day.date}`, kind: "header", text: relativeDate(day.date) });
    for (const entry of day.entries) out.push({ key: `c${entry.chapter.id}`, kind: "row", entry, removable: true });
  }
  return out;
}

export function readHistoryContent(host: HTMLElement, vm: ReadHistoryViewModel, handlers: ReadHistoryHandlers): void {
  const bar = toolbar({
    title: t("History"),
    actions: [
      { icon: "refresh", label: t("Refresh"), shortcut: "refresh", onClick: () => vm.reload(true) },
      { icon: "deleteSweep", label: t("Clear history"), onClick: () => confirmClear() },
    ],
  });
  const [, clearButton] = bar.buttons;
  const list = el("div", { class: "history-list", role: "list", "aria-label": t("History") });
  const more = historySkeleton(2);
  const moreFailed = el(
    "div",
    { class: "source-footer", hidden: true },
    el("p", { class: "muted" }, t("Something went wrong. Try again")),
    el("button", { class: "btn btn-tonal", onClick: () => vm.loadMore(true) }, t("Retry")),
  );
  const sentinel = el("div", { class: "history-sentinel", "aria-hidden": "true" });
  const body = el("div", { class: "history-body" });
  host.append(bar.root, body);

  const rowHandlers = (removable: boolean): HistoryRowHandlers => ({
    onResume: handlers.onResume,
    onOpenManga: handlers.onOpenManga,
    onRemove: removable ? (entry) => vm.remove(entry) : null,
  });

  const confirmClear = () => {
    if (!vm.canClear) return;
    openDialog({
      title: t("Clear history"),
      body: [el("p", {}, t("Remove everything from read history? Read state and reading progress stay as they are."))],
      confirm: { label: t("Clear history"), onClick: () => vm.clear() },
      dismissText: t("Cancel"),
    });
  };

  const drawMore = (hasMore: boolean) => {
    const failed = hasMore && vm.loadMoreFailed.value;
    more.hidden = !hasMore || failed;
    moreFailed.hidden = !failed;
  };

  let shown: State["kind"] | "empty" | null = null;
  let restored = false;

  const show = (kind: State["kind"] | "empty", build: () => Node[]) => {
    if (shown === kind) return;
    shown = kind;
    body.replaceChildren(...build());
    resetKeyed(list);
  };

  const draw = (state: State) => {
    clearButton.disabled = !vm.canClear;
    switch (state.kind) {
      case "loading":
        show("loading", () => [historySkeleton()]);
        return;
      case "failed": {
        show("failed", () => [connectionErrorState(state.error, () => vm.reload())]);
        return;
      }
      case "loaded":
        if (vm.isEmpty()) {
          show("empty", () => [emptyState({ message: t("Nothing read yet") })]);
          return;
        }
        show("loaded", () => [list, more, moreFailed, sentinel]);
        patchKeyed(
          list,
          items(state),
          (item) => item.key,
          (item) => (item.kind === "header" ? item.text : historyRowVersion(item.entry)),
          (item) => (item.kind === "header" ? el("h2", { class: "history-day" }, item.text) : historyRow(item.entry, rowHandlers(item.removable))),
        );
        drawMore(state.hasMore);
        if (!restored) {
          restored = true;
          body.scrollTop = savedScroll;
        }
        checkNearEnd();
    }
  };

  const nearEnd = new IntersectionObserver((seen) => {
    if (seen.some((s) => s.isIntersecting)) vm.loadMore();
  }, { root: body, rootMargin: `0px 0px ${LOAD_AHEAD_PX}px 0px` });
  nearEnd.observe(sentinel);
  const checkNearEnd = () => {
    if (body.scrollHeight - body.scrollTop - body.clientHeight < LOAD_AHEAD_PX) vm.loadMore();
  };

  body.addEventListener("scroll", () => (savedScroll = body.scrollTop), { passive: true });
  whileConnected(
    host,
    vm.state.collect(draw),
    vm.loadMoreFailed.subscribe(() => {
      const state = vm.state.value;
      if (state.kind === "loaded") drawMore(state.hasMore);
    }),
    () => nearEnd.disconnect(),
  );
}
