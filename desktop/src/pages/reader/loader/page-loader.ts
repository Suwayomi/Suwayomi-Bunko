import type { ReaderPage } from "../model/reader-page";

export type PagesState = { kind: "Loading" } | { kind: "Success"; pages: ReaderPage[] } | { kind: "Empty"; error: unknown };

export abstract class PageLoader {
  private recycled = false;

  get isRecycled(): boolean {
    return this.recycled;
  }

  recycle(): void {
    this.recycled = true;
  }

  abstract loadPage(page: ReaderPage): void;
  preloadFirstPages(_count: number): void {}
  cancelPending(): void {}
  retryPage(_page: ReaderPage): void {}
  holdImage(_page: ReaderPage): void {}
  releaseImage(_page: ReaderPage): void {}
}
