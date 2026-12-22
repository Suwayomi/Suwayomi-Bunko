import { DAY_MS, type Manga, type MangaStatus, QUIET_AFTER_MS } from "../api/bindings";

const FINISHED: MangaStatus[] = ["COMPLETED", "PUBLISHING_FINISHED", "CANCELLED", "ON_HIATUS"];

export function isFinished(status: MangaStatus): boolean {
  return FINISHED.includes(status);
}

export function quietDays(manga: Manga, latestUpload: number | null, now: number): number | null {
  if (isFinished(manga.status) || latestUpload == null || latestUpload <= 0) return null;
  const quiet = now - latestUpload;
  return quiet >= QUIET_AFTER_MS ? Math.floor(quiet / DAY_MS) : null;
}
