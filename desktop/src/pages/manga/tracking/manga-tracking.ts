import type { TrackRecord, TrackSearch, TrackUpdate, Tracker } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { isTrackerSessionExpired } from "../../../utils/connection-hint";
import { StateFlow } from "../../../utils/state-flow";

export interface TrackerItem {
  tracker: Tracker;
  record: TrackRecord | null;
}

export type TrackingState = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; items: TrackerItem[] };

type SearchResults = { kind: "searching" } | { kind: "failed"; error: unknown } | { kind: "loaded"; results: TrackSearch[] };

export interface TrackSearchUi {
  tracker: Tracker;
  query: string;
  results: SearchResults;
}

export class MangaTracking {
  readonly state = new StateFlow<TrackingState>({ kind: "loading" });
  readonly search = new StateFlow<TrackSearchUi | null>(null);
  private searchRun = 0;

  private readonly mangaId: number;
  private readonly onError: (err: unknown) => void;
  constructor(
    mangaId: number,
    onError: (err: unknown) => void,
  ) {
    this.mangaId = mangaId;
    this.onError = onError;
  }

  get activeCount(): number {
    const state = this.state.value;
    return state.kind === "loaded" ? state.items.filter((it) => it.record !== null).length : 0;
  }

  async load(): Promise<void> {
    if (this.state.value.kind !== "loaded") this.state.value = { kind: "loading" };
    try {
      const trackers = (await ipc.getTrackers()).filter((it) => it.is_logged_in);
      const records = await ipc.getTrackRecords(this.mangaId);
      this.state.value = { kind: "loaded", items: trackers.map((tracker) => ({ tracker, record: records.find((r) => r.tracker_id === tracker.id) ?? null })) };
    } catch (error) {
      this.state.value = { kind: "failed", error };
    }
  }

  update(record: TrackRecord, update: TrackUpdate): void {
    const optimistic: TrackRecord = {
      ...record,
      status: update.status ?? record.status,
      display_score: update.score ?? record.display_score,
      last_chapter_read: update.last_chapter_read ?? record.last_chapter_read,
    };
    this.setRecord(record.tracker_id, optimistic);
    ipc.updateTrack(record.id, record.tracker_id, update).then(
      (stored) => this.setRecord(record.tracker_id, stored ?? optimistic),
      (err) => {
        this.setRecord(record.tracker_id, record);
        this.fail(err);
      },
    );
  }

  unbind(record: TrackRecord, deleteRemote: boolean): void {
    this.setRecord(record.tracker_id, null);
    ipc.unbindTrack(record.id, deleteRemote).catch((err) => {
      this.setRecord(record.tracker_id, record);
      this.onError(err);
    });
  }

  openSearch(tracker: Tracker, query: string): void {
    this.search.value = { tracker, query, results: { kind: "searching" } };
    this.searchFor(query);
  }

  searchFor(query: string): void {
    const current = this.search.value;
    if (!current || query.trim() === "") return;
    this.search.value = { ...current, query, results: { kind: "searching" } };
    const run = ++this.searchRun;
    ipc.searchTracker(current.tracker.id, query).then(
      (results) => run === this.searchRun && this.setResults({ kind: "loaded", results }),
      (error) => {
        if (run === this.searchRun) this.setResults({ kind: "failed", error });
        if (isTrackerSessionExpired(error)) void this.load();
      },
    );
  }

  closeSearch(): void {
    this.searchRun++;
    this.search.value = null;
  }

  bind(result: TrackSearch): void {
    const tracker = this.search.value?.tracker;
    if (!tracker) return;
    this.closeSearch();
    ipc.bindTrack(this.mangaId, tracker.id, result.remote_id).then(
      (record) => this.setRecord(tracker.id, record),
      (err) => this.fail(err),
    );
  }

  private fail(err: unknown): void {
    this.onError(err);
    if (isTrackerSessionExpired(err)) void this.load();
  }

  private setResults(results: SearchResults): void {
    const current = this.search.value;
    if (current) this.search.value = { ...current, results };
  }

  private setRecord(trackerId: number, record: TrackRecord | null): void {
    const state = this.state.value;
    if (state.kind !== "loaded") return;
    this.state.value = { kind: "loaded", items: state.items.map((it) => (it.tracker.id === trackerId ? { ...it, record } : it)) };
  }
}
