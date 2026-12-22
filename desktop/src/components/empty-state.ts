import { t } from "../i18n";
import { store } from "../state/store";
import { el } from "../utils/dom";
import { icon, type IconName } from "../utils/icons";

interface EmptyStateOptions {
  message: string;
  title?: string;
  error?: boolean;
  icon?: IconName;
  action?: { label: string; onClick: () => void };
}

const ERROR_FACES = ["(･o･;)", "Σ(ಠ_ಠ)", "ಥ_ಥ", "(˘･_･˘)", "(；￣Д￣)", "(･Д･。"];

export function emptyState({ message, title, error, icon: name, action }: EmptyStateOptions): HTMLElement {
  return el(
    "div",
    { class: `empty-state${error ? " error" : ""}` },
    error ? el("span", { class: "error-face" }, ERROR_FACES[Math.floor(Math.random() * ERROR_FACES.length)]) : null,
    !error && name ? el("span", { class: "empty-icon" }, icon(name)) : null,
    title ? el("strong", {}, title) : null,
    el("p", {}, message),
    action ? el("button", { class: `btn ${error ? "btn-text" : "btn-tonal"}`, onClick: action.onClick }, action.label) : null,
  );
}

export function noServerState(): HTMLElement {
  return emptyState({
    title: t("No server yet"),
    message: t("Bunko reads your library from a Suwayomi server. Add its address to get started."),
    action: { label: t("Set up server"), onClick: () => store.navigate("settings-server") },
  });
}
