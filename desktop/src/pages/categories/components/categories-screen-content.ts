import { connectionErrorState } from "../../../components/connection-error";
import { emptyState } from "../../../components/empty-state";
import { toolbar } from "../../../components/toolbar";
import { t, tn } from "../../../i18n";
import { isTyping, matchesKey } from "../../../state/key-bindings";
import { el } from "../../../utils/dom";
import { icon, type IconName } from "../../../utils/icons";
import { patchKeyed, resetKeyed } from "../../../utils/keyed";
import { onWindow, whileConnected } from "../../../utils/lifecycle";
import type { CategoriesScreenViewModel, MenuCategory } from "../view-model";
import { openCreateDialog, openDeleteDialog, openRenameDialog } from "./categories-dialogs";

function titlesLabel(count: number): string {
  return tn("{n} title", "{n} titles", count);
}

function action(name: IconName, label: string, onClick: () => void, enabled = true): HTMLElement {
  return el("button", { class: "icon-btn", title: label, "aria-label": label, disabled: !enabled, onClick }, icon(name));
}

function categoryRow(vm: CategoriesScreenViewModel, category: MenuCategory, first: boolean, last: boolean): HTMLElement {
  const rename = () => openRenameDialog(category, (name) => vm.renameCategory(category, name));
  const remove = () => openDeleteDialog(category, () => vm.deleteCategory(category));
  return el(
    "div",
    {
      class: "category-card",
      role: "listitem",
      tabIndex: 0,
      "data-key": category.key,
      onKeydown: (ev: KeyboardEvent) => {
        if (ev.target !== ev.currentTarget) return;
        if (matchesKey(ev, "moveUp") && !first) vm.moveUp(category);
        else if (matchesKey(ev, "moveDown") && !last) vm.moveDown(category);
        else if (matchesKey(ev, "rename")) rename();
        else if (matchesKey(ev, "remove")) remove();
        else return;
        ev.preventDefault();
      },
    },
    el(
      "div",
      { class: "category-head" },
      icon("list"),
      el("span", { class: "category-text" }, el("span", { class: "category-name" }, category.name), el("span", { class: "category-size" }, titlesLabel(category.size))),
    ),
    el(
      "div",
      { class: "category-actions" },
      action("arrowUp", t("Move up"), () => vm.moveUp(category), !first),
      action("arrowDown", t("Move down"), () => vm.moveDown(category), !last),
      el("span", { class: "spacer" }),
      action("edit", t("Rename"), rename),
      action("trash", t("Delete"), remove),
    ),
  );
}

function skeleton(): HTMLElement {
  return el("div", { class: "category-list skeleton", "aria-hidden": "true" }, ...Array.from({ length: 3 }, () => el("div", { class: "category-card shimmer" })));
}

export function categoriesScreenContent(host: HTMLElement, vm: CategoriesScreenViewModel): void {
  const list = el("div", { class: "category-list", role: "list", "aria-label": t("Categories") });
  const body = el("div", { class: "page-scroll categories-body" });
  const create = () => {
    if (vm.categories.value !== null) openCreateDialog((name) => vm.createCategory(name));
  };
  const fab = el("button", { class: "fab", title: t("Add Category"), onClick: create }, icon("add"), el("span", { class: "fab-label" }, t("Add Category")));
  host.append(el("div", { class: "categories-screen" }, toolbar({ title: t("Categories"), back: true }).root, body, fab));

  const draw = (categories: MenuCategory[] | null) => {
    fab.hidden = categories === null;
    if (categories === null) {
      const failed = vm.loadError.value;
      body.replaceChildren(failed ? connectionErrorState(failed.error, () => vm.start()) : skeleton());
      return;
    }
    if (categories.length === 0) {
      resetKeyed(list);
      list.replaceChildren();
      body.replaceChildren(emptyState({ message: t("No categories yet") }));
      return;
    }
    if (list.parentElement !== body) body.replaceChildren(list);
    const focused = (document.activeElement as HTMLElement | null)?.closest<HTMLElement>(".category-card")?.dataset.key;
    const last = categories.length - 1;
    const at = new Map(categories.map((c, i) => [c.key, i]));
    const first = (c: MenuCategory) => at.get(c.key) === 0;
    const final = (c: MenuCategory) => at.get(c.key) === last;
    patchKeyed(
      list,
      categories,
      (c) => c.key,
      (c) => [c.name, c.size, c.id, first(c), final(c)].join("|"),
      (c) => categoryRow(vm, c, first(c), final(c)),
    );
    if (focused) list.querySelector<HTMLElement>(`.category-card[data-key="${focused}"]`)?.focus();
  };
  const onKey = (ev: KeyboardEvent) => {
    if (!isTyping(ev.target) && matchesKey(ev, "create")) {
      ev.preventDefault();
      create();
    }
  };
  const stopKeys = onWindow("keydown", onKey);
  whileConnected(host, vm.categories.collect(draw), vm.loadError.subscribe(() => draw(vm.categories.value)), stopKeys);
}
