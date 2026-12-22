import type { Category, DisplayMode, Manga, Source, SourceFilter } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { changeSeq } from "../../../state/server-listeners";
import { store } from "../../../state/store";
import { StateFlow } from "../../../utils/state-flow";
import { SourceLibraryActions } from "./source-library-actions";
import { SourcePager, type GetMangaPage } from "./source-pager";
import { errorToast } from "../../../components/connection-error";
import { createCategoryOrToast } from "../../../components/category-select-dialog";


export class SourceScreenViewModel {
  readonly isLatest: StateFlow<boolean>;
  readonly sourceSearchQuery: StateFlow<string | null>;
  private readonly usingFilters = new StateFlow(false);
  private filters: SourceFilter[] | null = null;
  private query: string | null;
  readonly pager: StateFlow<SourcePager>;
  readonly isSearching = new StateFlow(false);
  readonly activeFilters = new StateFlow(0);
  readonly categories = new StateFlow<Category[]>([]);
  readonly libraryActions = new SourceLibraryActions(errorToast);
  scrollTop = 0;
  seenChange = changeSeq();

  readonly source: Source;
  constructor(
    source: Source,
    initialQuery: string | null,
    startLatest: boolean,
  ) {
    this.source = source;
    this.isLatest = new StateFlow(startLatest);
    this.sourceSearchQuery = new StateFlow(initialQuery);
    this.query = initialQuery;
    this.pager = new StateFlow(this.getPager());
    this.updateSearching();
    this.pager.value.loadNextPage();
    void this.libraryActions.categories().then((list) => (this.categories.value = list));
  }

  get displayMode(): DisplayMode {
    return store.state.settings.catalog_display_mode;
  }

  loadNextPage(): void {
    this.pager.value.loadNextPage();
  }

  setMode(toLatest: boolean): void {
    if (this.isLatest.value !== toLatest || this.isSearching.value) {
      this.isLatest.value = toLatest;
      this.query = null;
      this.sourceSearchQuery.value = null;
      this.usingFilters.value = false;
      this.filters = null;
      this.updatePager();
    }
  }

  private getPager(): SourcePager {
    const searchTerm = this.query;
    const searchFilters = this.filters;
    const id = this.source.id;
    const fail = (err: unknown) => {
      errorToast(err);
      return null;
    };
    let fetcher: GetMangaPage;
    if (searchTerm !== null || this.usingFilters.value) {
      fetcher = (page) => ipc.getSearchManga(id, page, searchTerm, searchFilters).catch(fail);
    } else if (this.isLatest.value) {
      fetcher = (page) => ipc.getLatestManga(id, page).catch(fail);
    } else {
      fetcher = (page) => ipc.getPopularManga(id, page).catch(fail);
    }
    return new SourcePager(fetcher);
  }

  refresh(): void {
    this.updatePager();
  }

  private updatePager(): void {
    this.pager.value.cancel();
    this.scrollTop = 0;
    this.updateSearching();
    this.pager.value = this.getPager();
    this.pager.value.loadNextPage();
  }

  private updateSearching(): void {
    this.isSearching.value = this.query !== null || this.usingFilters.value;
  }

  startSearch(query: string | null): void {
    this.query = query;
    this.updatePager();
  }

  setUsingFilters(usingFilters: boolean): void {
    this.usingFilters.value = usingFilters;
  }

  search(query: string): void {
    this.sourceSearchQuery.value = query;
  }

  updateFilters(filters: SourceFilter[]): void {
    this.filters = filters;
  }

  submitSearch(): void {
    const typed = this.sourceSearchQuery.value;
    this.startSearch(typed !== null && typed.trim() === "" ? null : typed);
  }

  clearSearch(): void {
    if (this.query !== null) this.startSearch(null);
  }

  addToLibrary(manga: Manga, categories: Category[]): void {
    void this.libraryActions.add(manga, categories);
  }

  removeFromLibrary(manga: Manga): void {
    void this.libraryActions.remove(manga);
  }

  createCategory(name: string): Promise<Category | null> {
    return createCategoryOrToast(name, (category) => (this.categories.value = [...this.categories.value, category]));
  }

  selectDisplayMode(displayMode: DisplayMode): void {
    void store.patchSettings({ catalog_display_mode: displayMode });
  }

  dispose(): void {
    this.pager.value.cancel();
  }
}
