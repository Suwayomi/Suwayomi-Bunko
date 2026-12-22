import { openDialog } from "../../../../components/dialog";
import { t } from "../../../../i18n";
import { el } from "../../../../utils/dom";

export function credentialsDialog(trackerName: string, onDismiss: () => void, onConfirm: (username: string, password: string) => void): () => void {
  const username = el("input", { class: "input", type: "text", "aria-label": t("Username"), placeholder: t("Username"), autocomplete: "off", spellcheck: false }) as HTMLInputElement;
  const password = el("input", { class: "input", type: "password", "aria-label": t("Password"), placeholder: t("Password"), autocomplete: "off" }) as HTMLInputElement;
  const close = openDialog({
    title: t("Log in to {name}", { name: trackerName }),
    body: [el("div", { class: "dialog-fields" }, username, password)],
    confirm: { label: t("Log in"), onClick: () => onConfirm(username.value, password.value) },
    canConfirm: () => username.value.trim() !== "" && password.value !== "",
    dismissText: t("Cancel"),
    onDismiss,
  });
  username.focus();
  return close;
}

export function logoutDialog(trackerName: string, onConfirm: () => void): void {
  openDialog({
    title: t("Log out of {name}?", { name: trackerName }),
    body: [],
    confirm: { label: t("Log out"), onClick: onConfirm },
    dismissText: t("Cancel"),
  });
}
