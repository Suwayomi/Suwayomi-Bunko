import { StateFlow } from "../../../utils/state-flow";
import type { ReaderFailure } from "../reader-failure";
import type { ReaderChapter } from "./reader-chapter";

type ReaderPageStatus = "QUEUE" | "WORKING" | "READY" | "ERROR";

export class ReaderPage {
  readonly kind = "page";
  readonly image = new StateFlow<HTMLImageElement | null>(null);
  readonly status = new StateFlow<ReaderPageStatus>("QUEUE");
  readonly error = new StateFlow<ReaderFailure | null>(null);

  readonly url: string;
  readonly index2: number;
  readonly chapter: ReaderChapter;
  constructor(
    url: string,
    index2: number,
    chapter: ReaderChapter,
  ) {
    this.url = url;
    this.index2 = index2;
    this.chapter = chapter;
  }
}
