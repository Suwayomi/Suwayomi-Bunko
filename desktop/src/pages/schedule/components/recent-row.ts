import { DAY_MS } from "../../../api/bindings";
import { t, tn } from "../../../i18n";
import { localDateOf, relativeDate } from "../../../utils/relative-date";
import { recentGroup, type RecentSeries } from "../recent-releases";
import type { SeriesRowView, Tone } from "./series-row";

function headline(series: RecentSeries, now: number): [string, Tone] {
  const latest = series.latestUpload;
  if (latest == null) return [t("The source doesn't date its chapters"), "muted"];
  const date = relativeDate(localDateOf(latest));
  switch (recentGroup(series, now)) {
    case "Quiet":
      return [tn("No new chapter in {n} day", "No new chapter in {n} days", Math.floor((now - latest) / DAY_MS)), "tertiary"];
    case "Finished":
      return [t("Last chapter {date}", { date }), "muted"];
    default:
      return [t("Released {date}", { date }), "primary"];
  }
}

function detail(series: RecentSeries): string | null {
  const count = series.uploads.length;
  const chapters = count === 0 ? null : tn("{n} new chapter in 30 days", "{n} new chapters in 30 days", count);
  const fetchedAt = series.manga.chapters_last_fetched_at;
  const checked = count === 0 && fetchedAt != null && fetchedAt > 0 ? t("checked {date}", { date: relativeDate(localDateOf(fetchedAt * 1000)) }) : null;
  const parts = [chapters, series.manga.source?.display_name ?? null, checked].filter((p): p is string => p != null);
  return parts.length > 0 ? parts.join(" · ") : null;
}

export function recentRowView(series: RecentSeries, now: number): SeriesRowView {
  const [text, tone] = headline(series, now);
  return { manga: series.manga, headline: text, tone, detail: detail(series) };
}
