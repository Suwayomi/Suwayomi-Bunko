import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { localDateOf, relativeDate } from "../../../utils/relative-date";
import type { ChapterSummary } from "../migration-view-model";

const NO_VALUE = "–";

function cell(summary: ChapterSummary, worse: boolean, value: (s: Extract<ChapterSummary, { kind: "loaded" }>) => string | null): HTMLElement {
  if (summary.kind === "loading") return el("span", { class: "compare-cell" }, el("span", { class: "shimmer line" }));
  if (summary.kind === "failed") return el("span", { class: "compare-cell" }, NO_VALUE);
  return el("span", { class: `compare-cell${worse ? " worse" : ""}` }, value(summary) ?? NO_VALUE);
}

function row(label: string, ...cells: HTMLElement[]): HTMLElement {
  return el("div", { class: "compare-row" }, el("span", { class: "compare-label" }, label), ...cells);
}

export function migrationComparison(fromSource: string, toSource: string, from: ChapterSummary, to: ChapterSummary, onPreview: () => void): HTMLElement {
  const current = from.kind === "loaded" ? from : null;
  const target = to.kind === "loaded" ? to : null;
  const fewer = current != null && target != null && target.count < current.count;
  const behind = current?.latestNumber != null && target?.latestNumber != null && target.latestNumber < current.latestNumber;
  const upload = (s: Extract<ChapterSummary, { kind: "loaded" }>) => (s.latestUpload ? relativeDate(localDateOf(s.latestUpload)) : null);
  const note = to.kind === "failed" ? t("Couldn't load the target's chapters") : behind ? t("The target is behind the current entry") : fewer ? t("The target has fewer chapters") : "";
  const header = (label: string, source: string) =>
    el("span", { class: "compare-cell compare-header" }, el("span", { class: "compare-kicker" }, label), el("span", { class: "compare-source" }, source));
  return el(
    "div",
    { class: "migration-comparison" },
    el(
      "div",
      { class: "compare-grid" },
      row("", header(t("Current"), fromSource), header(t("Target"), toSource)),
      row(t("Chapters"), cell(from, false, (s) => String(s.count)), cell(to, fewer, (s) => String(s.count))),
      row(t("Latest chapter"), cell(from, false, (s) => (s.latestNumber == null ? null : String(s.latestNumber))), cell(to, behind, (s) => (s.latestNumber == null ? null : String(s.latestNumber)))),
      row(t("Last upload"), cell(from, false, upload), cell(to, false, upload)),
    ),
    el(
      "div",
      { class: "compare-footer" },
      el("span", { class: "compare-note" }, note),
      el("button", { class: "btn btn-text", onClick: onPreview }, icon("eye"), t("View entry")),
    ),
  );
}
