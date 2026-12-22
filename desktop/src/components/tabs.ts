import { el } from "../utils/dom";

export function tabButton(label: string, active: boolean, onClick: () => void, count?: number | null): HTMLButtonElement {
  return el(
    "button",
    { class: `tab${active ? " active" : ""}`, role: "tab", "aria-selected": String(active), onClick },
    count === undefined ? label : el("span", {}, label),
    count != null ? el("span", { class: "tab-count" }, String(count)) : null,
  );
}

export function drawTabRow(row: HTMLElement, labels: readonly string[], active: number, onSelect: (index: number) => void): void {
  row.replaceChildren(...labels.map((label, i) => tabButton(label, i === active, () => onSelect(i))));
}
