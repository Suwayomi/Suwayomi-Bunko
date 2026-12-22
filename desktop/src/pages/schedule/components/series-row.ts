import type { Manga } from "../../../api/bindings";
import { isActivation } from "../../../state/key-bindings";
import { el } from "../../../utils/dom";
import { mangaCoverUrl, coverImage } from "../../../utils/images";

export type Tone = "primary" | "tertiary" | "muted";

export interface SeriesRowView {
  manga: Manga;
  headline: string;
  tone: Tone;
  detail: string | null;
}

export function seriesRowVersion(view: SeriesRowView): string {
  const { manga } = view;
  return [manga.title, manga.thumbnail_url, manga.thumbnail_url_last_fetched, view.headline, view.tone, view.detail].join("|");
}

export function seriesRow(view: SeriesRowView, onClick: () => void): HTMLElement {
  const { manga } = view;
  const src = mangaCoverUrl(manga);
  const img = src ? coverImage(src) : null;
  return el(
    "div",
    {
      class: "history-row schedule-row",
      role: "listitem",
      tabIndex: 0,
      onClick,
      onKeydown: (ev: KeyboardEvent) => {
        if (!isActivation(ev)) return;
        ev.preventDefault();
        onClick();
      },
    },
    el("span", { class: "cover" }, img),
    el(
      "span",
      { class: "history-text" },
      el("span", { class: "history-title", title: manga.title }, manga.title),
      el("span", { class: `schedule-headline ${view.tone}` }, view.headline),
      view.detail ? el("span", { class: "schedule-detail" }, view.detail) : null,
    ),
  );
}
