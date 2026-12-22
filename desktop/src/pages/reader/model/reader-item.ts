import type { ReaderChapter } from "./reader-chapter";
import type { ReaderPage } from "./reader-page";

export interface ReaderPageSeparator {
  kind: "separator";
  previousChapter: ReaderChapter | null;
  nextChapter: ReaderChapter | null;
}

export type ReaderItem = ReaderPage | ReaderPageSeparator;

export function readerItemKey(item: ReaderItem): string {
  return item.kind === "page"
    ? `${item.chapter.chapter.id}:${item.index2}`
    : `separator:${item.previousChapter?.chapter.id}:${item.nextChapter?.chapter.id}`;
}

export function sameReaderItem(a: ReaderItem, b: ReaderItem): boolean {
  if (a.kind === "page") return b.kind === "page" && a.index2 === b.index2 && a.chapter.chapter.id === b.chapter.chapter.id;
  return b.kind === "separator" && a.previousChapter?.chapter.id === b.previousChapter?.chapter.id && a.nextChapter?.chapter.id === b.nextChapter?.chapter.id;
}
