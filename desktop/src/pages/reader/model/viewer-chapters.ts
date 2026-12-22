import type { MoveTo } from "./move-to";
import type { ReaderChapter } from "./reader-chapter";

export class ViewerChapters {
  readonly currChapter: ReaderChapter | null;
  readonly prevChapter: ReaderChapter | null;
  readonly nextChapter: ReaderChapter | null;
  constructor(
    currChapter: ReaderChapter | null,
    prevChapter: ReaderChapter | null,
    nextChapter: ReaderChapter | null,
  ) {
    this.currChapter = currChapter;
    this.prevChapter = prevChapter;
    this.nextChapter = nextChapter;
  }

  copy(change: { currChapter?: ReaderChapter | null; prevChapter?: ReaderChapter | null; nextChapter?: ReaderChapter | null }): ViewerChapters {
    return new ViewerChapters(
      "currChapter" in change ? (change.currChapter ?? null) : this.currChapter,
      "prevChapter" in change ? (change.prevChapter ?? null) : this.prevChapter,
      "nextChapter" in change ? (change.nextChapter ?? null) : this.nextChapter,
    );
  }

  recycle(): void {
    this.currChapter?.recycle();
    this.prevChapter?.recycle();
    this.nextChapter?.recycle();
  }

  neighbour(moveTo: MoveTo): ReaderChapter | null {
    return moveTo === "Previous" ? this.prevChapter : this.nextChapter;
  }

  directionOf(chapter: ReaderChapter): MoveTo | null {
    if (chapter === this.prevChapter) return "Previous";
    if (chapter === this.nextChapter) return "Next";
    return null;
  }

  move(moveTo: MoveTo): ViewerChapters {
    if (moveTo === "Previous") {
      this.nextChapter?.recycle();
      return new ViewerChapters(this.prevChapter, null, this.currChapter);
    }
    this.prevChapter?.recycle();
    return new ViewerChapters(this.nextChapter, this.currChapter, null);
  }
}
