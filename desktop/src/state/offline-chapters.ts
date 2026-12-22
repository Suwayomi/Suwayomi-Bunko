import type { Chapter, OfflineChapterState, OfflineState, OfflineStates, OfflineStatesChanged } from "../api/bindings";
import { events, ipc, on } from "../api/ipc";
import { showToast } from "../components/toast";
import { connectionMessage } from "../utils/connection-hint";
import { StateFlow } from "../utils/state-flow";

export interface OfflineEntry {
  mangaId: number;
  state: OfflineState;
}

export const offlineStates = new StateFlow<ReadonlyMap<number, OfflineEntry>>(new Map());

let revision = 0;

function entries(chapters: OfflineChapterState[]): Array<[number, OfflineEntry]> {
  return chapters.map((c) => [c.chapter_id, { mangaId: c.manga_id, state: c.state }]);
}

function applied(states: ReadonlyMap<number, OfflineEntry>, change: OfflineStatesChanged): Map<number, OfflineEntry> {
  const next = change.cleared ? new Map<number, OfflineEntry>() : new Map(states);
  for (const id of change.removed) next.delete(id);
  for (const [id, entry] of entries(change.changed)) next.set(id, entry);
  return next;
}

let early: OfflineStatesChanged[] | null = [];

export function listenOfflineChapters(): Promise<unknown> {
  return Promise.all([
    on(events.offlineStatesChanged, (change) => {
      if (early) early.push(change);
      else if (change.revision > revision) {
        revision = change.revision;
        offlineStates.value = applied(offlineStates.value, change);
      }
    }),
    on(events.offlineFailure, ({ connection }) => showToast({ title: connectionMessage(connection), detail: null, ok: false })),
  ]);
}

export function startOfflineChapters(snapshot: OfflineStates): void {
  let states = new Map(entries(snapshot.chapters));
  revision = snapshot.revision;
  for (const change of early ?? []) {
    if (change.revision <= revision) continue;
    revision = change.revision;
    states = applied(states, change);
  }
  early = null;
  offlineStates.value = states;
}

export function savedKey(states: ReadonlyMap<number, OfflineEntry>): string {
  const ids: number[] = [];
  for (const [id, entry] of states) if (entry.state.kind === "Downloaded") ids.push(id);
  return ids.join(",");
}

export async function saveOffline(mangaId: number, chapters: Chapter[]): Promise<void> {
  await ipc.saveOffline(mangaId, chapters);
}

export function removeOffline(chapters: { manga_id: number; id: number }[]): Promise<void> {
  return ipc.removeOffline(chapters.map((c) => ({ manga_id: c.manga_id, chapter_id: c.id })));
}
