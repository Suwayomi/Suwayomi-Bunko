import { changeSeq, mangaChangedSince, onMangaChanged } from "../../../state/server-listeners";
import { store, type Route } from "../../../state/store";
import { whileConnected } from "../../../utils/lifecycle";
import { globalSearchScreenContent } from "./components/global-search-screen-content";
import { GlobalSearchViewModel } from "./view-model";
import { rememberSource } from "../../../state/sources";

const screens = new WeakMap<Route, GlobalSearchViewModel>();

export function renderGlobalSearchPage(host: HTMLElement, params: Record<string, string>): void {
  const route = store.getRoute();
  let vm = screens.get(route);
  if (!vm) {
    vm = new GlobalSearchViewModel(params.query ?? "");
    screens.set(route, vm);
  } else {
    vm.readySearch();
    const missed = mangaChangedSince(vm.seenChange);
    if (missed === "all" || missed.length > 0) void vm.refreshShown(missed);
  }
  const model = vm;
  globalSearchScreenContent(host, model, {
    onSourceClick: (source) => {
      rememberSource(source);
      store.navigate("source", { sourceId: source.id, query: model.query.value });
    },
    onMangaClick: (manga) => store.navigate("manga", { mangaId: String(manga.id) }),
  });
  onMangaChanged(host, (ids) => void model.refreshShown(ids));
  whileConnected(host, () => (model.seenChange = changeSeq()));
}
