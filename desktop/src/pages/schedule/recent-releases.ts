import { type Manga, QUIET_AFTER_MS, type ReleaseHistory } from "../../api/bindings";
import { N_ } from "../../i18n";
import { compareText } from "../../utils/collate";
import { localDateOf } from "../../utils/relative-date";
import { isFinished } from "../../utils/release-activity";
import { plusDays, WEEK_DAYS, WEEK_MS, type WeekDay } from "./schedule-filters";

export const RECENT_GROUPS = [
  ["ThisWeek", N_("This week")],
  ["LastWeek", N_("Last week")],
  ["Earlier", N_("Earlier this month")],
  ["Quiet", N_("Quiet · nothing new in 30 days")],
  ["Finished", N_("Completed / hiatus")],
  ["Undated", N_("No release dates")],
] as const;

export type RecentGroup = (typeof RECENT_GROUPS)[number][0];

export interface RecentSeries {
  manga: Manga;
  category_ids: number[];
  uploads: number[];
  latestUpload: number | null;
}

interface RecentSection {
  group: RecentGroup;
  series: RecentSeries[];
}

export function toRecentSeries(history: ReleaseHistory, now: number): RecentSeries {
  const uploads = history.upload_dates.filter((at) => at >= 1 && at <= now).sort((a, b) => b - a);
  const latest = history.latest_upload != null && history.latest_upload <= now ? history.latest_upload : (uploads[0] ?? null);
  return { manga: history.manga, category_ids: history.category_ids, uploads, latestUpload: latest };
}

export function recentGroup(series: RecentSeries, now: number): RecentGroup {
  const latest = series.latestUpload;
  if (latest == null) return "Undated";
  if (now - latest < WEEK_MS) return "ThisWeek";
  if (now - latest < 2 * WEEK_MS) return "LastWeek";
  if (now - latest < QUIET_AFTER_MS) return "Earlier";
  return isFinished(series.manga.status) ? "Finished" : "Quiet";
}

const recentOrder = (a: RecentSeries, b: RecentSeries) =>
  (b.latestUpload ?? Number.MIN_SAFE_INTEGER) - (a.latestUpload ?? Number.MIN_SAFE_INTEGER) || compareText(a.manga.title, b.manga.title);

export function toRecentSections(series: RecentSeries[], now: number): RecentSection[] {
  return RECENT_GROUPS.map(([id]) => ({ group: id, series: series.filter((s) => recentGroup(s, now) === id).sort(recentOrder) })).filter((s) => s.series.length > 0);
}

export function releasedOn(series: RecentSeries, day: string): boolean {
  return series.uploads.some((at) => localDateOf(at) === day);
}

export function pastWeekStrip(series: RecentSeries[], today: string): WeekDay[] {
  const perDay = new Map<string, number>();
  for (const s of series) for (const day of new Set(s.uploads.map(localDateOf))) perDay.set(day, (perDay.get(day) ?? 0) + 1);
  return Array.from({ length: WEEK_DAYS }, (_, offset) => {
    const date = plusDays(today, -offset);
    return { date, releases: perDay.get(date) ?? 0 };
  });
}
