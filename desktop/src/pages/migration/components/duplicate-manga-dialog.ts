import type { Manga } from "../../../api/bindings";
import { openDialog } from "../../../components/dialog";
import { t, tn } from "../../../i18n";
import { el } from "../../../utils/dom";
import { mangaCoverUrl, coverImage } from "../../../utils/images";
import { localDateOf, relativeDate } from "../../../utils/relative-date";

interface DuplicateMangaActions {
  onAddAnyway: () => void;
  onMigrate: (duplicate: Manga) => void;
  onOpen: (duplicate: Manga) => void;
  onDismiss?: () => void;
}

function detail(text: string): HTMLElement {
  return el("span", { class: "duplicate-detail" }, text);
}

export function openDuplicateMangaDialog(title: string, duplicates: Manga[], actions: DuplicateMangaActions): void {
  if (duplicates.length === 0) return;
  let close = () => {};
  const then = (action: () => void) => () => {
    close();
    action();
  };
  const card = (manga: Manga) => {
    const img = coverImage(mangaCoverUrl(manga));
    const count = manga.chapter_count;
    const node = el(
      "button",
      { class: "duplicate-card", title: manga.title, onClick: then(() => actions.onMigrate(manga)) },
      el("span", { class: "duplicate-cover" }, img),
      el("span", { class: "duplicate-title" }, manga.title),
      manga.source ? detail(manga.source.display_name) : null,
      count != null ? detail(tn("{n} chapter", "{n} chapters", count)) : null,
      manga.latest_upload_at && manga.latest_upload_at > 0 ? detail(t("Last chapter {date}", { date: relativeDate(localDateOf(manga.latest_upload_at)) })) : null,
    );
    node.addEventListener("contextmenu", (ev) => {
      ev.preventDefault();
      then(() => actions.onOpen(manga))();
    });
    return node;
  };
  close = openDialog({
    title: t("Possible duplicates"),
    class: "duplicate-dialog",
    body: [
      el("strong", { class: "duplicate-heading" }, title),
      el("p", {}, t("You have entries in your library with a similar name. Select one to migrate it here, or add anyway.")),
      el("div", { class: "duplicate-row" }, ...duplicates.map(card)),
    ],
    confirm: { label: t("Add anyway"), onClick: then(actions.onAddAnyway) },
    dismissText: t("Cancel"),
    dismissOnConfirm: false,
    onDismiss: actions.onDismiss,
  });
}
