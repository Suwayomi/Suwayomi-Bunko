export function resumePageIndex(lastPageRead: number, pageCount: number): number {
  return pageCount <= 0 || lastPageRead < 1 || lastPageRead >= pageCount - 1 ? 0 : lastPageRead;
}
