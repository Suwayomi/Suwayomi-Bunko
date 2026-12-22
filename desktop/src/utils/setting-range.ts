export type WholeRange = readonly [number, number];

export function wholeIn(text: string, [least, most]: WholeRange): number | null {
  const trimmed = text.trim();
  if (!/^[+-]?\d+$/.test(trimmed)) return null;
  const value = Number(trimmed);
  return value >= least && value <= most ? value : null;
}

export function hoursFrom(text: string, least: number): number | null {
  const trimmed = text.trim();
  if (trimmed === "") return null;
  const value = Number(trimmed);
  return value === 0 || (Number.isFinite(value) && value >= least) ? value : null;
}
