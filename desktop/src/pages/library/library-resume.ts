import type { Chapter, Manga } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { serverScope } from "../../state/server-scope";
import { StateFlow } from "../../utils/state-flow";

export interface ResumeEntry {
  manga: Manga;
  chapter: Chapter;
  inProgress: boolean;
}

function resumeChapter(chapters: Chapter[], lastReadId: number): Chapter | null {
  const ordered = [...chapters].sort((a, b) => a.index - b.index);
  const last = ordered.find((c) => c.id === lastReadId);
  if (!last) return null;
  return !last.read ? last : (ordered.find((c) => c.index > last.index && !c.read) ?? null);
}

class LibraryResume {
  readonly entry = new StateFlow<ResumeEntry | null>(null);
  private request = 0;
  private scope = "";

  get latest(): ResumeEntry | null {
    return this.entry.value;
  }

  async refresh(): Promise<void> {
    const request = ++this.request;
    const scope = serverScope();
    if (scope !== this.scope) this.entry.value = null;
    this.scope = scope;
    const next = await this.load();
    if (request === this.request) this.entry.value = next;
  }

  private async load(): Promise<ResumeEntry | null> {
    const last = await ipc.getLastReadChapter().catch(() => null);
    if (!last) return null;
    const chapters = await ipc.getReaderChapters(last.manga.id, null).catch(() => null);
    if (!chapters) return null;
    const chapter = resumeChapter(chapters, last.chapter.id);
    return chapter ? { manga: last.manga, chapter, inProgress: chapter.last_page_read > 0 } : null;
  }
}

export const libraryResume = new LibraryResume();
