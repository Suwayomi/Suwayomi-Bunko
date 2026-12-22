import { el } from "../utils/dom";
import { icon, type IconName } from "../utils/icons";

export function filterChip(label: string, selected: boolean, onClick: () => void, leading?: IconName | null): HTMLButtonElement {
  return el("button", { class: `chip filter-chip${selected ? " selected" : ""}`, type: "button", "aria-pressed": String(selected), onClick }, leading ? icon(leading) : null, label);
}
