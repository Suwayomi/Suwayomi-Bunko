import type { DownloadQueueItem, DownloadServiceChanged, DownloadServiceState } from "../api/bindings";
import { events, on } from "../api/ipc";
import { StateFlow } from "../utils/state-flow";

export const downloadService = new StateFlow<DownloadServiceState>({
  revision: 0,
  status: "STARTING",
  downloader_status: "STOPPED",
  download_queue: [],
});

function applied(state: DownloadServiceState, change: DownloadServiceChanged): DownloadServiceState {
  const { revision, status, downloader_status } = change;
  const queue = change.queue;
  if (queue.kind === "Whole") return { revision, status, downloader_status, download_queue: queue.queue };
  if (queue.kind === "Same") return { ...state, revision, status, downloader_status };
  const items = new Map(queue.items.map((item) => [item.chapter.id, item]));
  const download_queue = state.download_queue.map((item) => items.get(item.chapter.id) ?? item);
  return { revision, status, downloader_status, download_queue };
}

let early: DownloadServiceChanged[] | null = [];

export function listenDownloadService(): Promise<unknown> {
  return on(events.downloadServiceChanged, (change) => {
    if (early) early.push(change);
    else if (change.revision > downloadService.value.revision) downloadService.value = applied(downloadService.value, change);
  });
}

export function startDownloadService(snapshot: DownloadServiceState): void {
  let state = snapshot;
  for (const change of early ?? []) if (change.revision > state.revision) state = applied(state, change);
  early = null;
  downloadService.value = state;
}

export function downloadsOf(state: DownloadServiceState, mangaId: number): DownloadQueueItem[] {
  return state.download_queue.filter((d) => d.manga.id === mangaId);
}
