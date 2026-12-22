import type { Chapter, ChapterProgress, Manga } from "../../api/bindings";
import { localDateOf } from "../../utils/relative-date";

export interface HistoryEntry {
  mangaTitle: string;
  manga: Manga | null;
  cover: string | null;
  chapter: Chapter;
  readAt: number | null;
  pending: boolean;
}

export interface HistoryDay {
  date: string;
  entries: HistoryEntry[];
}

export function groupByDay(entries: HistoryEntry[]): HistoryDay[] {
  const days = new Map<string, HistoryEntry[]>();
  for (const entry of entries) {
    if (entry.readAt === null) continue;
    const date = localDateOf(entry.readAt * 1000);
    const day = days.get(date);
    if (day) day.push(entry);
    else days.set(date, [entry]);
  }
  return [...days].map(([date, list]) => ({ date, entries: list }));
}

export function withProgress(chapter: Chapter, progress: ChapterProgress | undefined): Chapter {
  if (!progress) return chapter;
  return {
    ...chapter,
    read: progress.read ?? chapter.read,
    last_page_read: progress.last_page_read ?? chapter.last_page_read,
    meta: progress.page_offset != null ? { ...chapter.meta, bunko_page_offset: progress.page_offset } : chapter.meta,
  };
}
