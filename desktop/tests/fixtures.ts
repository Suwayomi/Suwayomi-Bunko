import { DAY_MS, type Category, type Extension, type Manga, type MangaStatus, type ReleaseEstimate, type ScheduledSeries } from "../src/api/bindings";
import { isoDay } from "../src/utils/dom";

export function noon(day: string): number {
  const [y, m, d] = day.split("-").map(Number);
  return new Date(y, m - 1, d, 12).getTime();
}

export function dayFrom(day: string, offset: number): string {
  const date = new Date(noon(day));
  date.setDate(date.getDate() + offset);
  return isoDay(date);
}

export const TODAY = "2026-12-16";
export const NOW = noon(TODAY);
export const days = (n: number): number => n * DAY_MS;

export function manga(id: number, title: string, status: MangaStatus = "ONGOING"): Manga {
  return { id, title, status } as Partial<Manga> as Manga;
}

export function scheduled(id: number, title: string, estimate: ReleaseEstimate, category_ids: number[] = []): ScheduledSeries {
  return { manga: manga(id, title), category_ids, estimate };
}

export const expected = (at: number): ReleaseEstimate => ({ type: "Expected", at, interval_days: 7 });

export function category(id: number, name: string, order: number): Category {
  return { id, name, order, default: false, meta: { example: 0 }, size: 0 };
}

export function extension(name: string, lang: string, state: Partial<Extension> = {}): Extension {
  return {
    name,
    pkg_name: `eu.kanade.${name.toLowerCase().replaceAll(" ", "")}`,
    version_name: "1.4.1",
    version_code: 1,
    lang,
    icon_url: "",
    installed: false,
    has_update: false,
    obsolete: false,
    is_nsfw: false,
    ...state,
  };
}
