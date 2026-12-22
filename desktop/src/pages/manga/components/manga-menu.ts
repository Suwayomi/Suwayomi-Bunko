import type { Manga, MangaStatus } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { N_, t, tn, uiLocale } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon, type IconName } from "../../../utils/icons";
import { mangaCoverUrl, coverImage } from "../../../utils/images";
import { parseDescription } from "./description";
import { sourceMissingLabel } from "../../migration/components/source-missing-label";

const STATUS: Record<MangaStatus, [string, IconName]> = {
  UNKNOWN: [N_("Unknown"), "ban"],
  ONGOING: [N_("Ongoing"), "schedule"],
  COMPLETED: [N_("Completed"), "doneAll"],
  LICENSED: [N_("Licensed"), "attachMoney"],
  PUBLISHING_FINISHED: [N_("Publishing finished"), "done"],
  CANCELLED: [N_("Cancelled"), "close"],
  ON_HIATUS: [N_("On hiatus"), "pause"],
};

interface MangaItemActions {
  onToggleFavorite: () => void;
  onEditCategories: () => void;
  favoriteBusy: boolean;
  trackedCount: number;
  onOpenTracking: () => void;
  onCoverBitmap: () => void;
}

function infoRow(name: IconName, text: string): HTMLElement {
  return el("div", { class: "info-row" }, icon(name), el("span", {}, text));
}

function cover(manga: Manga, onBitmap: () => void): HTMLElement {
  const img = coverImage(mangaCoverUrl(manga), { eager: true });
  img.addEventListener("load", onBitmap, { once: true });
  return el("div", { class: "cover" }, img);
}

function actionButton(label: string, name: IconName, onClick: () => void, active = false, disabled = false): HTMLElement {
  return el("button", { class: `manga-action${active ? " active" : ""}`, onClick, disabled }, icon(name), el("span", {}, label));
}

function synopsis(manga: Manga): HTMLElement | null {
  const description = manga.description?.trim();
  if (!description && manga.genre.length === 0) return null;
  const chips = manga.genre.length ? el("div", { class: "genres" }, ...manga.genre.map((g) => el("span", { class: "chip" }, g))) : null;
  if (!description) return el("section", { class: "synopsis-wrap" }, el("div", { class: "synopsis collapsed" }, chips));
  const box = el("div", { class: "synopsis collapsed" });
  const text = parseDescription(description, true);
  const toggle = el("button", {
    class: "icon-btn synopsis-toggle",
    title: t("Show more"),
    "aria-label": t("Show more"),
    "aria-expanded": "false",
    onClick: () => flip(),
  }, icon("chevronDown"));
  const flip = () => {
    const collapsed = box.classList.toggle("collapsed");
    text.replaceChildren(...parseDescription(description, collapsed).childNodes);
    toggle.setAttribute("aria-expanded", String(!collapsed));
    toggle.replaceChildren(icon(collapsed ? "chevronDown" : "chevronUp"));
  };
  const row = el("div", {
    class: "synopsis-row",
    onClick: (ev: MouseEvent) => {
      if (ev.target instanceof Element && ev.target.closest("a, button")) return;
      if (!document.getSelection()?.isCollapsed) return;
      flip();
    },
  }, text, toggle);
  box.append(row);
  if (chips) box.append(chips);
  return el("section", { class: "synopsis-wrap" }, box);
}

export function mangaItem(manga: Manga, actions: MangaItemActions): HTMLElement {
  const [statusLabel, statusIcon] = STATUS[manga.status];
  const status = [t(statusLabel), manga.source?.display_name].filter(Boolean).join(" • ");
  const backdrop = el("div", { class: "manga-backdrop" });
  const url = mangaCoverUrl(manga);
  if (url) backdrop.style.backgroundImage = `url("${url}")`;
  const realUrl = manga.real_url;
  return el(
    "section",
    { class: "manga-header" },
    backdrop,
    el(
      "div",
      { class: "manga-info" },
      cover(manga, actions.onCoverBitmap),
      el(
        "div",
        { class: "manga-details" },
        el("h1", { class: "manga-title", title: manga.title }, manga.title),
        manga.author ? infoRow("person", manga.author) : null,
        manga.artist && manga.artist !== manga.author ? infoRow("brush", manga.artist) : null,
        infoRow(statusIcon, status),
        manga.source == null ? sourceMissingLabel(t("Source not installed ({id})", { id: manga.source_id })) : null,
      ),
    ),
    el(
      "div",
      { class: "manga-actions" },
      actionButton(
        manga.in_library ? t("In library") : t("Add to library"),
        manga.in_library ? "favoriteFilled" : "favorite",
        actions.onToggleFavorite,
        manga.in_library,
        actions.favoriteBusy,
      ),
      manga.in_library ? actionButton(t("Categories"), "label", actions.onEditCategories) : null,
      actionButton(
        actions.trackedCount === 0 ? t("Tracking") : tn("{n} tracked", "{n} tracked", actions.trackedCount),
        actions.trackedCount === 0 ? "syncOutline" : "done",
        actions.onOpenTracking,
        actions.trackedCount > 0,
      ),
      realUrl ? actionButton(t("Open in Browser"), "globe", () => void ipc.openUrl(realUrl), true) : null,
    ),
    synopsis(manga),
  );
}

export function chapterHeader(opts: {
  shownCount: number;
  totalCount: number;
  missingCount: number;
  customised: boolean;
  enabled: boolean;
  onOpenSettings: () => void;
}): HTMLElement {
  const count =
    opts.shownCount !== opts.totalCount
      ? tn("{shown} of {n} chapter", "{shown} of {n} chapters", opts.totalCount, { shown: opts.shownCount.toLocaleString(uiLocale()) })
      : tn("{n} chapter", "{n} chapters", opts.totalCount);
  return el(
    "div",
    { class: "chapter-header" },
    el("strong", {}, count),
    opts.missingCount > 0 ? el("span", { class: "missing" }, tn("{n} missing", "{n} missing", opts.missingCount)) : null,
    el(
      "button",
      {
        class: `icon-btn${opts.customised ? " active" : ""}`,
        title: t("Filter"),
        "aria-label": t("Filter"),
        disabled: !opts.enabled,
        onClick: opts.onOpenSettings,
      },
      icon("filter"),
    ),
  );
}

export function missingChaptersRow(count: number): HTMLElement {
  return el("div", { class: "missing-row", role: "separator" }, el("span", {}, tn("{n} missing", "{n} missing", count)));
}
