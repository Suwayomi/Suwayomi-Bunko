import { el } from "../../../utils/dom";

export function mangaScreenSkeleton(): HTMLElement {
  return el(
    "div",
    { class: "manga-skeleton skeleton", "aria-busy": "true" },
    el(
      "div",
      { class: "manga-info" },
      el("div", { class: "cover shimmer" }),
      el("div", { class: "manga-details" }, el("div", { class: "line shimmer wide" }), el("div", { class: "line shimmer" }), el("div", { class: "line shimmer short" })),
    ),
    el("div", { class: "shimmer block" }),
    chapterListSkeleton(),
  );
}

export function chapterListSkeleton(): HTMLElement {
  return el(
    "div",
    { class: "chapter-skeleton skeleton", "aria-busy": "true" },
    ...Array.from({ length: 6 }, () => el("div", { class: "chapter-item" }, el("div", { class: "line shimmer wide" }), el("div", { class: "line shimmer short" }))),
  );
}
