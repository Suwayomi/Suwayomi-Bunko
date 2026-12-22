import type { Chapter } from "../../../api/bindings";
import { StateFlow } from "../../../utils/state-flow";
import type { PageLoader, PagesState } from "../loader/page-loader";

export type ReaderChapterState =
  | { kind: "Wait" }
  | { kind: "Loading" }
  | { kind: "Error"; error: unknown }
  | { kind: "Loaded"; pages: StateFlow<PagesState> };

export const WAIT: ReaderChapterState = { kind: "Wait" };
export const LOADING: ReaderChapterState = { kind: "Loading" };

export class ReaderChapter {
  readonly state = new StateFlow<ReaderChapterState>(WAIT);
  readonly pages = new StateFlow<PagesState>({ kind: "Loading" });
  pageLoader: PageLoader | null = null;
  private recycled = false;
  private unfollow: (() => void) | null = null;

  readonly chapter: Chapter;
  constructor(chapter: Chapter) {
    this.chapter = chapter;
    this.state.subscribe((state) => {
      this.unfollow?.();
      this.unfollow = state.kind === "Loaded" ? state.pages.collect((pages) => (this.pages.value = pages)) : null;
    });
  }

  get isRecycled(): boolean {
    return this.recycled;
  }

  recycle(): void {
    this.recycled = true;
    this.unfollow?.();
    this.unfollow = null;
    this.pageLoader?.recycle();
    this.pageLoader = null;
    this.state.value = WAIT;
  }
}
