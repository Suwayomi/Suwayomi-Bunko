import type { LibraryStatistics } from "../../../api/bindings";
import { toolbar } from "../../../components/toolbar";
import { t, uiLocale } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon, type IconName } from "../../../utils/icons";
import { whileConnected } from "../../../utils/lifecycle";
import type { StatisticsScreenViewModel } from "../view-model";
import { connectionErrorState } from "../../../components/connection-error";

function statisticsSection(title: string, ...values: HTMLElement[]): HTMLElement {
  return el("section", { class: "statistics-section" }, el("h2", {}, title), el("div", { class: "statistics-card" }, ...values));
}

function overviewValue(value: string, label: string, name: IconName): HTMLElement {
  return el("div", { class: "statistics-value overview" }, el("strong", {}, value), el("span", {}, label), icon(name));
}

function statValue(value: string, label: string): HTMLElement {
  return el("div", { class: "statistics-value" }, el("strong", {}, value), el("span", {}, label));
}

function statisticsList(statistics: LibraryStatistics): HTMLElement {
  const number = new Intl.NumberFormat(uiLocale(), { maximumFractionDigits: 0 });
  const count = (value: number) => number.format(value);
  const score = statistics.mean_score == null ? "–" : `${new Intl.NumberFormat(uiLocale(), { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(statistics.mean_score)} ★`;
  return el(
    "div",
    { class: "statistics-list" },
    statisticsSection(
      t("Overview"),
      overviewValue(count(statistics.in_library), t("In library"), "collectionsBookmarkOutline"),
      overviewValue(count(statistics.started), t("Started"), "book"),
      overviewValue(count(statistics.completed), t("Completed entries"), "doneAll"),
    ),
    statisticsSection(t("Entries"), statValue(count(statistics.in_global_update), t("In global update")), statValue(count(statistics.local), t("Local"))),
    statisticsSection(
      t("Chapters"),
      statValue(count(statistics.total_chapters), t("Total")),
      statValue(count(statistics.read_chapters), t("Read")),
      statValue(count(statistics.downloaded_chapters), t("Downloaded")),
    ),
    statisticsSection(
      t("Trackers"),
      statValue(count(statistics.tracked_entries), t("Tracked entries")),
      statValue(score, t("Mean score")),
      statValue(count(statistics.trackers_used), t("Trackers used")),
    ),
  );
}

function statisticsSkeleton(): HTMLElement {
  return el(
    "div",
    { class: "statistics-list", "aria-busy": "true" },
    ...[true, false, false, false].map((overview) =>
      el("section", { class: "statistics-section" }, el("span", { class: "line short shimmer" }), el("div", { class: `statistics-card shimmer${overview ? " overview" : ""}` })),
    ),
  );
}

export function statisticsScreenContent(host: HTMLElement, vm: StatisticsScreenViewModel): void {
  const body = el("div", { class: "page-scroll" });
  const draw = () => {
    const state = vm.state.value;
    switch (state.kind) {
      case "loading":
        body.replaceChildren(statisticsSkeleton());
        return;
      case "failed": {
        body.replaceChildren(connectionErrorState(state.error, () => vm.load()));
        return;
      }
      case "loaded":
        body.replaceChildren(statisticsList(state.statistics));
    }
  };
  whileConnected(host, vm.state.collect(draw));
  host.append(toolbar({ title: t("Statistics"), back: true }).root, body);
}
