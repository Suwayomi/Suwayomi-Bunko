import type { AppSettings, FilterState, Manga, Sort } from "../../api/bindings";

function matches(state: FilterState, value: boolean): boolean {
  return state === "INCLUDED" ? value : state === "EXCLUDED" ? !value : true;
}

function isStarted(m: Manga): boolean {
  return (m.chapter_count ?? 0) > (m.unread_count ?? 0) || (m.last_read_at ?? 0) > 0;
}

export function filterActive(s: AppSettings): boolean {
  return [s.filter_downloaded, s.filter_unread, s.filter_completed, s.filter_started, s.filter_bookmarked].some((f) => f !== "IGNORED");
}

function passesFilters(m: Manga, s: AppSettings): boolean {
  return (
    matches(s.filter_downloaded, (m.download_count ?? 0) > 0) &&
    matches(s.filter_unread, (m.unread_count ?? 0) > 0) &&
    matches(s.filter_completed, m.status === "COMPLETED") &&
    matches(s.filter_started, isStarted(m)) &&
    matches(s.filter_bookmarked, (m.bookmark_count ?? 0) > 0)
  );
}

const searchTexts = new WeakMap<Manga, string>();

function searchText(m: Manga): string {
  let text = searchTexts.get(m);
  if (text === undefined) {
    text = [m.title, m.author ?? "", m.artist ?? "", ...m.genre, m.description ?? "", m.status.replace(/_/g, " ")].join("\n").toLocaleLowerCase();
    searchTexts.set(m, text);
  }
  return text;
}

export function searchWords(query: string): string[] {
  return query.trim().toLocaleLowerCase().split(/\s+/).filter(Boolean);
}

export function matchesSearch(m: Manga, words: readonly string[]): boolean {
  if (words.length === 0) return true;
  const text = searchText(m);
  return words.every((w) => text.includes(w));
}

const collator = new Intl.Collator(undefined, { sensitivity: "base", numeric: true });

function comparator(sort: Sort, ascending: boolean): (a: Manga, b: Manga) => number {
  const by = (pick: (m: Manga) => number | null) => (a: Manga, b: Manga) => (pick(a) ?? 0) - (pick(b) ?? 0);
  switch (sort) {
    case "ALPHABETICAL":
      return (a, b) => collator.compare(a.title, b.title);
    case "UNREAD":
      return (a, b) => {
        const [x, y] = [a.unread_count ?? 0, b.unread_count ?? 0];
        if (x === y) return 0;
        if (x === 0) return ascending ? 1 : -1;
        if (y === 0) return ascending ? -1 : 1;
        return x - y;
      };
    case "DATE_ADDED":
      return by((m) => m.in_library_at);
    case "LAST_READ":
      return by((m) => m.last_read_at);
    case "LATEST_CHAPTER":
      return by((m) => m.latest_upload_at);
    case "LATEST_FETCHED":
      return by((m) => m.latest_fetch_at);
    case "LAST_UPDATE_CHECK":
      return by((m) => m.chapters_last_fetched_at);
    case "TOTAL_CHAPTERS":
      return by((m) => m.chapter_count);
    case "DOWNLOADED":
      return by((m) => m.download_count);
  }
}

export function shownKey(s: AppSettings): string {
  return [s.filter_downloaded, s.filter_unread, s.filter_completed, s.filter_started, s.filter_bookmarked, s.sort_mode, s.sort_ascending].join("|");
}

export function shownManga(all: readonly Manga[], s: AppSettings, onDevice: ReadonlySet<number> | null = null): Manga[] {
  const shown = all.filter((m) => passesFilters(m, s) && (onDevice === null || onDevice.has(m.id)));
  const cmp = comparator(s.sort_mode, s.sort_ascending);
  const sign = s.sort_ascending ? 1 : -1;
  return shown.sort((a, b) => sign * cmp(a, b) || collator.compare(a.title, b.title));
}
