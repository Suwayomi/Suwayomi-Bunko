import type { TrackSearch } from "../../../api/bindings";
import { emptyState } from "../../../components/empty-state";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { externalImageUrl, coverImage } from "../../../utils/images";
import type { MangaTracking, TrackSearchUi } from "./manga-tracking";
import { connectionErrorState } from "../../../components/connection-error";

function detail(label: string, value: string): HTMLElement | null {
  if (value.trim() === "") return null;
  return el("span", { class: "track-result-detail" }, el("strong", {}, label), `: ${value}`);
}

function resultCover(coverUrl: string): HTMLElement {
  const box = el("span", { class: "track-result-cover" });
  const src = externalImageUrl(coverUrl);
  const missing = () => box.replaceChildren(icon("imageNotSupported"));
  if (!src) {
    missing();
    return box;
  }
  box.append(coverImage(src, { onError: missing }));
  return box;
}

function resultItem(result: TrackSearch, selected: boolean, onSelect: () => void, onBind: () => void): HTMLElement {
  return el(
    "button",
    { class: `track-result${selected ? " selected" : ""}`, type: "button", "aria-pressed": String(selected), onClick: () => (selected ? onBind() : onSelect()), onDblclick: onBind },
    resultCover(result.cover_url),
    el(
      "span",
      { class: "track-result-text" },
      el("span", { class: "track-result-title" }, result.title),
      detail(t("Type"), result.publishing_type),
      detail(t("Status"), result.publishing_status),
      detail(t("Started"), result.start_date),
      detail(t("Chapters"), result.total_chapters > 0 ? String(result.total_chapters) : ""),
      result.summary.trim() ? el("span", { class: "track-result-summary" }, result.summary) : null,
    ),
  );
}

export function trackSearchContent(tracking: MangaTracking, search: TrackSearchUi, selected: TrackSearch | null, onSelect: (result: TrackSearch | null) => void): HTMLElement {
  const field = el("input", {
    class: "input",
    type: "search",
    value: search.query,
    placeholder: t("Search {name}", { name: search.tracker.name }),
    "aria-label": t("Search {name}", { name: search.tracker.name }),
    spellcheck: false,
  }) as HTMLInputElement;
  field.addEventListener("keydown", (ev) => {
    if (ev.key !== "Enter") return;
    ev.preventDefault();
    tracking.searchFor(field.value);
  });
  const head = el(
    "div",
    { class: "track-search-head" },
    el("button", { class: "icon-btn", type: "button", title: t("Back"), "aria-label": t("Back"), onClick: () => tracking.closeSearch() }, icon("back")),
    field,
  );
  let body: HTMLElement;
  const results = search.results;
  if (results.kind === "searching") {
    body = el("div", { class: "track-results skeleton", "aria-hidden": "true" }, ...Array.from({ length: 4 }, () => el("div", { class: "track-result shimmer" })));
  } else if (results.kind === "failed") {
    body = connectionErrorState(results.error, () => tracking.searchFor(field.value));
  } else if (results.results.length === 0) {
    body = emptyState({ message: t("No results"), icon: "searchOff" });
  } else {
    body = el(
      "div",
      { class: "track-results" },
      ...results.results.map((result) =>
        resultItem(result, selected?.remote_id === result.remote_id, () => onSelect(result), () => tracking.bind(result)),
      ),
    );
  }
  const select = selected ? el("button", { class: "btn btn-filled track-select", type: "button", onClick: () => tracking.bind(selected) }, t("Track")) : null;
  const root = el("div", { class: "track-search" }, head, body, select);
  queueMicrotask(() => {
    if (results.kind !== "loaded" || !selected) field.focus();
  });
  return root;
}
