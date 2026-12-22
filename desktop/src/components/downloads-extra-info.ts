import type { DownloadServiceState } from "../api/bindings";
import { ipc } from "../api/ipc";
import { t, tn } from "../i18n";
import { downloadService } from "../state/download-service";
import { serviceStatusLine } from "./service-status-line";

function text(state: DownloadServiceState): string | null {
  if (state.status === "STARTING") return t("Loading…");
  if (state.status === "STOPPED" || state.download_queue.length === 0) return null;
  const n = state.download_queue.length;
  return state.downloader_status === "STOPPED" ? tn("Paused  •  {n} remaining", "Paused  •  {n} remaining", n) : tn("{n} remaining", "{n} remaining", n);
}

export function downloadsExtraInfo(host: HTMLElement): HTMLElement {
  return serviceStatusLine(host, downloadService, { class: "more-extra", text, reconnect: () => void ipc.restartDownloader() });
}
