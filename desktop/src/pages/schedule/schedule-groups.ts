import type { ScheduledSeries } from "../../api/bindings";
import { N_ } from "../../i18n";
import { compareText } from "../../utils/collate";
import { WEEK_MS } from "./schedule-filters";

export const SCHEDULE_GROUPS = [
  ["DueSoon", N_("Due soon · this week")],
  ["NextWeek", N_("Next week")],
  ["Later", N_("Later")],
  ["Ended", N_("Completed / hiatus")],
  ["Unknown", N_("Not enough release data")],
] as const;

export type ScheduleGroup = (typeof SCHEDULE_GROUPS)[number][0];

interface ScheduleSection {
  group: ScheduleGroup;
  series: ScheduledSeries[];
}

function group(series: ScheduledSeries, now: number): ScheduleGroup {
  const e = series.estimate;
  switch (e.type) {
    case "Expected":
      return e.at < now + WEEK_MS ? "DueSoon" : e.at < now + 2 * WEEK_MS ? "NextWeek" : "Later";
    case "Ended":
      return "Ended";
    case "Unknown":
      return "Unknown";
  }
}

const expectedAt = (s: ScheduledSeries) => (s.estimate.type === "Expected" ? s.estimate.at : Number.MAX_SAFE_INTEGER);
const order = (a: ScheduledSeries, b: ScheduledSeries) => expectedAt(a) - expectedAt(b) || compareText(a.manga.title, b.manga.title);

export function toSections(series: ScheduledSeries[], now: number): ScheduleSection[] {
  return SCHEDULE_GROUPS.map(([id]) => ({ group: id, series: series.filter((s) => group(s, now) === id).sort(order) })).filter((s) => s.series.length > 0);
}
