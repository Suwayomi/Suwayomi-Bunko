import { ipc } from "../../api/ipc";
import { emptyState } from "../../components/empty-state";
import { t } from "../../i18n";
import { store } from "../../state/store";
import { whileConnected } from "../../utils/lifecycle";
import { readerMenu } from "./components/reader-menu";
import { keepScreenOn } from "./keep-screen-on";
import { ReaderMenuViewModel } from "./view-model";

export function renderReaderPage(host: HTMLElement, params: Record<string, string>): void {
  const mangaId = Number(params.mangaId);
  const chapterId = Number(params.chapterId);
  if (!Number.isInteger(mangaId) || !Number.isInteger(chapterId)) {
    host.append(emptyState({ error: true, message: t("No pages found") }));
    return;
  }
  const vm = new ReaderMenuViewModel(mangaId, chapterId);
  const close = () => (store.canGoBack() ? store.goBack() : store.switchTo("library"));
  const stop = readerMenu(host, vm, close);
  const release = keepScreenOn();
  whileConnected(host, () => {
    release();
    stop();
    vm.dispose();
    void ipc.leaveFullscreen();
  });
}
