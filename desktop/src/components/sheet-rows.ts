import type { FilterState } from "../api/bindings";
import { el } from "../utils/dom";
import { icon } from "../utils/icons";

const NEXT: Record<FilterState, FilterState> = { IGNORED: "INCLUDED", INCLUDED: "EXCLUDED", EXCLUDED: "IGNORED" };

export function triStateRow(label: string, state: FilterState, onChange: (next: FilterState) => void): HTMLButtonElement {
  return el(
    "button",
    {
      class: `sheet-row tristate ${state}`,
      role: "checkbox",
      "aria-checked": state === "INCLUDED" ? "true" : state === "EXCLUDED" ? "mixed" : "false",
      onClick: () => onChange(NEXT[state]),
    },
    icon(state === "INCLUDED" ? "checkBox" : state === "EXCLUDED" ? "disabledByDefault" : "checkBoxBlank", "tristate-icon"),
    el("span", {}, label),
  );
}

export function sortRow(label: string, picked: boolean, ascending: boolean, onClick: () => void): HTMLButtonElement {
  return el(
    "button",
    { class: `sheet-row${picked ? " selected" : ""}`, onClick },
    el("span", { class: "sort-arrow" }, picked ? icon(ascending ? "arrowUpward" : "arrowDownward") : null),
    el("span", {}, label),
  );
}

export function radioRow(label: string, checked: boolean, onClick: () => void): HTMLButtonElement {
  return el(
    "button",
    { class: `sheet-row${checked ? " selected" : ""}`, type: "button", role: "radio", "aria-checked": String(checked), onClick },
    el("span", { class: `radio-dot${checked ? " on" : ""}` }),
    el("span", {}, label),
  );
}

export function checkRow(label: string, checked: boolean, onChange: (checked: boolean) => void): HTMLLabelElement {
  return el(
    "label",
    { class: "sheet-row" },
    el("input", { type: "checkbox", class: "checkbox", checked, onChange: (ev: Event) => onChange((ev.target as HTMLInputElement).checked) }),
    el("span", {}, label),
  );
}
