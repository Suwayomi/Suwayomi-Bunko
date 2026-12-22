import type { Category, Chapter } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { stillOnServer } from "../../state/server-scope";

type OnError = (err: unknown) => void;

async function attempt<T>(call: () => Promise<T>, onError: OnError): Promise<T | null> {
  try {
    return await call();
  } catch (err) {
    onError(err);
    return null;
  }
}

async function chaptersOf(mangaIds: ReadonlySet<number>, onError: OnError): Promise<Chapter[]> {
  const sameServer = stillOnServer();
  const chapters = await attempt(() => ipc.getMangasChapters([...mangaIds]), onError);
  return chapters !== null && sameServer() ? chapters : [];
}

export const libraryBatchActions = {
  async setRead(mangaIds: ReadonlySet<number>, read: boolean, onError: OnError): Promise<void> {
    const chapters = (await chaptersOf(mangaIds, onError)).filter((c) => c.read !== read);
    if (chapters.length === 0) return;
    const owners = [...new Set(chapters.map((c) => c.manga_id))];
    await attempt(() => ipc.updateChapters(chapters.map((c) => c.id), owners, { read, bookmarked: null, last_page_read: null }), onError);
  },

  async downloadUnread(mangaIds: ReadonlySet<number>, onError: OnError): Promise<void> {
    const ids = (await chaptersOf(mangaIds, onError)).filter((c) => !c.read && !c.downloaded).map((c) => c.id);
    if (ids.length > 0) await attempt(() => ipc.batchChapterDownload(ids), onError);
  },

  async sharedCategories(mangaIds: ReadonlySet<number>, onError: OnError): Promise<Category[] | null> {
    const lists = await attempt(() => ipc.getMangasCategories([...mangaIds]), onError);
    if (lists === null) return null;
    let shared: Category[] | null = null;
    for (const { categories } of lists) {
      shared = shared === null ? categories : shared.filter((c) => categories.some((it) => it.id === c.id));
    }
    return shared;
  },

  async setCategories(mangaIds: ReadonlySet<number>, picked: Category[], old: Category[], onError: OnError): Promise<void> {
    const pickedIds = new Set(picked.map((c) => c.id));
    const oldIds = new Set(old.map((c) => c.id));
    const added = [...pickedIds].filter((id) => !oldIds.has(id));
    const removed = [...oldIds].filter((id) => !pickedIds.has(id));
    if (added.length === 0 && removed.length === 0) return;
    await attempt(() => ipc.setMangaCategories([...mangaIds], added, removed), onError);
  },
};
