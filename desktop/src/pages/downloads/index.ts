import { matchesKey } from "../../state/key-bindings";
import { store } from "../../state/store";
import { onWindow, whileConnected } from "../../utils/lifecycle";
import { downloadsScreenContent } from "./components/downloads-screen-content";
import { DownloadsScreenViewModel } from "./view-model";

export function renderDownloadsPage(host: HTMLElement): void {
  const vm = new DownloadsScreenViewModel();
  downloadsScreenContent(host, vm, {
    onMangaClick: (mangaId) => store.navigate("manga", { mangaId: String(mangaId) }),
  });
  const onKey = (ev: KeyboardEvent) => {
    if (matchesKey(ev, "refresh")) {
      ev.preventDefault();
      vm.restartDownloader();
    }
  };
  whileConnected(host, onWindow("keydown", onKey));
}
