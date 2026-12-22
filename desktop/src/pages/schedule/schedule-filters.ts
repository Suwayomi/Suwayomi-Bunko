import { DAY_MS, type Category, type ScheduledSeries } from "../../api/bindings";
import { isoDay } from "../../utils/dom";
import { dateOfDay, localDateOf } from "../../utils/relative-date";

export interface CategoryChip {
  id: number;
  name: string;
  count: number;
}

export interface WeekDay {
  date: string;
  releases: number;
}

export const WEEK_DAYS = 7;
export const WEEK_MS = WEEK_DAYS * DAY_MS;

export function categoryChips(categoryIds: number[][], categories: Category[]): CategoryChip[] {
  return [...categories]
    .sort((a, b) => a.order - b.order)
    .map((category) => ({ id: category.id, name: category.name, count: categoryIds.filter((ids) => ids.includes(category.id)).length }))
    .filter((chip) => chip.count > 0);
}

export function inCategory<T extends { category_ids: number[] }>(series: T[], id: number | null): T[] {
  return id == null ? series : series.filter((s) => s.category_ids.includes(id));
}

export function expectedOn(series: ScheduledSeries): string | null {
  return series.estimate.type === "Expected" ? localDateOf(series.estimate.at) : null;
}

export function plusDays(day: string, offset: number): string {
  const date = dateOfDay(day);
  date.setDate(date.getDate() + offset);
  return isoDay(date);
}

export function weekStrip(series: ScheduledSeries[], today: string): WeekDay[] {
  const perDay = new Map<string, number>();
  for (const s of series) {
    const day = expectedOn(s);
    if (day) perDay.set(day, (perDay.get(day) ?? 0) + 1);
  }
  return Array.from({ length: WEEK_DAYS }, (_, offset) => {
    const date = plusDays(today, offset);
    return { date, releases: perDay.get(date) ?? 0 };
  });
}
