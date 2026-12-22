import type { LibraryChanged } from "../api/bindings";
import { events, on } from "../api/ipc";
import { whileConnected } from "../utils/lifecycle";

type Handler = (change: LibraryChanged) => void;

const handlers = new Set<Handler>();

const LOG_SIZE = 200;
let seq = 0;
const log: Array<{ seq: number; change: LibraryChanged }> = [];

export function startServerListeners(): Promise<() => void> {
  return on(events.libraryChanged, (change) => {
    log.push({ seq: ++seq, change });
    if (log.length > LOG_SIZE) log.shift();
    for (const handler of handlers) handler(change);
  });
}

export function changeSeq(): number {
  return seq;
}

export function mangaChangedSince(since: number): number[] | "all" {
  if (since >= seq) return [];
  if (log.length === 0 || log[0].seq > since + 1) return "all";
  const ids = new Set<number>();
  for (const { seq: n, change } of log) {
    if (n <= since) continue;
    if (change.scope === "all") return "all";
    if (change.scope === "manga") for (const id of change.ids) ids.add(id);
  }
  return [...ids];
}

export function onMangaChanged(owner: Node, handler: (ids: number[] | "all") => void): void {
  listen(owner, (change) => {
    if (change.scope === "all") handler("all");
    else if (change.scope === "manga") handler(change.ids);
  });
}

export function onLibraryChanged(owner: Node, handler: Handler): void {
  listen(owner, handler);
}

function listen(owner: Node, handler: Handler): void {
  handlers.add(handler);
  whileConnected(owner, () => handlers.delete(handler));
}

export function combineMangaUpdates(owner: Node, predate: (ids: number[]) => boolean, reload: () => void): void {
  listen(owner, (change) => {
    if (change.scope === "all" || (change.scope === "manga" && predate(change.ids))) reload();
  });
}

const sourcesHandlers = new Set<() => void>();

export function updateSources(): void {
  for (const handler of [...sourcesHandlers]) handler();
}

export function combineSources(owner: Node, reload: () => void): void {
  sourcesHandlers.add(reload);
  whileConnected(owner, () => sourcesHandlers.delete(reload));
}
