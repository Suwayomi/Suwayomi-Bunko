import type { Category } from "../api/bindings";
import { ipc } from "../api/ipc";
import { errorToast } from "./connection-error";
import { t } from "../i18n";
import { el } from "../utils/dom";
import { icon } from "../utils/icons";
import { openDialog } from "./dialog";
import { checkRow } from "./sheet-rows";

export async function createCategoryOrToast(name: string, onCreated: (category: Category) => void): Promise<Category | null> {
  try {
    const category = await ipc.createCategory(name);
    onCreated(category);
    return category;
  } catch (err) {
    errorToast(err);
    return null;
  }
}

export function openCategorySelectDialog(
  categories: Category[],
  oldCategories: Category[],
  onCreate: (name: string) => Promise<Category | null>,
  onPositiveClick: (chosen: Category[], old: Category[]) => void,
): void {
  const checked = new Set(oldCategories.map((c) => c.id));
  const shown = [...categories];
  const list = el("div", { class: "choice-list" });
  const draw = () =>
    list.replaceChildren(
      ...shown.map((c) => checkRow(c.name, checked.has(c.id), (on) => (on ? checked.add(c.id) : checked.delete(c.id)))),
    );
  draw();

  const name = el("input", { class: "input", type: "text", placeholder: t("Add Category"), "aria-label": t("Add Category") });
  const add = async () => {
    const value = name.value.trim();
    if (!value) return;
    const category = shown.find((c) => c.name.toLocaleLowerCase() === value.toLocaleLowerCase()) ?? (await onCreate(value));
    if (!category) return;
    if (!shown.some((c) => c.id === category.id)) shown.push(category);
    checked.add(category.id);
    name.value = "";
    draw();
  };
  name.addEventListener("keydown", (ev) => {
    if (ev.key === "Enter") {
      ev.preventDefault();
      void add();
    }
  });

  openDialog({
    title: t("Select Categories"),
    body: [
      list,
      el(
        "div",
        { class: "input-row" },
        name,
        el("button", { class: "icon-btn", title: t("Add Category"), "aria-label": t("Add Category"), onClick: () => void add() }, icon("check")),
      ),
    ],
    confirm: { label: t("Ok"), onClick: () => onPositiveClick(shown.filter((c) => checked.has(c.id)), oldCategories) },
    dismissText: t("Cancel"),
  });
}
