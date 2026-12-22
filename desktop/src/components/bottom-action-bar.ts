import { el } from "../utils/dom";
import { icon, type IconName } from "../utils/icons";

export function bottomAction(name: IconName, label: string, onClick: () => void): HTMLElement {
  return el("button", { class: "bottom-action", title: label, "aria-label": label, onClick }, icon(name), el("span", {}, label));
}
