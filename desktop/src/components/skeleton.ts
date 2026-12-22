import { el } from "../utils/dom";

export function skeletonGrid(count = 18): DocumentFragment {
  const frag = document.createDocumentFragment();
  for (let i = 0; i < count; i++) {
    frag.appendChild(el("div", { class: "manga-card skeleton", "aria-hidden": "true" }, el("div", { class: "cover shimmer" })));
  }
  return frag;
}

export function skeletonLines(count: number): HTMLElement {
  return el("div", { class: "skeleton-lines skeleton", "aria-busy": "true" }, ...Array.from({ length: count }, () => el("span", { class: "shimmer line full" })));
}
