import type { Manga, MangaPage } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { StateFlow } from "../../../utils/state-flow";

export type GetMangaPage = (page: number) => Promise<MangaPage | null>;

export class SourcePager {
  private readonly sourceManga = new StateFlow<Manga[]>([]);
  private changedManga = new Map<number, Manga>();
  readonly mangas = new StateFlow<Manga[]>([]);
  readonly pageNum = new StateFlow(0);
  readonly hasNextPage = new StateFlow(true);
  readonly loading = new StateFlow(true);
  readonly pageFailed = new StateFlow(false);
  private busy = false;
  private cancelled = false;

  private readonly fetcher: GetMangaPage;
  constructor(fetcher: GetMangaPage) {
    this.fetcher = fetcher;
  }

  loadNextPage(): void {
    if (!this.hasNextPage.value || this.busy || this.cancelled) return;
    this.busy = true;
    void (async () => {
      try {
        if (this.sourceManga.value.length === 0) this.loading.value = true;
        this.pageFailed.value = false;
        this.pageNum.value++;
        const page = await this.fetcher(this.pageNum.value);
        if (this.cancelled) return;
        if (page) {
          const fresh = new Map(page.manga_list.map((m) => [m.id, m]));
          const known = new Set(this.sourceManga.value.map((m) => m.id));
          this.sourceManga.value = [
            ...this.sourceManga.value.map((m) => fresh.get(m.id) ?? m),
            ...[...fresh.values()].filter((m) => !known.has(m.id)),
          ];
          this.hasNextPage.value = page.has_next_page;
        } else {
          this.pageNum.value--;
          this.pageFailed.value = true;
        }
      } finally {
        this.busy = false;
        if (!this.cancelled) {
          this.loading.value = false;
          this.present();
        }
      }
    })();
  }

  mangaChanged(ids: number[]): void {
    const listed = new Set(this.sourceManga.value.map((m) => m.id));
    const wanted = ids.filter((id) => listed.has(id));
    if (wanted.length === 0) return;
    void (async () => {
      const fetched = await ipc.getMangas(wanted).catch(() => []);
      if (this.cancelled || fetched.length === 0) return;
      for (const manga of fetched) this.changedManga.set(manga.id, manga);
      this.present();
    })();
  }

  refreshListed(): void {
    this.mangaChanged(this.sourceManga.value.map((m) => m.id));
  }

  cancel(): void {
    this.cancelled = true;
  }

  private present(): void {
    this.mangas.value = this.sourceManga.value.map((m) => this.changedManga.get(m.id) ?? m);
  }
}
