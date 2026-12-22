import { t } from "../i18n";
import { withShortcut, type KeyAction } from "../state/key-bindings";
import { store } from "../state/store";
import { el } from "../utils/dom";
import { icon, type IconName } from "../utils/icons";

export interface ToolbarAction {
  icon: IconName;
  label: string;
  onClick: (ev: MouseEvent) => void;
  active?: boolean;
  disabled?: boolean;
  shortcut?: KeyAction;
}

interface ToolbarSearch {
  placeholder: string;
  label?: string;
  value: string;
  alwaysOpen?: boolean;
  onInput?: (value: string) => void;
  onSubmit?: (value: string) => void;
  onClear?: () => void;
}

interface ToolbarSearchField {
  input: HTMLInputElement;
  open: () => void;
}

interface ToolbarOptions {
  title: string;
  count?: number | null;
  subtitle?: string | HTMLElement;
  back?: boolean;
  actions?: ToolbarAction[];
  search?: ToolbarSearch;
}

export interface Toolbar {
  root: HTMLElement;
  count: HTMLElement;
  actions: HTMLElement;
  buttons: HTMLButtonElement[];
  search: ToolbarSearchField | null;
}

export function actionButton(action: ToolbarAction): HTMLButtonElement {
  return el(
    "button",
    {
      class: `icon-btn${action.active ? " active" : ""}`,
      title: action.shortcut ? withShortcut(action.label, action.shortcut) : action.label,
      "aria-label": action.label,
      disabled: action.disabled,
      onClick: action.onClick,
    },
    icon(action.icon),
  );
}

function searchField(opts: ToolbarSearch): ToolbarSearchField {
  const input = el("input", { class: "input toolbar-search", type: "search", placeholder: opts.placeholder, "aria-label": opts.label ?? opts.placeholder, value: opts.value });
  const show = (open: boolean) => input.classList.toggle("open", open || opts.alwaysOpen === true || input.value !== "");
  show(false);
  input.addEventListener("input", () => opts.onInput?.(input.value));
  input.addEventListener("keydown", (ev) => {
    if (ev.key === "Enter" && opts.onSubmit) {
      ev.preventDefault();
      opts.onSubmit(input.value);
    } else if (ev.key === "Escape" && !opts.alwaysOpen) {
      ev.preventDefault();
      ev.stopPropagation();
      input.value = "";
      input.blur();
      show(false);
      opts.onInput?.("");
      opts.onClear?.();
    }
  });
  return {
    input,
    open: () => {
      show(true);
      input.focus();
      input.select();
    },
  };
}

export function toolbar(opts: ToolbarOptions): Toolbar {
  const count = el("span", { class: "toolbar-count", hidden: opts.count == null }, String(opts.count ?? ""));
  const buttons = (opts.actions ?? []).map(actionButton);
  const actions = el("div", { class: "toolbar-actions" }, ...buttons);
  const search = opts.search ? searchField(opts.search) : null;
  const subtitle = typeof opts.subtitle === "string" ? (opts.subtitle ? el("span", { class: "toolbar-subtitle" }, opts.subtitle) : null) : opts.subtitle;
  const root = el(
    "header",
    { class: "toolbar" },
    opts.back && store.canGoBack()
      ? el("button", { class: "icon-btn", title: t("Back"), "aria-label": t("Back"), onClick: () => store.goBack() }, icon("back"))
      : null,
    el(
      "div",
      { class: "toolbar-heading" },
      el("h1", { class: "toolbar-title" }, el("span", { class: "toolbar-title-text" }, opts.title), count),
      subtitle,
    ),
    search?.input,
    actions,
  );
  return { root, count, actions, buttons, search };
}

export function setCount(node: HTMLElement, value: number | null): void {
  node.hidden = value == null;
  node.textContent = value == null ? "" : String(value);
}
