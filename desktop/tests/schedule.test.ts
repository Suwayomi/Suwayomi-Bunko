import assert from "node:assert/strict";
import { afterEach, beforeEach, describe, it, mock } from "node:test";
import type { Category, ReleaseHistory, ScheduledSeries } from "../src/api/bindings";
import { pastWeekStrip, recentGroup, toRecentSections, toRecentSeries, type RecentSeries } from "../src/pages/schedule/recent-releases";
import { ReleaseFeedViewModel, UPCOMING, type FeedState, type ReleaseFeed } from "../src/pages/schedule/release-feed-view-model";
import { weekStrip } from "../src/pages/schedule/schedule-filters";
import { toSections, type ScheduleGroup } from "../src/pages/schedule/schedule-groups";
import { category, dayFrom, days, expected, manga, NOW, noon, scheduled, TODAY } from "./fixtures";

const titles = (sections: Array<{ group: string; series: Array<{ manga: { title: string } }> }>) =>
  sections.map((s) => [s.group, s.series.map((x) => x.manga.title)]);

describe("toSections (Upcoming)", () => {
  it("groups by the expected release and orders by time, then title", () => {
    const series = [
      scheduled(1, "Later One", expected(NOW + days(20))),
      scheduled(2, "Soon B", expected(NOW + days(2))),
      scheduled(3, "Soon A", expected(NOW + days(2))),
      scheduled(4, "Sooner", expected(NOW + days(1))),
      scheduled(5, "Next", expected(NOW + days(10))),
      scheduled(6, "Done", { type: "Ended", reason: "Completed", last_upload: null }),
      scheduled(7, "Who Knows", { type: "Unknown", last_upload: null }),
    ];
    assert.deepEqual(titles(toSections(series, NOW)), [
      ["DueSoon", ["Sooner", "Soon A", "Soon B"]],
      ["NextWeek", ["Next"]],
      ["Later", ["Later One"]],
      ["Ended", ["Done"]],
      ["Unknown", ["Who Knows"]],
    ]);
  });

  it("puts a release overdue in Due soon and leaves out empty sections", () => {
    const series = [scheduled(1, "Overdue", expected(NOW - days(3))), scheduled(2, "Edge", expected(NOW + days(7)))];
    assert.deepEqual(titles(toSections(series, NOW)), [
      ["DueSoon", ["Overdue"]],
      ["NextWeek", ["Edge"]],
    ]);
  });
});

describe("weekStrip (Upcoming)", () => {
  it("is today and the six days after it, counting the titles expected each day", () => {
    const series = [
      scheduled(1, "A", expected(noon(TODAY))),
      scheduled(2, "B", expected(noon(dayFrom(TODAY, 2)))),
      scheduled(3, "C", expected(noon(dayFrom(TODAY, 2)) + 3600_000)),
      scheduled(4, "Too late", expected(noon(dayFrom(TODAY, 7)))),
      scheduled(5, "Past", expected(noon(dayFrom(TODAY, -1)))),
      scheduled(6, "Ended", { type: "Ended", reason: "Completed", last_upload: noon(TODAY) }),
    ];
    assert.deepEqual(weekStrip(series, TODAY), [
      { date: TODAY, releases: 1 },
      { date: dayFrom(TODAY, 1), releases: 0 },
      { date: dayFrom(TODAY, 2), releases: 2 },
      { date: dayFrom(TODAY, 3), releases: 0 },
      { date: dayFrom(TODAY, 4), releases: 0 },
      { date: dayFrom(TODAY, 5), releases: 0 },
      { date: dayFrom(TODAY, 6), releases: 0 },
    ]);
  });
});

function recent(id: number, title: string, uploads: number[], status: "ONGOING" | "COMPLETED" = "ONGOING"): RecentSeries {
  return { manga: manga(id, title, status), category_ids: [], uploads, latestUpload: uploads[0] ?? null };
}

describe("recent releases", () => {
  it("keeps only past uploads, newest first, and trusts the server's latest only when it is not in the future", () => {
    const history = (latest: number | null): ReleaseHistory => ({
      manga: manga(1, "A"),
      upload_dates: [NOW - days(3), 0, NOW + days(1), NOW - days(1)],
      latest_upload: latest,
      ani_list_id: null,
      category_ids: [4],
    });
    assert.deepEqual(toRecentSeries(history(null), NOW), {
      manga: manga(1, "A"),
      category_ids: [4],
      uploads: [NOW - days(1), NOW - days(3)],
      latestUpload: NOW - days(1),
    });
    assert.equal(toRecentSeries(history(NOW - days(2)), NOW).latestUpload, NOW - days(2));
    assert.equal(toRecentSeries(history(NOW + days(2)), NOW).latestUpload, NOW - days(1));
  });

  it("groups by the latest upload; a quiet title that has finished is Finished", () => {
    assert.equal(recentGroup(recent(1, "A", [NOW - days(1)]), NOW), "ThisWeek");
    assert.equal(recentGroup(recent(1, "A", [NOW - days(8)]), NOW), "LastWeek");
    assert.equal(recentGroup(recent(1, "A", [NOW - days(20)]), NOW), "Earlier");
    assert.equal(recentGroup(recent(1, "A", [NOW - days(30)]), NOW), "Quiet");
    assert.equal(recentGroup(recent(1, "A", [NOW - days(30)], "COMPLETED"), NOW), "Finished");
    assert.equal(recentGroup(recent(1, "A", [NOW - days(1)], "COMPLETED"), NOW), "ThisWeek");
    assert.equal(recentGroup(recent(1, "A", []), NOW), "Undated");
  });

  it("orders each section newest first, then by title", () => {
    const series = [
      recent(1, "Older", [NOW - days(3)]),
      recent(2, "b newest", [NOW - days(1)]),
      recent(3, "A newest", [NOW - days(1)]),
      recent(4, "Silent", []),
      recent(5, "Dormant", [NOW - days(40)]),
    ];
    assert.deepEqual(titles(toRecentSections(series, NOW)), [
      ["ThisWeek", ["A newest", "b newest", "Older"]],
      ["Quiet", ["Dormant"]],
      ["Undated", ["Silent"]],
    ]);
  });

  it("strips today and the six days before it, counting a title once a day", () => {
    const series = [
      recent(1, "A", [noon(TODAY), noon(TODAY) - 3600_000, noon(dayFrom(TODAY, -6))]),
      recent(2, "B", [noon(TODAY), noon(dayFrom(TODAY, -7))]),
    ];
    const strip = pastWeekStrip(series, TODAY);
    assert.deepEqual(strip.map((d) => d.date), [0, -1, -2, -3, -4, -5, -6].map((n) => dayFrom(TODAY, n)));
    assert.deepEqual(strip.map((d) => d.releases), [2, 0, 0, 0, 0, 0, 1]);
  });
});

function fakeFeed(answers: Array<ScheduledSeries[] | Error>) {
  const calls: boolean[] = [];
  const feed: ReleaseFeed<ScheduledSeries, ScheduleGroup> = {
    ...UPCOMING,
    fetch: async (refresh) => {
      calls.push(refresh);
      const answer = answers.length > 1 ? answers.shift()! : answers[0];
      if (answer instanceof Error) throw answer;
      return answer;
    },
  };
  return { feed, calls };
}

const settled = () => new Promise((resolve) => setImmediate(resolve));

type Loaded = Extract<FeedState<ScheduledSeries, ScheduleGroup>, { kind: "loaded" }>;

function loaded(vm: ReleaseFeedViewModel<ScheduledSeries, ScheduleGroup>): Loaded {
  const state = vm.state.value;
  assert.equal(state.kind, "loaded");
  return state as Loaded;
}

describe("ReleaseFeedViewModel", () => {
  const CATEGORIES: Category[] = [category(2, "Reading", 1), category(1, "Default", 0), category(3, "Empty", 2)];
  const SERIES = [
    scheduled(1, "Today", expected(noon(TODAY)), [1]),
    scheduled(2, "In two days", expected(noon(dayFrom(TODAY, 2))), [2]),
    scheduled(3, "Next week", expected(NOW + days(9)), [1, 2]),
    scheduled(4, "Ended", { type: "Ended", reason: "Completed", last_upload: null }, []),
  ];
  let vms: Array<{ dispose(): void }> = [];
  const make = (feed: ReleaseFeed<ScheduledSeries, ScheduleGroup>) => {
    const vm = new ReleaseFeedViewModel(feed, async () => CATEGORIES);
    vms.push(vm);
    return vm;
  };

  beforeEach(() => mock.timers.enable({ apis: ["Date"], now: NOW }));
  afterEach(() => {
    for (const vm of vms) vm.dispose();
    vms = [];
    mock.timers.reset();
  });

  it("loads, then shows the sections, the categories that hold titles and the week", async () => {
    const vm = make(fakeFeed([SERIES]).feed);
    assert.equal(vm.state.value.kind, "loading");
    await settled();
    const state = loaded(vm);
    assert.deepEqual(titles(state.sections), [
      ["DueSoon", ["Today", "In two days"]],
      ["NextWeek", ["Next week"]],
      ["Ended", ["Ended"]],
    ]);
    assert.equal(state.total, 4);
    assert.deepEqual(state.categories, [
      { id: 1, name: "Default", count: 2 },
      { id: 2, name: "Reading", count: 2 },
    ]);
    assert.deepEqual(state.week.map((d) => d.releases), [1, 0, 1, 0, 0, 0, 0]);
    assert.deepEqual([...state.expanded], ["DueSoon", "NextWeek", "Later"]);
  });

  it("filters by category, and the week strip with it", async () => {
    const vm = make(fakeFeed([SERIES]).feed);
    await settled();
    vm.selectCategory(2);
    const state = loaded(vm);
    assert.deepEqual(titles(state.sections), [
      ["DueSoon", ["In two days"]],
      ["NextWeek", ["Next week"]],
    ]);
    assert.equal(state.total, 4);
    assert.deepEqual(state.week.map((d) => d.releases), [0, 0, 1, 0, 0, 0, 0]);
    vm.selectCategory(null);
    assert.equal(loaded(vm).sections.length, 3);
  });

  it("filters by a day of the strip; picking it again clears the filter", async () => {
    const vm = make(fakeFeed([SERIES]).feed);
    await settled();
    vm.selectDay(dayFrom(TODAY, 2));
    assert.deepEqual(titles(loaded(vm).sections), [["DueSoon", ["In two days"]]]);
    assert.equal(loaded(vm).selectedDay, dayFrom(TODAY, 2));
    assert.deepEqual(loaded(vm).week.map((d) => d.releases), [1, 0, 1, 0, 0, 0, 0]);
    vm.selectDay(dayFrom(TODAY, 2));
    assert.equal(loaded(vm).selectedDay, null);
    assert.equal(loaded(vm).sections.length, 3);
  });

  it("folds and unfolds a section", async () => {
    const vm = make(fakeFeed([SERIES]).feed);
    await settled();
    vm.toggle("DueSoon");
    assert.deepEqual([...loaded(vm).expanded], ["NextWeek", "Later"]);
    vm.toggle("DueSoon");
    assert.ok(loaded(vm).expanded.has("DueSoon"));
  });

  it("shows a failure, and Retry loads again from the skeleton", async () => {
    const failure = new Error("offline");
    const { feed, calls } = fakeFeed([failure, SERIES]);
    const vm = make(feed);
    await settled();
    assert.deepEqual(vm.state.value, { kind: "failed", error: failure });
    vm.load();
    assert.equal(vm.state.value.kind, "loading");
    await settled();
    assert.equal(loaded(vm).total, 4);
    assert.deepEqual(calls, [false, false]);
  });

  it("refreshes behind the list, once at a time", async () => {
    const { feed, calls } = fakeFeed([SERIES]);
    const vm = make(feed);
    await settled();
    vm.refresh();
    vm.refresh();
    assert.equal(vm.isRefreshing.value, true);
    assert.equal(vm.state.value.kind, "loaded");
    await settled();
    assert.equal(vm.isRefreshing.value, false);
    assert.deepEqual(calls, [false, true]);
  });
});
