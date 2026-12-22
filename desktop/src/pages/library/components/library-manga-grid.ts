import { type AppSettings, LOCAL_SOURCE_ID, type Manga } from "../../../api/bindings";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { mangaCoverUrl, coverImage } from "../../../utils/images";
import { store } from "../../../state/store";

export function mangaVersion(m: Manga, s: AppSettings): string {
  return [
    m.title,
    m.thumbnail_url,
    m.thumbnail_url_last_fetched,
    s.unread_badge ? m.unread_count : "",
    s.download_badge ? m.download_count : "",
    s.language_badge ? m.source?.lang : "",
    s.local_badge,
    s.display_mode,
  ].join("|");
}

function cover(m: Manga): HTMLElement {
  const img = coverImage(mangaCoverUrl(m));
  return el("div", { class: "cover" }, img);
}

function endBadge(m: Manga, s: AppSettings): HTMLElement | null {
  if (s.local_badge && m.source_id === LOCAL_SOURCE_ID) return el("span", { class: "badge lang" }, t("Local"));
  return s.language_badge && m.source?.lang ? el("span", { class: "badge lang" }, m.source.lang.toUpperCase()) : null;
}

function badges(m: Manga, s: AppSettings): HTMLElement | null {
  const parts = [
    s.unread_badge && (m.unread_count ?? 0) > 0 ? el("span", { class: "badge unread", title: t("Unread") }, String(m.unread_count)) : null,
    s.download_badge && (m.download_count ?? 0) > 0 ? el("span", { class: "badge downloaded", title: t("Downloaded") }, String(m.download_count)) : null,
    endBadge(m, s),
  ].filter(Boolean);
  return parts.length ? el("span", { class: "badges" }, ...parts) : null;
}

export function syncCardSelected(card: Element, selected: boolean): void {
  if (card.classList.contains("selected") === selected) return;
  card.classList.toggle("selected", selected);
  if (selected) card.setAttribute("aria-selected", "true");
  else card.removeAttribute("aria-selected");
}

export function openManga(m: Manga): void {
  store.navigate("manga", { mangaId: String(m.id) });
}

export interface MangaCardHandlers {
  onClick: (m: Manga, ev: MouseEvent) => void;
  onContextMenu: (m: Manga, ev: MouseEvent) => void;
}

const OPEN: MangaCardHandlers = { onClick: (m) => openManga(m), onContextMenu: () => {} };

export function mangaCard(m: Manga, s: AppSettings, selected = false, handlers: MangaCardHandlers = OPEN): HTMLElement {
  const mode = s.display_mode;
  const title = el("span", { class: "card-title", title: m.title }, m.title);
  const events = {
    "aria-selected": selected ? "true" : null,
    onClick: (ev: MouseEvent) => handlers.onClick(m, ev),
    onContextmenu: (ev: MouseEvent) => handlers.onContextMenu(m, ev),
  };
  if (mode === "List") {
    return el(
      "button",
      { class: `manga-row${selected ? " selected" : ""}`, role: "listitem", ...events },
      cover(m),
      el("span", { class: "row-text" }, title, m.source ? el("span", { class: "row-sub" }, m.source.display_name) : null),
      badges(m, s),
    );
  }
  return el(
    "button",
    { class: `manga-card ${mode}${selected ? " selected" : ""}`, role: "listitem", title: m.title, ...events },
    cover(m),
    badges(m, s),
    mode === "CoverOnlyGrid" ? null : title,
  );
}
