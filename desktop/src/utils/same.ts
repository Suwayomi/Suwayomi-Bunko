export function sameValues<T extends object>(a: T | null, b: T | null, ignore: ReadonlyArray<keyof T> = []): boolean {
  if (a === b) return true;
  if (a === null || b === null || Array.isArray(a) !== Array.isArray(b)) return false;
  const left = a as Record<PropertyKey, unknown>;
  const right = b as Record<PropertyKey, unknown>;
  const compared = (key: string) => !ignore.includes(key as keyof T);
  const keys = Object.keys(left).filter(compared);
  return keys.length === Object.keys(right).filter(compared).length && keys.every((key) => key in right && Object.is(left[key], right[key]));
}

export function keepEqual<T>(prev: T, next: T): T {
  if (Object.is(prev, next)) return prev;
  if (typeof prev !== "object" || typeof next !== "object" || prev === null || next === null || Array.isArray(prev) !== Array.isArray(next)) return next;
  const before = prev as Record<string, unknown>;
  const after = next as Record<string, unknown>;
  const kept: Record<string, unknown> = Array.isArray(next) ? ([] as unknown as Record<string, unknown>) : {};
  const keys = Object.keys(after);
  let same = keys.length === Object.keys(before).length;
  for (const key of keys) {
    const value = keepEqual(before[key], after[key]);
    kept[key] = value;
    if (!(key in before) || !Object.is(value, before[key])) same = false;
  }
  return same ? prev : (kept as T);
}
