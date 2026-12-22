import type { LibraryUpdateState } from "../api/bindings";
import { events, on } from "../api/ipc";
import { StateFlow } from "../utils/state-flow";

export const libraryUpdates = new StateFlow<LibraryUpdateState>({
  status: "STARTING",
  jobs_info: { finished_jobs: 0, is_running: false, skipped_categories_count: 0, skipped_mangas_count: 0, total_jobs: 0 },
});

let heard = false;

export function listenLibraryUpdates(): Promise<unknown> {
  return on(events.libraryUpdateState, (state) => {
    heard = true;
    libraryUpdates.value = state;
  });
}

export function startLibraryUpdates(snapshot: LibraryUpdateState): void {
  if (!heard) libraryUpdates.value = snapshot;
}
