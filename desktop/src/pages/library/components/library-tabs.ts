import type { Category } from "../../../api/bindings";
import { tabButton } from "../../../components/tabs";
import { el } from "../../../utils/dom";
import { patchKeyed } from "../../../utils/keyed";
import type { LibraryScreenViewModel } from "../view-model";

export function libraryTabs(vm: LibraryScreenViewModel, onSelect: (index: number) => void): { root: HTMLElement; draw(): void } {
  const root = el("div", { class: "tabs", role: "tablist" });
  const count = (c: Category) => vm.mangaOf(c.id)?.length ?? null;
  return {
    root,
    draw() {
      const shown = vm.shownCategories();
      const current = vm.current();
      root.hidden = shown.length < 2;
      patchKeyed(
        root,
        shown,
        (c) => String(c.id),
        (c) => `${c.name}|${count(c) ?? ""}|${c === current}`,
        (c) => tabButton(c.name, c === current, () => onSelect(vm.shownCategories().findIndex((it) => it.id === c.id)), count(c)),
      );
    },
  };
}
