import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { mangaCoverUrl, coverImage } from "../../../utils/images";
import type { ResumeEntry } from "../library-resume";

interface ResumeCard {
  root: HTMLButtonElement;
  show(entry: ResumeEntry | null): void;
  setExpanded(expanded: boolean): void;
}

function chapterLabel(entry: ResumeEntry): string {
  return entry.inProgress
    ? t("{chapter} · Page {page}", { chapter: entry.chapter.name, page: entry.chapter.last_page_read + 1 })
    : entry.chapter.name;
}

export function resumeCard(onResume: (entry: ResumeEntry) => void): ResumeCard {
  const root = el("button", { class: "resume-card gone", "aria-hidden": "true", tabIndex: -1 });
  let current: ResumeEntry | null = null;
  let drawn = "";
  root.addEventListener("click", () => current && onResume(current));

  const draw = (entry: ResumeEntry) => {
    const label = chapterLabel(entry);
    const version = [entry.manga.id, entry.manga.thumbnail_url, entry.manga.thumbnail_url_last_fetched, entry.manga.title, label].join("|");
    if (version === drawn) return;
    drawn = version;
    const img = coverImage(mangaCoverUrl(entry.manga), { eager: true });
    root.title = t("Continue reading: {title} · {chapter}", { title: entry.manga.title, chapter: label });
    root.setAttribute("aria-label", root.title);
    root.replaceChildren(
      el("span", { class: "cover" }, img),
      el(
        "span",
        { class: "resume-text" },
        el("span", { class: "resume-overline" }, t("Continue reading")),
        el("span", { class: "resume-title" }, entry.manga.title),
        el("span", { class: "resume-chapter" }, label),
      ),
      el("span", { class: "resume-play", "aria-hidden": "true" }, icon("play")),
    );
  };

  return {
    root,
    show(entry) {
      current = entry;
      if (entry) draw(entry);
      const hidden = entry === null;
      root.classList.toggle("gone", hidden);
      root.setAttribute("aria-hidden", String(hidden));
      root.tabIndex = hidden ? -1 : 0;
    },
    setExpanded(expanded) {
      root.classList.toggle("collapsed", !expanded);
    },
  };
}
