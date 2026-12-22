import { type Category, LOCAL_SOURCE_ID, type Manga, type Source } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { t } from "../../../i18n";
import { store } from "../../../state/store";
import { changeSeq } from "../../../state/server-listeners";
import { StateFlow } from "../../../utils/state-flow";
import { SourceLibraryActions } from "../browse/source-library-actions";
import { errorToast } from "../../../components/connection-error";
import { connectionHint } from "../../../utils/connection-hint";
import { enabledLanguages, byLangThenName } from "../../../state/sources";
import { createCategoryOrToast } from "../../../components/category-select-dialog";

export type Search = { kind: "searching" } | { kind: "success"; mangaList: Manga[] } | { kind: "failure"; message: string; noResults: boolean };


const PARALLEL = 5;

export class GlobalSearchViewModel {
  readonly query: StateFlow<string>;
  readonly isLoading = new StateFlow(true);
  readonly installedSources = new StateFlow<Source[]>([]);
  readonly sourcesError = new StateFlow<{ err: unknown } | null>(null);
  readonly results = new StateFlow<ReadonlyMap<string, Search>>(new Map());
  readonly categories = new StateFlow<Category[]>([]);
  readonly libraryActions = new SourceLibraryActions(errorToast);
  private search: string;
  private searchedQuery: string | null = null;
  private generation = 0;
  scrollTop = 0;
  seenChange = changeSeq();

  constructor(initialQuery: string) {
    this.query = new StateFlow(initialQuery);
    this.search = initialQuery;
    this.getSources();
    void this.libraryActions.categories().then((list) => (this.categories.value = list));
  }

  get pinnedOnly(): boolean {
    return store.state.settings.global_search_pinned_only;
  }

  sources(): Source[] {
    const languages = enabledLanguages();
    const pinned = store.state.settings.pinned_sources;
    return this.installedSources.value.filter(
      (s) => (languages.includes(s.lang) || s.id === LOCAL_SOURCE_ID) && (!this.pinnedOnly || pinned.includes(s.id)),
    );
  }

  private getSources(): void {
    this.sourcesError.value = null;
    this.isLoading.value = true;
    ipc.getSourceList().then(
      (sources) => {
        this.installedSources.value = [...sources].sort(byLangThenName);
        this.isLoading.value = false;
        this.readySearch();
      },
      (err) => {
        this.sourcesError.value = { err };
        this.isLoading.value = false;
      },
    );
  }

  retrySources(): void {
    if (!this.isLoading.value) this.getSources();
  }

  readySearch(): void {
    if (this.search !== this.searchedQuery) {
      this.generation++;
      this.results.value = new Map();
      this.searchedQuery = this.search;
    }
    const generation = this.generation;
    const query = this.search;
    const queue = this.sources().filter((s) => !this.results.value.has(s.id));
    if (queue.length === 0) return;
    this.setResults(queue.map((s) => [s.id, { kind: "searching" }]));
    const worker = async () => {
      for (let source = queue.shift(); source; source = queue.shift()) {
        const result = await this.searchSource(source, query);
        if (generation !== this.generation) return;
        this.setResults([[source.id, result]]);
      }
    };
    for (let i = 0; i < PARALLEL; i++) void worker();
  }

  private async searchSource(source: Source, query: string): Promise<Search> {
    try {
      const page = await ipc.getSearchManga(source.id, 1, query, null);
      return page.manga_list.length === 0
        ? { kind: "failure", message: t("No results found"), noResults: true }
        : { kind: "success", mangaList: page.manga_list };
    } catch (err) {
      const hint = connectionHint(err);
      return { kind: "failure", message: hint.kind === "Unauthorized" ? hint.title : hint.detail, noResults: false };
    }
  }

  private setResults(entries: Array<[string, Search]>): void {
    const next = new Map(this.results.value);
    for (const [id, search] of entries) next.set(id, search);
    this.results.value = next;
  }

  async refreshShown(changed: number[] | "all"): Promise<void> {
    const shown = new Map<number, Manga>();
    for (const search of this.results.value.values()) {
      if (search.kind !== "success") continue;
      for (const m of search.mangaList) if (changed === "all" || changed.includes(m.id)) shown.set(m.id, m);
    }
    if (shown.size === 0) return;
    const fetched = await ipc.getMangas([...shown.keys()]).catch(() => []);
    const fresh = new Map(fetched.map((m) => [m.id, m]));
    if (fresh.size === 0) return;
    const next = new Map(this.results.value);
    for (const [sourceId, search] of next) {
      if (search.kind === "success" && search.mangaList.some((m) => fresh.has(m.id))) {
        next.set(sourceId, { kind: "success", mangaList: search.mangaList.map((m) => fresh.get(m.id) ?? m) });
      }
    }
    this.results.value = next;
  }

  setQuery(query: string): void {
    this.query.value = query;
  }

  startSearch(query: string): void {
    this.search = query;
    if (this.sourcesError.value) return this.retrySources();
    this.readySearch();
  }

  setPinnedOnly(pinnedOnly: boolean): void {
    void store.patchSettings({ global_search_pinned_only: pinnedOnly });
    this.readySearch();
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
}
