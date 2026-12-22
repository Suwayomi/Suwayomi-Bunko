import type { About, AboutApp } from "../../api/bindings";
import { errorMessage, ipc } from "../../api/ipc";
import { showToast } from "../../components/toast";
import { t } from "../../i18n";
import { StateFlow } from "../../utils/state-flow";
import { connectionHint, type ConnectionHint } from "../../utils/connection-hint";

export class AboutViewModel {
  readonly app = new StateFlow<AboutApp | null>(null);
  readonly aboutHolder = new StateFlow<About | ConnectionHint | null>(null);
  private checking = false;
  private disposed = false;

  constructor() {
    void this.getApp();
    void this.getAbout();
  }

  private async getApp(): Promise<void> {
    const app = await ipc.aboutApp();
    if (!this.disposed) this.app.value = app;
  }

  retryAbout(): void {
    const about = this.aboutHolder.value;
    if (about === null || !("detail" in about)) return;
    this.aboutHolder.value = null;
    void this.getAbout();
  }

  private async getAbout(): Promise<void> {
    try {
      const about = await ipc.checkConnection();
      if (!this.disposed) this.aboutHolder.value = about;
    } catch (err) {
      if (!this.disposed) this.aboutHolder.value = connectionHint(err);
    }
  }

  async checkForUpdates(): Promise<void> {
    if (this.checking) return;
    this.checking = true;
    showToast({ title: t("Searching for updates…"), detail: null, ok: true });
    try {
      const update = await ipc.checkForUpdates();
      if (update.type === "UpdateFound") void ipc.openUrl(update.release.release_link);
      else showToast({ title: t("No new updates available"), detail: null, ok: true });
    } catch (err) {
      showToast({ title: t("Couldn't check for updates"), detail: errorMessage(err), ok: false });
    } finally {
      this.checking = false;
    }
  }

  async copyDebugInfo(): Promise<void> {
    const app = this.app.value;
    if (!app) return;
    try {
      await navigator.clipboard.writeText(app.debug_info);
      showToast({ title: t("Copied to the clipboard"), detail: null, ok: true });
    } catch (err) {
      showToast({ title: t("Couldn't copy"), detail: errorMessage(err), ok: false });
    }
  }

  openReleasePage(): void {
    const app = this.app.value;
    if (app) void ipc.openUrl(app.release_url);
  }

  openRepository(): void {
    const app = this.app.value;
    if (app) void ipc.openUrl(app.github_url);
  }

  dispose(): void {
    this.disposed = true;
  }
}
