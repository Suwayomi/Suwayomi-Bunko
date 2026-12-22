import { DAY_MS } from "../api/bindings";
import { t, uiLocale } from "../i18n";
import { getDateFormat } from "./date-handler";
import { isoDay } from "./dom";

export function localDateOf(epochMillis: number): string {
  return isoDay(new Date(epochMillis));
}

export function dateOfDay(day: string): Date {
  const [y, m, d] = day.split("-").map(Number);
  return new Date(y, m - 1, d);
}

function dayNumber(day: string): number {
  const [y, m, d] = day.split("-").map(Number);
  return Math.round(Date.UTC(y, m - 1, d) / DAY_MS);
}

const formats = new Map<string, Intl.DateTimeFormat>();

export function dateFormat(style: "full" | "weekday" | "short" | "shortWithYear"): Intl.DateTimeFormat {
  const key = `${uiLocale()}|${style}`;
  let f = formats.get(key);
  if (!f) {
    f = new Intl.DateTimeFormat(uiLocale(), DATE_STYLES[style]);
    formats.set(key, f);
  }
  return f;
}

const DATE_STYLES: Record<Parameters<typeof dateFormat>[0], Intl.DateTimeFormatOptions> = {
  full: { dateStyle: "full" },
  weekday: { weekday: "short" },
  short: { weekday: "short", month: "short", day: "numeric" },
  shortWithYear: { weekday: "short", month: "short", day: "numeric", year: "numeric" },
};

let datePattern = "";

export function setRelativeDateFormat(pattern: string): void {
  datePattern = pattern;
}

export function relativeDate(day: string): string {
  const today = localDateOf(Date.now());
  switch (dayNumber(day) - dayNumber(today)) {
    case 0:
      return t("Today");
    case -1:
      return t("Yesterday");
    case 1:
      return t("Tomorrow");
  }
  if (datePattern !== "") return getDateFormat(datePattern)(dateOfDay(day).getTime());
  return dateFormat(day.slice(0, 4) === today.slice(0, 4) ? "short" : "shortWithYear").format(dateOfDay(day));
}

let timeFormat: { locale: string; format: Intl.DateTimeFormat } | null = null;

export function formatTime(epochMillis: number): string {
  if (timeFormat?.locale !== uiLocale()) timeFormat = { locale: uiLocale(), format: new Intl.DateTimeFormat(uiLocale(), { timeStyle: "short" }) };
  return timeFormat.format.format(new Date(epochMillis));
}
