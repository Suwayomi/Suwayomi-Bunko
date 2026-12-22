import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";

export function sourceMissingLabel(text: string): HTMLElement {
  return el("div", { class: "source-missing-label" }, icon("warning"), el("span", {}, text));
}
