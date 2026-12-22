import type { Category, ScheduledSeries } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { localDateOf } from "../../utils/relative-date";
import { StateFlow } from "../../utils/state-flow";
import { pastWeekStrip, releasedOn, toRecentSections, toRecentSeries, type RecentGroup, type RecentSeries } from "./recent-releases";
import { categoryChips, expectedOn, inCategory, weekStrip, type CategoryChip, type WeekDay } from "./schedule-filters";
import { toSections, type ScheduleGroup } from "./schedule-groups";

export interface FeedSection<S, G> {
  group: G;
  series: S[];
}

export interface ReleaseFeed<S extends { category_ids: number[] }, G extends string> {
  fetch(refresh: boolean, now: number): Promise<S[]>;
  sections(shown: S[], now: number): FeedSection<S, G>[];
  isOn(series: S, day: string): boolean;
  week(series: S[], today: string): WeekDay[];
  expanded: readonly G[];
}

export const UPCOMING: ReleaseFeed<ScheduledSeries, ScheduleGroup> = {
  fetch: (refresh) => ipc.getReleaseSchedule(refresh),
  sections: toSections,
  isOn: (series, day) => expectedOn(series) === day,
  week: weekStrip,
  expanded: ["DueSoon", "NextWeek", "Later"],
};

export const RECENT: ReleaseFeed<RecentSeries, RecentGroup> = {
  fetch: async (_refresh, now) => (await ipc.getRecentReleases()).map((history) => toRecentSeries(history, now)),
  sections: toRecentSections,
  isOn: releasedOn,
  week: pastWeekStrip,
  expanded: ["ThisWeek", "LastWeek", "Earlier"],
};

export type FeedState<S, G> =
  | { kind: "loading" }
  | { kind: "failed"; error: unknown }
  | {
      kind: "loaded";
      sections: FeedSection<S, G>[];
      total: number;
      categories: CategoryChip[];
      selectedCategory: number | null;
      week: WeekDay[];
      selectedDay: string | null;
      expanded: ReadonlySet<G>;
      now: number;
    };

type Source<S> = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; series: S[]; categories: Category[]; at: number };

export class ReleaseFeedViewModel<S extends { category_ids: number[] }, G extends string> {
  readonly state = new StateFlow<FeedState<S, G>>({ kind: "loading" });
  readonly isRefreshing = new StateFlow(false);
  private source: Source<S> = { kind: "loading" };
  private selectedCategory: number | null = null;
  private selectedDay: string | null = null;
  private expanded: Set<G>;
  private disposed = false;

  private readonly feed: ReleaseFeed<S, G>;
  private readonly categories: () => Promise<Category[]>;
  constructor(
    feed: ReleaseFeed<S, G>,
    categories: () => Promise<Category[]>,
  ) {
    this.feed = feed;
    this.categories = categories;
    this.expanded = new Set(feed.expanded);
    void this.fetch(false);
  }

  load(): void {
    this.source = { kind: "loading" };
    this.present();
    void this.fetch(false);
  }

  refresh(): void {
    if (this.isRefreshing.value) return;
    this.isRefreshing.value = true;
    void this.fetch(true).finally(() => (this.isRefreshing.value = false));
  }

  private async fetch(refresh: boolean): Promise<void> {
    const categories = this.categories();
    const at = Date.now();
    try {
      const series = await this.feed.fetch(refresh, at);
      this.source = { kind: "loaded", series, categories: await categories, at };
    } catch (error) {
      this.source = { kind: "failed", error };
    }
    this.present();
  }

  selectCategory(id: number | null): void {
    this.selectedCategory = id;
    this.present();
  }

  selectDay(day: string): void {
    this.selectedDay = day === this.selectedDay ? null : day;
    this.present();
  }

  toggle(group: G): void {
    if (!this.expanded.delete(group)) this.expanded.add(group);
    this.expanded = new Set(this.expanded);
    this.present();
  }

  private present(): void {
    if (this.disposed) return;
    const source = this.source;
    if (source.kind !== "loaded") {
      this.state.value = source;
      return;
    }
    const now = Date.now();
    const inChosenCategory = inCategory(source.series, this.selectedCategory);
    const day = this.selectedDay;
    const shown = day == null ? inChosenCategory : inChosenCategory.filter((s) => this.feed.isOn(s, day));
    this.state.value = {
      kind: "loaded",
      sections: this.feed.sections(shown, now),
      total: source.series.length,
      categories: categoryChips(source.series.map((s) => s.category_ids), source.categories),
      selectedCategory: this.selectedCategory,
      week: this.feed.week(inChosenCategory, localDateOf(now)),
      selectedDay: day,
      expanded: this.expanded,
      now,
    };
  }

  dispose(): void {
    this.disposed = true;
  }
}

export function sharedCategories(): () => Promise<Category[]> {
  let pending: Promise<Category[]> | null = null;
  return () =>
    (pending ??= ipc.getCategories().catch(() => {
      pending = null;
      return [];
    }));
}
