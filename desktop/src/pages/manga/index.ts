import { emptyState } from "../../components/empty-state";
import { t } from "../../i18n";
import { downloadService, downloadsOf } from "../../state/download-service";
import { matchesKey } from "../../state/key-bindings";
import { offlineStates } from "../../state/offline-chapters";
import { combineMangaUpdates } from "../../state/server-listeners";
import { onWindow, whileConnected } from "../../utils/lifecycle";
import { mangaScreenContent } from "./components/manga-screen-content";
import { MangaScreenViewModel } from "./view-model";

export function renderMangaPage(host: HTMLElement, params: Record<string, string>): void {
  const mangaId = Number(params.mangaId);
  if (!Number.isInteger(mangaId) || mangaId < 0) {
    host.append(emptyState({ error: true, message: t("Failed to load manga") }));
    return;
  }
  const vm = new MangaScreenViewModel(mangaId);
  mangaScreenContent(host, vm);
  vm.selection.bindKeys(host);
  vm.start();

  combineMangaUpdates(host, (ids) => ids.includes(mangaId), () => vm.mangaChanged());

  const onKey = (ev: KeyboardEvent) => {
    if (ev.defaultPrevented) return;
    if (matchesKey(ev, "refresh")) {
      ev.preventDefault();
      void vm.refreshManga();
    }
  };
  const stopKeys = onWindow("keydown", onKey);
  whileConnected(
    host,
    downloadService.collect((state) => vm.downloadsChanged(downloadsOf(state, mangaId))),
    offlineStates.collect((states) => vm.offlineChanged(states)),
    stopKeys,
    () => vm.dispose(),
  );
}
