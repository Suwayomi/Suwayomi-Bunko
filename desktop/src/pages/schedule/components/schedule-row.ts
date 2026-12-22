import { DAY_MS, type ReleaseEstimate, type ScheduledSeries } from "../../../api/bindings";
import { t, tn } from "../../../i18n";
import { localDateOf, relativeDate } from "../../../utils/relative-date";
import type { SeriesRowView, Tone } from "./series-row";

function headline(estimate: ReleaseEstimate, now: number): [string, Tone] {
  switch (estimate.type) {
    case "Expected": {
      const date = relativeDate(localDateOf(estimate.at));
      return estimate.at < now - DAY_MS ? [t("Late · expected {date}", { date }), "tertiary"] : [t("Expected {date}", { date }), "primary"];
    }
    case "Ended":
      switch (estimate.reason) {
        case "Completed":
          return [t("Completed"), "muted"];
        case "Cancelled":
          return [t("Cancelled"), "muted"];
        case "Hiatus":
          return [t("On hiatus"), "muted"];
        case "Stalled": {
          const days = estimate.last_upload != null ? Math.floor((now - estimate.last_upload) / DAY_MS) : 0;
          return [tn("No new chapter in {n} day", "No new chapter in {n} days", days), "muted"];
        }
      }
      break;
    case "Unknown":
      return [t("Not enough release data"), "muted"];
  }
}

function cadence(days: number): string {
  if (days === 1) return t("Daily");
  if (days === 7) return t("Weekly");
  return tn("Every ~{n} day", "Every ~{n} days", days);
}

function detail(estimate: ReleaseEstimate): string | null {
  let lastUpload: number | null;
  switch (estimate.type) {
    case "Expected":
      lastUpload = null;
      break;
    case "Ended":
      lastUpload = estimate.last_upload;
      break;
    case "Unknown":
      if (estimate.last_upload == null) return t("The source doesn't date its chapters");
      lastUpload = estimate.last_upload;
  }
  const parts = [
    estimate.type === "Expected" ? cadence(estimate.interval_days) : null,
    lastUpload != null ? t("Last chapter {date}", { date: relativeDate(localDateOf(lastUpload)) }) : null,
  ].filter((p): p is string => p != null);
  return parts.length > 0 ? parts.join(" · ") : null;
}

export function scheduleRowView(series: ScheduledSeries, now: number): SeriesRowView {
  const [text, tone] = headline(series.estimate, now);
  return { manga: series.manga, headline: text, tone, detail: detail(series.estimate) };
}
