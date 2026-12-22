import type { Category, Manga, ScheduledSeries } from "../../api/bindings";
import { connectionErrorState } from "../../components/connection-error";
import { emptyState, noServerState } from "../../components/empty-state";
import { drawTabRow } from "../../components/tabs";
import { toolbar } from "../../components/toolbar";
import { t } from "../../i18n";
import { isActivation, matchesKey } from "../../state/key-bindings";
import { store } from "../../state/store";
import { el } from "../../utils/dom";
import { icon } from "../../utils/icons";
import { patchKeyed } from "../../utils/keyed";
import { onWindow, whileConnected } from "../../utils/lifecycle";
import { StateFlow } from "../../utils/state-flow";
import { historySkeleton } from "../history/components/history-row";
import { recentRowView } from "./components/recent-row";
import { scheduleFilterBar } from "./components/schedule-filter-bar";
import { scheduleRowView } from "./components/schedule-row";
import { seriesRow, seriesRowVersion, type SeriesRowView } from "./components/series-row";
import { RECENT_GROUPS, type RecentGroup, type RecentSeries } from "./recent-releases";
import { RECENT, ReleaseFeedViewModel, sharedCategories, UPCOMING, type FeedSection, type FeedState, type ReleaseFeed } from "./release-feed-view-model";
import { SCHEDULE_GROUPS, type ScheduleGroup } from "./schedule-groups";

const TAB_UPCOMING = 0;
const TAB_RECENT = 1;
let lastTab = TAB_UPCOMING;

type Series = { manga: Manga; category_ids: number[] };

interface FeedView<S extends Series, G extends string> {
  groups: readonly (readonly [G, string])[];
  row: (series: S, now: number) => SeriesRowView;
  note: () => string;
  migrate?: { group: G; run: (series: S[]) => void };
}

const UPCOMING_VIEW: FeedView<ScheduledSeries, ScheduleGroup> = {
  groups: SCHEDULE_GROUPS,
  row: scheduleRowView,
  note: () => t("Estimated from past release gaps, and AniList status where the series is linked"),
};

const RECENT_VIEW: FeedView<RecentSeries, RecentGroup> = {
  groups: RECENT_GROUPS,
  row: recentRowView,
  note: () =>
    t("Based on the release date each source gives its chapters. When several titles from one source go quiet, its extension may need an update, or the titles a migration."),
  migrate: { group: "Quiet", run: (series) => store.navigate("migration-config", { mangaIds: series.map((s) => s.manga.id).join(",") }) },
};

const openManga = (id: number) => store.navigate("manga", { mangaId: String(id) });

function sectionHeader(title: string, count: number, onToggle: () => void, onMigrate: (() => void) | null): HTMLElement {
  return el(
    "div",
    {
      class: "list-section-header schedule-section",
      role: "button",
      tabIndex: 0,
      onClick: onToggle,
      onKeydown: (ev: KeyboardEvent) => {
        if (!isActivation(ev)) return;
        ev.preventDefault();
        onToggle();
      },
    },
    el("span", { class: "schedule-section-title" }, title),
    onMigrate ? el("button", { class: "btn btn-text schedule-migrate", onClick: (ev: MouseEvent) => (ev.stopPropagation(), onMigrate()) }, icon("swap"), t("Migrate")) : null,
    el("span", { class: "schedule-count" }, String(count)),
    icon("chevronDown", "schedule-fold"),
  );
}

function syncHeader(node: Element, open: boolean): void {
  if (node.getAttribute("aria-expanded") === String(open)) return;
  node.setAttribute("aria-expanded", String(open));
  node.querySelector(".schedule-fold")?.replaceWith(icon(open ? "chevronUp" : "chevronDown", "schedule-fold"));
}

type Item<S, G> = { kind: "header"; section: FeedSection<S, G>; open: boolean } | { kind: "row"; view: SeriesRowView } | { kind: "note"; text: string };

interface FeedTab {
  vm: { refresh(): void; dispose(): void; readonly isRefreshing: StateFlow<boolean> };
  root: HTMLElement;
  start(): () => void;
}

function feedTab<S extends Series, G extends string>(feed: ReleaseFeed<S, G>, view: FeedView<S, G>, categories: () => Promise<Category[]>): FeedTab {
  const vm = new ReleaseFeedViewModel(feed, categories);
  const root = el("div", { class: "schedule-pane" });
  const bar = scheduleFilterBar();
  const list = el("div", { class: "history-list schedule-list", role: "list" });
  const titles = new Map(view.groups);
  let shape = "";
  let sections: FeedSection<S, G>[] = [];
  const seriesOf = (group: G) => sections.find((s) => s.group === group)?.series ?? [];

  const show = (next: string, nodes: () => HTMLElement[]) => {
    if (next !== shape || next === "loading" || next === "failed") root.replaceChildren(...nodes());
    shape = next;
  };

  const header = (section: FeedSection<S, G>) => {
    const { group } = section;
    const migrate = view.migrate?.group === group ? view.migrate : null;
    return sectionHeader(t(titles.get(group)!), section.series.length, () => vm.toggle(group), migrate && (() => migrate.run(seriesOf(group))));
  };

  const draw = (state: FeedState<S, G>) => {
    if (state.kind === "loading") return show("loading", () => [historySkeleton()]);
    if (state.kind === "failed") return show("failed", () => [connectionErrorState(state.error, () => vm.load())]);
    if (state.total === 0) return show("empty", () => [emptyState({ message: t("No series in your library yet") })]);
    bar.update({
      week: state.week,
      selectedDay: state.selectedDay,
      onSelectDay: (day) => vm.selectDay(day),
      categories: state.categories,
      selectedCategory: state.selectedCategory,
      onSelectCategory: (id) => vm.selectCategory(id),
    });
    sections = state.sections;
    if (sections.length === 0) return show("filtered", () => [bar.root, emptyState({ message: t("Nothing matches this filter") })]);
    const items: Item<S, G>[] = [];
    for (const section of sections) {
      const open = state.expanded.has(section.group);
      items.push({ kind: "header", section, open });
      if (open) for (const series of section.series) items.push({ kind: "row", view: view.row(series, state.now) });
    }
    items.push({ kind: "note", text: view.note() });
    patchKeyed(
      list,
      items,
      (item) => (item.kind === "header" ? `h:${item.section.group}` : item.kind === "row" ? `m:${item.view.manga.id}` : "note"),
      (item) => (item.kind === "header" ? String(item.section.series.length) : item.kind === "row" ? seriesRowVersion(item.view) : item.text),
      (item) => {
        if (item.kind === "note") return el("p", { class: "schedule-note" }, item.text);
        if (item.kind === "row") {
          const id = item.view.manga.id;
          return seriesRow(item.view, () => openManga(id));
        }
        const node = header(item.section);
        syncHeader(node, item.open);
        return node;
      },
      (item, node) => item.kind === "header" && syncHeader(node, item.open),
    );
    show("list", () => [bar.root, list]);
  };

  return { vm, root, start: () => vm.state.collect(draw) };
}

export function renderSchedulePage(host: HTMLElement): void {
  if (!store.state.serverConfigured) {
    host.append(toolbar({ title: t("Schedule") }).root, noServerState());
    return;
  }

  const categories = sharedCategories();
  const makeTab = [() => feedTab(UPCOMING, UPCOMING_VIEW, categories), () => feedTab(RECENT, RECENT_VIEW, categories)];
  const opened: (FeedTab | undefined)[] = [];
  const shown = () => (opened[tab.value] ??= makeTab[tab.value]());

  const tab = new StateFlow(lastTab);
  const refresh = () => shown().vm.refresh();
  const bar = toolbar({ title: t("Schedule"), actions: [{ icon: "refresh", label: t("Refresh"), shortcut: "refresh", onClick: refresh }] });
  const [refreshButton] = bar.buttons;
  const tabBar = el("div", { class: "tabs", role: "tablist" });
  const body = el("div", { class: "history-body schedule-body" });
  host.append(el("div", { class: "browse-screen" }, bar.root, tabBar, body));

  let unsubscribe: (() => void) | null = null;
  const show = () => {
    lastTab = tab.value;
    drawTabRow(tabBar, [t("Upcoming"), t("Recent")], tab.value, (i) => (tab.value = i));
    unsubscribe?.();
    const { vm, root, start } = shown();
    body.replaceChildren(root);
    body.scrollTop = 0;
    const a = start();
    const b = vm.isRefreshing.collect((busy) => (refreshButton.disabled = busy));
    unsubscribe = () => (a(), b());
  };

  const onKey = (ev: KeyboardEvent) => {
    if (matchesKey(ev, "refresh")) {
      ev.preventDefault();
      refresh();
    } else if (matchesKey(ev, "nextTab") || matchesKey(ev, "previousTab")) {
      ev.preventDefault();
      tab.value = tab.value === TAB_UPCOMING ? TAB_RECENT : TAB_UPCOMING;
    }
  };
  const stopKeys = onWindow("keydown", onKey);
  whileConnected(
    host,
    tab.collect(show),
    () => unsubscribe?.(),
    stopKeys,
    () => opened.forEach((o) => o?.vm.dispose()),
  );
}
