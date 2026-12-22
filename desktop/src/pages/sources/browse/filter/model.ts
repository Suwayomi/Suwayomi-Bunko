import type { SourceFilter, TriStateValue } from "../../../../api/bindings";

function activeCount(filter: SourceFilter): number {
  switch (filter.type) {
    case "Group":
      return filter.value.reduce((sum, child) => sum + activeCount(child), 0);
    case "Header":
    case "Separator":
      return 0;
    case "Sort":
      return sameSort(filter.value, filter.default) ? 0 : 1;
    default:
      return filter.value !== filter.default ? 1 : 0;
  }
}

export function activeCountOf(filters: readonly SourceFilter[]): number {
  return filters.reduce((sum, f) => sum + activeCount(f), 0);
}

function sameSort(a: Extract<SourceFilter, { type: "Sort" }>["value"], b: Extract<SourceFilter, { type: "Sort" }>["value"]): boolean {
  if (a === null || b === null) return a === b;
  return a.index === b.index && a.ascending === b.ascending;
}

export function nextTriState(value: TriStateValue): TriStateValue {
  return value === "IGNORE" ? "INCLUDE" : value === "INCLUDE" ? "EXCLUDE" : "IGNORE";
}

function isChip(filter: SourceFilter): boolean {
  return filter.type === "Checkbox" || filter.type === "TriState";
}

export function segments(filters: readonly SourceFilter[]): SourceFilter[][] {
  const out: SourceFilter[][] = [];
  for (const filter of filters) {
    const last = out[out.length - 1];
    if (isChip(filter) && last && isChip(last[0])) last.push(filter);
    else out.push([filter]);
  }
  return out;
}
