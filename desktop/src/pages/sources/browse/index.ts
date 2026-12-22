import { ipc } from "../../../api/ipc";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { changeSeq, mangaChangedSince, onMangaChanged } from "../../../state/server-listeners";
import { store, type Route } from "../../../state/store";
import { whileConnected } from "../../../utils/lifecycle";
import { sourceScreenContent } from "./components/source-screen-content";
import { SourceFiltersViewModel } from "./filter/view-model";
import { SourceScreenViewModel } from "./view-model";
import { connectionErrorState } from "../../../components/connection-error";
import { rememberSource, knownSource } from "../../../state/sources";

const screens = new WeakMap<Route, SourceScreenViewModel>();
const filterScreens = new WeakMap<Route, SourceFiltersViewModel>();

export async function renderSourcePage(host: HTMLElement, params: Record<string, string>): Promise<void> {
  const route = store.getRoute();
  let vm = screens.get(route);
  if (!vm) {
    let source = knownSource(params.sourceId);
    if (!source) {
      try {
        source = await ipc.getSource(params.sourceId);
      } catch (err) {
        if (!host.isConnected) return;
        host.append(toolbar({ title: t("Browse"), back: true }).root, connectionErrorState(err, () => void renderAgain(host, params)));
        return;
      }
      if (!host.isConnected) return;
      rememberSource(source);
    }
    vm = new SourceScreenViewModel(source, params.query ?? null, params.latest === "1");
    screens.set(route, vm);
  }
  let filterVm = filterScreens.get(route);
  if (!filterVm) {
    filterVm = new SourceFiltersViewModel(vm.source.id);
    filterScreens.set(route, filterVm);
  }
  const model = vm;
  const missed = mangaChangedSince(model.seenChange);
  if (missed === "all") model.pager.value.refreshListed();
  else model.pager.value.mangaChanged(missed);
  sourceScreenContent(host, model, filterVm, (manga) => store.navigate("manga", { mangaId: String(manga.id) }));
  onMangaChanged(host, (ids) => (ids === "all" ? model.pager.value.refreshListed() : model.pager.value.mangaChanged(ids)));
  whileConnected(host, () => {
    model.seenChange = changeSeq();
    if (!store.isOnStack(route)) model.dispose();
  });
}

function renderAgain(host: HTMLElement, params: Record<string, string>): Promise<void> {
  host.replaceChildren();
  return renderSourcePage(host, params);
}
