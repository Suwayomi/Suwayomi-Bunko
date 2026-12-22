import type { OfflineChapterMeta, OfflineManga } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { offlineStates, removeOffline, savedKey } from "../../state/offline-chapters";
import { StateFlow } from "../../utils/state-flow";
import { errorToast } from "../../components/connection-error";

export type State = { kind: "loading" } | { kind: "loaded"; series: OfflineManga[] };

export class OfflineScreenViewModel {
  readonly series = new StateFlow<State>({ kind: "loading" });
  private request = 0;
  private saved: string | null = null;

  start(): () => void {
    return offlineStates.collect((states) => {
      const key = savedKey(states);
      if (key === this.saved) return;
      this.saved = key;
      void this.load();
    });
  }

  private async load(): Promise<void> {
    const request = ++this.request;
    try {
      const series = await ipc.offlineSeries();
      if (request === this.request) this.series.value = { kind: "loaded", series };
    } catch (err) {
      errorToast(err);
    }
  }

  delete(meta: OfflineChapterMeta): void {
    removeOffline([meta.chapter]).catch((err) => {
      errorToast(err);
    });
  }
}
