import type { Category, Manga } from "../../../../api/bindings";
import { openCategorySelectDialog } from "../../../../components/category-select-dialog";
import { openDialog } from "../../../../components/dialog";
import { t } from "../../../../i18n";
import { store } from "../../../../state/store";
import { el } from "../../../../utils/dom";
import { openDuplicateMangaDialog } from "../../../migration/components/duplicate-manga-dialog";

interface LibraryToggleActions {
  categories: () => Category[];
  findDuplicates: (manga: Manga) => Promise<Manga[]>;
  onAdd: (manga: Manga, categories: Category[]) => void;
  onCreateCategory: (name: string) => Promise<Category | null>;
  onRemove: (manga: Manga) => void;
}

export function libraryToggle(actions: LibraryToggleActions): (manga: Manga) => void {
  let pressed: Manga | null = null;
  const add = (manga: Manga) => {
    const categories = actions.categories();
    if (categories.length === 0) {
      actions.onAdd(manga, []);
      return;
    }
    openCategorySelectDialog(categories, [], actions.onCreateCategory, (chosen) => actions.onAdd(manga, chosen));
  };
  return (manga) => {
    pressed = manga;
    if (manga.in_library) {
      openDialog({
        body: [el("p", {}, t("Remove {title} from your library?", { title: manga.title }))],
        confirm: { label: t("Remove"), onClick: () => actions.onRemove(manga) },
        dismissText: t("Cancel"),
      });
      return;
    }
    void actions.findDuplicates(manga).then((found) => {
      if (pressed !== manga) return;
      if (found.length === 0) {
        add(manga);
        return;
      }
      openDuplicateMangaDialog(manga.title, found, {
        onAddAnyway: () => add(manga),
        onMigrate: (duplicate) => store.navigate("migration-search", { mangaId: String(duplicate.id), title: duplicate.title, targetId: String(manga.id) }),
        onOpen: (duplicate) => store.navigate("manga", { mangaId: String(duplicate.id) }),
      });
    });
  };
}
