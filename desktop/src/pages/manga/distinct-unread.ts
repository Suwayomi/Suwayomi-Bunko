import type { Chapter } from "../../api/bindings";

const knownNumber = (c: Chapter): number | null => (c.chapter_number != null && c.chapter_number >= 0 ? c.chapter_number : null);

export function distinctUnread(chapters: Chapter[]): Chapter[] {
  const readNumbers = new Set(chapters.filter((c) => c.read).map(knownNumber).filter((n): n is number => n !== null));
  let latest: Chapter | null = null;
  for (const c of chapters) {
    if (!c.read && c.last_page_read <= 0) continue;
    const at = c.last_read_at ?? 0;
    const best = latest?.last_read_at ?? 0;
    if (latest === null || at > best || (at === best && c.index > latest.index)) latest = c;
  }
  const preferredGroup = latest?.scanlator ?? null;
  const groups = new Map<string, Chapter[]>();
  const unread = chapters.filter((c) => {
    const n = knownNumber(c);
    return !c.read && (n === null || !readNumbers.has(n));
  });
  for (const c of [...unread].sort((a, b) => a.index - b.index)) {
    const n = knownNumber(c);
    const key = n === null ? `id:${c.id}` : `n:${n}`;
    const group = groups.get(key);
    if (group) group.push(c);
    else groups.set(key, [c]);
  }
  return [...groups.values()].map((group) => group.find((c) => (c.scanlator ?? null) === preferredGroup) ?? group[0]);
}
