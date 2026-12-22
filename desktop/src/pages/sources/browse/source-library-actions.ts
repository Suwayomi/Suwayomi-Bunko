import { type Category, DEFAULT_CATEGORY_ID, type Manga } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";

export class SourceLibraryActions {
  private readonly onError: (err: unknown) => void;
  constructor(onError: (err: unknown) => void) {
    this.onError = onError;
  }

  async categories(): Promise<Category[]> {
    try {
      return (await ipc.getCategories()).filter((c) => c.id !== DEFAULT_CATEGORY_ID);
    } catch (err) {
      this.onError(err);
      return [];
    }
  }

  async add(manga: Manga, categories: Category[]): Promise<void> {
    try {
      await ipc.addMangaToLibrary(manga.id);
    } catch (err) {
      this.onError(err);
      return;
    }
    try {
      await ipc.setMangaCategories([manga.id], categories.length === 0 ? [DEFAULT_CATEGORY_ID] : categories.map((c) => c.id), []);
    } catch (err) {
      this.onError(err);
    }
  }

  async duplicates(manga: Manga): Promise<Manga[]> {
    return ipc.getDuplicateLibraryManga(manga.id, manga.title).catch(() => []);
  }

  async remove(manga: Manga): Promise<void> {
    try {
      await ipc.removeMangaFromLibrary([manga.id]);
    } catch (err) {
      this.onError(err);
    }
  }
}
