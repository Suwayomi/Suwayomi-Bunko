import { ServerPageLoader } from "./loader/server-page-loader";
import type { PagesState } from "./loader/page-loader";
import { LOADING, type ReaderChapter } from "./model/reader-chapter";
import type { StateFlow } from "../../utils/state-flow";

export class ChapterLoader {
  loadChapter(chapter: ReaderChapter): StateFlow<PagesState> {
    const loaded = chapter.state.value;
    if (loaded.kind === "Loaded" && chapter.pageLoader !== null) return loaded.pages;
    chapter.state.value = LOADING;
    chapter.pageLoader?.recycle();
    const loader = new ServerPageLoader(chapter);
    const pages = loader.getPages();
    const stop = pages.subscribe((state) => {
      if (state.kind === "Loading") return;
      stop();
      if (state.kind === "Empty") chapter.state.value = { kind: "Error", error: state.error };
    });
    chapter.pageLoader = loader;
    chapter.state.value = { kind: "Loaded", pages };
    return pages;
  }
}
