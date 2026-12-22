import type { DisplayMode, Manga } from "../../../../api/bindings";
import { t } from "../../../../i18n";
import { el } from "../../../../utils/dom";
import { icon } from "../../../../utils/icons";
import { mangaCoverUrl, coverImage } from "../../../../utils/images";

interface SourceMangaHandlers {
  onClick: (manga: Manga) => void;
  onLongClick: (manga: Manga) => void;
}

export function sourceMangaVersion(m: Manga, mode: DisplayMode): string {
  return [m.title, m.thumbnail_url, m.thumbnail_url_last_fetched, m.in_library, mode].join("|");
}

function cover(m: Manga): HTMLElement {
  const img = coverImage(mangaCoverUrl(m));
  return el("div", { class: "cover" }, img);
}

function inLibraryBadge(m: Manga): HTMLElement | null {
  if (!m.in_library) return null;
  return el("span", { class: "badges" }, el("span", { class: "badge in-library" }, icon("favoriteFilled"), t("In library")));
}

export function sourceMangaCard(m: Manga, mode: DisplayMode, handlers: SourceMangaHandlers): HTMLElement {
  const title = el("span", { class: "card-title", title: m.title }, m.title);
  const props = {
    role: "listitem",
    title: m.title,
    onClick: () => handlers.onClick(m),
    onContextmenu: (ev: MouseEvent) => {
      ev.preventDefault();
      handlers.onLongClick(m);
    },
  };
  if (mode === "List") {
    return el(
      "button",
      { ...props, class: `manga-row${m.in_library ? " in-library" : ""}` },
      cover(m),
      el("span", { class: "row-text" }, title, m.author ? el("span", { class: "row-sub" }, m.author) : null),
      inLibraryBadge(m),
    );
  }
  return el(
    "button",
    { ...props, class: `manga-card ${mode}${m.in_library ? " in-library" : ""}` },
    cover(m),
    inLibraryBadge(m),
    mode === "CoverOnlyGrid" ? null : title,
  );
}
