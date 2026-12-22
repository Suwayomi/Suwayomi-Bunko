import { t } from "../i18n";
import { el } from "../utils/dom";
import { icon } from "../utils/icons";
import { settingRow, type Synced } from "./settings-form";

export interface Saves<P> {
  readonly pending: number;
  set(change: P): Promise<void>;
}

export type Accepts = { valid: (text: string) => boolean; range: string };

export function textField<S, P>(
  label: string,
  read: (s: S) => string,
  write: (value: string) => P,
  vm: Saves<P>,
  opts: { hint?: (value: string) => string; enabled?: (s: S) => boolean; numeric?: boolean; accepts?: Accepts } = {},
): Synced<S> {
  const input = el("input", { class: "input setting-input", type: "text", "aria-label": label, spellcheck: false, autocomplete: "off" }) as HTMLInputElement;
  if (opts.numeric) input.inputMode = "decimal";
  let saved = "";
  let refused = false;
  const savedHint = () => opts.hint?.(saved) ?? null;
  const showValidity = () => {
    refused = input.value !== saved && !(opts.accepts?.valid(input.value) ?? true);
    input.classList.toggle("error", refused);
    input.toggleAttribute("aria-invalid", refused);
    row.setHint(refused ? (opts.accepts?.range ?? null) : savedHint());
  };
  input.addEventListener("input", showValidity);
  input.addEventListener("change", () => {
    if (input.value !== saved && !refused) void vm.set(write(input.value));
  });
  input.addEventListener("keydown", (ev) => {
    if (ev.key === "Enter") input.blur();
    if (ev.key === "Escape") {
      ev.stopPropagation();
      input.value = saved;
      showValidity();
      input.blur();
    }
  });
  input.addEventListener("blur", () => queueMicrotask(() => document.activeElement !== input && vm.pending === 0 && !refused && (input.value = saved)));
  const row = settingRow(label, null, input);
  return {
    node: row.node,
    sync(s) {
      saved = read(s);
      if (document.activeElement !== input && !refused) input.value = saved;
      showValidity();
      row.setEnabled(opts.enabled?.(s) ?? true);
    },
  };
}

export function secretField<S, P>(label: string, isSet: (s: S) => boolean, write: (value: string) => P, vm: Saves<P>, enabled: (s: S) => boolean): Synced<S> {
  const input = el("input", { class: "input setting-input", type: "password", "aria-label": label, autocomplete: "new-password" }) as HTMLInputElement;
  const clear = el("button", { class: "icon-btn", type: "button", title: t("Clear"), onClick: () => void vm.set(write("")) }, icon("close"));
  input.addEventListener("change", () => {
    if (input.value === "") return;
    const value = input.value;
    input.value = "";
    void vm.set(write(value));
  });
  input.addEventListener("keydown", (ev) => {
    if (ev.key === "Enter") input.blur();
    if (ev.key === "Escape") {
      ev.stopPropagation();
      input.value = "";
      input.blur();
    }
  });
  const row = settingRow(label, null, input, clear);
  return {
    node: row.node,
    sync(s) {
      const set = isSet(s);
      input.placeholder = set ? t("Set (type to replace)") : t("Not set");
      row.setEnabled(enabled(s));
      clear.hidden = !set;
    },
  };
}
