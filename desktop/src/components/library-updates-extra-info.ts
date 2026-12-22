import type { LibraryUpdateState } from "../api/bindings";
import { ipc } from "../api/ipc";
import { t } from "../i18n";
import { libraryUpdates } from "../state/library-updates";
import { serviceStatusLine } from "./service-status-line";

function text(state: LibraryUpdateState): string | null {
  if (state.status === "STARTING") return t("Loading…");
  if (state.status === "RUNNING" && state.jobs_info.is_running) {
    return t("Updating library… ({finished}/{total})", { finished: state.jobs_info.finished_jobs, total: state.jobs_info.total_jobs });
  }
  return null;
}

export function libraryUpdatesExtraInfo(host: HTMLElement): HTMLElement {
  return serviceStatusLine(host, libraryUpdates, { class: "toolbar-subtitle library-updates-info", text, reconnect: () => void ipc.restartLibraryUpdates() });
}
