import type { CacheSizes } from "../../../api/bindings";
import { errorMessage, ipc } from "../../../api/ipc";
import { showToast } from "../../../components/toast";
import { t } from "../../../i18n";
import { StateFlow } from "../../../utils/state-flow";
import { errorToast } from "../../../components/connection-error";
import { offlineStates, savedKey } from "../../../state/offline-chapters";

export class SettingsAdvancedViewModel {
  readonly sizes = new StateFlow<CacheSizes | null>(null);
  private disposed = false;
  private measuring = 0;
  private saved = savedKey(offlineStates.value);
  private readonly stopOffline = offlineStates.subscribe((states) => {
    const saved = savedKey(states);
    if (saved === this.saved) return;
    this.saved = saved;
    void this.measure();
  });

  constructor() {
    void this.measure();
  }

  private async measure(): Promise<void> {
    const ticket = ++this.measuring;
    try {
      const sizes = await ipc.cacheSizes();
      if (!this.disposed && ticket === this.measuring) this.sizes.value = sizes;
    } catch {
    }
  }

  clearImageCache(): Promise<void> {
    return this.clearLocal(ipc.clearImageCache(), t("Couldn't clear the image cache"));
  }

  clearChapterCache(): Promise<void> {
    return this.clearLocal(ipc.clearChapterCache(), t("Couldn't clear the chapter cache"));
  }

  clearOffline(): Promise<void> {
    return this.clearLocal(ipc.removeAllOffline(), t("Couldn't delete the offline chapters"));
  }

  private async clearLocal(cleared: Promise<unknown>, failure: string): Promise<void> {
    try {
      await cleared;
    } catch (err) {
      showToast({ title: failure, detail: errorMessage(err), ok: false });
    }
    void this.measure();
  }

  clearServerPages(): Promise<void> {
    return this.clearServer(true, false);
  }

  clearServerThumbnails(): Promise<void> {
    return this.clearServer(false, true);
  }

  private async clearServer(pages: boolean, thumbnails: boolean): Promise<void> {
    try {
      await ipc.clearServerCache(pages, thumbnails);
      showToast({ title: t("Server cache cleared"), detail: null, ok: true });
    } catch (err) {
      errorToast(err, t("Couldn't clear the server cache"));
    }
  }

  dispose(): void {
    this.disposed = true;
    this.stopOffline();
  }
}
