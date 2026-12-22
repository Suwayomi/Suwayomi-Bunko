import { store } from "../../state/store";
import { whileConnected } from "../../utils/lifecycle";
import { offlineScreenContent } from "./components/offline-screen-content";
import { OfflineScreenViewModel } from "./view-model";

export function renderOfflinePage(host: HTMLElement): void {
  const vm = new OfflineScreenViewModel();
  offlineScreenContent(host, vm, {
    onOpen: (meta) => store.navigate("reader", { mangaId: String(meta.chapter.manga_id), chapterId: String(meta.chapter.id) }),
    onDelete: (meta) => vm.delete(meta),
  });
  whileConnected(host, vm.start());
}
