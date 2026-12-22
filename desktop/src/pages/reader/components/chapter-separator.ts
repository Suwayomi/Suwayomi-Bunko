import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import type { ReaderChapter } from "../model/reader-chapter";
import type { ReaderPageSeparator } from "../model/reader-item";
import type { Held } from "./reader-image";

export function chapterSeparator(item: ReaderPageSeparator, requestPreloadChapter: (chapter: ReaderChapter) => void, held = true): Held {
  const { previousChapter, nextChapter } = item;
  const stops: Array<() => void> = [];
  const draws: Array<(reached: boolean) => void> = [];
  let near = held;
  const preload = (chapter: ReaderChapter) => {
    const spinner = el("div", { class: "ring waiting", role: "progressbar", "aria-label": t("Loading") });
    const draw = (reached: boolean) => {
      const state = chapter.state.value.kind;
      spinner.hidden = !(state === "Loading" || state === "Wait");
      if (near && (state === "Wait" || (reached && state === "Error"))) requestPreloadChapter(chapter);
    };
    stops.push(chapter.state.subscribe(() => draw(false)));
    draws.push(draw);
    draw(true);
    return spinner;
  };
  const lines: Array<Node> = [];
  if (previousChapter === null && nextChapter !== null) {
    lines.push(el("p", {}, t("There is no previous chapter")));
  } else if (previousChapter !== null && nextChapter !== null) {
    lines.push(
      preload(previousChapter),
      el("p", { class: "muted" }, t("Previous:")),
      el("p", { class: "separator-chapter" }, previousChapter.chapter.name),
      el("div", { class: "separator-gap" }),
      el("p", { class: "muted" }, t("Next:")),
      el("p", { class: "separator-chapter" }, nextChapter.chapter.name),
      preload(nextChapter),
    );
  } else if (previousChapter !== null && nextChapter === null) {
    lines.push(el("p", {}, t("There is no next chapter")));
  }
  return {
    element: el("div", { class: "chapter-separator" }, el("div", { class: "separator-text" }, ...lines)),
    hold: (next) => {
      if (next === near) return;
      near = next;
      if (near) draws.forEach((draw) => draw(true));
    },
    dispose: () => stops.forEach((s) => s()),
  };
}
