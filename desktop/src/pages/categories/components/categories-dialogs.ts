import { openDialog } from "../../../components/dialog";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import type { MenuCategory } from "../view-model";

function nameDialog(title: string, confirmText: string, initial: string, onConfirm: (name: string) => void): void {
  const input = el("input", { class: "input", type: "text", value: initial, "aria-label": t("Name") });
  openDialog({
    title,
    body: [input],
    confirm: { label: confirmText, onClick: () => onConfirm(input.value.trim()) },
    canConfirm: () => input.value.trim() !== "",
    dismissText: t("Cancel"),
  });
  input.select();
}

export function openRenameDialog(category: MenuCategory, onRename: (name: string) => void): void {
  nameDialog(t("Rename Category"), t("Rename"), category.name, onRename);
}

export function openCreateDialog(onCreate: (name: string) => void): void {
  nameDialog(t("Create Category"), t("Create"), "", onCreate);
}

export function openDeleteDialog(category: MenuCategory, onDelete: () => void): void {
  openDialog({
    title: t("Delete Category"),
    body: [el("p", {}, t("Delete the {name} category?", { name: category.name }))],
    confirm: { label: t("Yes"), onClick: onDelete },
    dismissText: t("No"),
  });
}
