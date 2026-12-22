import { events, on } from "../../api/ipc";
import { noServerState } from "../../components/empty-state";
import { toolbar } from "../../components/toolbar";
import { t } from "../../i18n";
import { matchesKey } from "../../state/key-bindings";
import { combineMangaUpdates } from "../../state/server-listeners";
import { store } from "../../state/store";
import { onWindow, whileConnected } from "../../utils/lifecycle";
import { readHistoryContent } from "./components/read-history-content";
import { ReadHistoryViewModel } from "./view-model";

export function renderHistoryPage(host: HTMLElement): void {
  if (!store.state.serverConfigured) {
    host.append(
      toolbar({ title: t("History") }).root,
      noServerState(),
    );
    return;
  }

  const vm = new ReadHistoryViewModel();
  readHistoryContent(host, vm, {
    onResume: (entry) => store.navigate("reader", { mangaId: String(entry.chapter.manga_id), chapterId: String(entry.chapter.id) }),
    onOpenManga: (entry) => store.navigate("manga", { mangaId: String(entry.chapter.manga_id) }),
  });
  vm.start();

  combineMangaUpdates(host, () => true, () => vm.scheduleReload());

  const onKey = (ev: KeyboardEvent) => {
    if (matchesKey(ev, "refresh")) {
      ev.preventDefault();
      vm.reload(true);
    }
  };
  const stopKeys = onWindow("keydown", onKey);
  whileConnected(
    host,
    on(events.syncStatus, () => vm.queueChanged()),
    stopKeys,
    () => vm.dispose(),
  );
}
