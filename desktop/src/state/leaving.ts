const flushes = new Set<() => void>();

export function onLeaving(flush: () => void): () => void {
  flushes.add(flush);
  return () => flushes.delete(flush);
}

export function leaving(): void {
  for (const flush of flushes) flush();
}
