import type { SourcePreference } from "../../../../api/bindings";
import { openDialog } from "../../../../components/dialog";
import { emptyState } from "../../../../components/empty-state";
import { settingRow, toggle } from "../../../../components/settings-form";
import { skeletonLines } from "../../../../components/skeleton";
import { t } from "../../../../i18n";
import { el, setText } from "../../../../utils/dom";
import { patchKeyed, resetKeyed } from "../../../../utils/keyed";
import { currentValue, options, subtitle, title } from "../model";
import type { SourceSettingsScreenViewModel } from "../view-model";
import { connectionErrorState } from "../../../../components/connection-error";

type Of<K extends SourcePreference["type"]> = Extract<SourcePreference, { type: K }>;

function row(p: SourcePreference, ...controls: Array<Node | null>): HTMLElement {
  const row = settingRow(title(p), subtitle(p), ...controls);
  if (!p.enabled) row.setEnabled(false);
  return row.node;
}

function latest<P extends SourcePreference>(vm: SourceSettingsScreenViewModel, p: P): P {
  return (vm.preferenceAt(p.position) as P | undefined) ?? p;
}

function twoStatePreference(vm: SourceSettingsScreenViewModel, p: Of<"Switch"> | Of<"CheckBox">): HTMLElement {
  const checked = currentValue(p) as boolean;
  const control =
    p.type === "Switch"
      ? toggle(title(p), checked, (v) => vm.update(latest(vm, p), v))
      : el("input", { type: "checkbox", class: "checkbox", "aria-label": title(p), checked, onChange: (ev: Event) => vm.update(latest(vm, p), (ev.target as HTMLInputElement).checked) });
  control.disabled = !p.enabled;
  return row(p, control);
}

function listPreference(vm: SourceSettingsScreenViewModel, p: Of<"List">): HTMLElement {
  const value = currentValue(p) as string;
  const select = el(
    "select",
    { class: "input setting-select", "aria-label": title(p), disabled: !p.enabled },
    ...options(p).map(([v, label]) => el("option", { value: v, selected: v === value }, label)),
  ) as HTMLSelectElement;
  select.addEventListener("change", () => vm.update(latest(vm, p), select.value));
  return row(p, select);
}

function multiSelectPreference(vm: SourceSettingsScreenViewModel, drawn: Of<"MultiSelectList">): HTMLElement {
  const open = () => {
    const p = latest(vm, drawn);
    const checked = new Set((currentValue(p) as string[] | null) ?? []);
    openDialog({
      title: p.dialog_title ?? title(p),
      body: [
        p.dialog_message ? el("p", { class: "dialog-message" }, p.dialog_message) : null,
        el(
          "div",
          { class: "choice-list" },
          ...options(p).map(([value, label]) =>
            el(
              "label",
              { class: "sheet-row" },
              el("input", {
                type: "checkbox",
                class: "checkbox",
                checked: checked.has(value),
                onChange: (ev: Event) => ((ev.target as HTMLInputElement).checked ? checked.add(value) : checked.delete(value)),
              }),
              el("span", {}, label),
            ),
          ),
        ),
      ].filter((n) => n !== null),
      confirm: { label: t("Ok"), onClick: () => vm.update(p, p.entry_values.filter((v) => checked.has(v))) },
      dismissText: t("Cancel"),
    });
  };
  return row(drawn, el("button", { class: "btn btn-tonal", disabled: !drawn.enabled, onClick: open }, t("Choose")));
}

function editTextPreference(vm: SourceSettingsScreenViewModel, drawn: Of<"EditText">): HTMLElement {
  const open = () => {
    const p = latest(vm, drawn);
    const input = el("input", { class: "input", type: "text", value: currentValue(p) as string, "aria-label": title(p) });
    let close: () => void = () => {};
    const confirm = () => vm.update(p, input.value);
    input.addEventListener("keydown", (ev) => {
      if (ev.key !== "Enter") return;
      ev.preventDefault();
      confirm();
      close();
    });
    close = openDialog({
      title: p.dialog_title ?? title(p),
      body: [p.dialog_message ? el("p", { class: "dialog-message" }, p.dialog_message) : null, input].filter((n) => n !== null),
      confirm: { label: t("Ok"), onClick: confirm },
      dismissText: t("Cancel"),
    });
    input.focus();
    input.select();
  };
  return row(drawn, el("button", { class: "btn btn-tonal", disabled: !drawn.enabled, onClick: open }, t("Edit")));
}

function preferenceRow(vm: SourceSettingsScreenViewModel, p: SourcePreference): HTMLElement {
  switch (p.type) {
    case "Switch":
    case "CheckBox":
      return twoStatePreference(vm, p);
    case "List":
      return listPreference(vm, p);
    case "MultiSelectList":
      return multiSelectPreference(vm, p);
    case "EditText":
      return editTextPreference(vm, p);
  }
}

function rowVersion(p: SourcePreference): string {
  return JSON.stringify({ ...p, current_value: null });
}

function syncRow(p: SourcePreference, node: Element): void {
  const value = currentValue(p);
  const control = node.querySelector<HTMLInputElement | HTMLSelectElement>(".setting-control input, .setting-control select");
  if (control instanceof HTMLInputElement && control.checked !== value) control.checked = value as boolean;
  if (control instanceof HTMLSelectElement && control.value !== value) control.value = value as string;
  const hint = subtitle(p);
  const hintNode = node.querySelector<HTMLElement>(".setting-hint");
  if (hintNode) {
    setText(hintNode, hint ?? "");
    hintNode.hidden = !hint;
  }
}

export function sourceSettingsScreenContent(body: HTMLElement, vm: SourceSettingsScreenViewModel): () => void {
  const card = el("section", { class: "settings-card" });
  return () => {
    if (vm.loading.value && vm.sourceSettings.value.length === 0) {
      resetKeyed(card);
      body.replaceChildren(skeletonLines(6));
      return;
    }
    if (vm.failed.value != null) {
      resetKeyed(card);
      body.replaceChildren(connectionErrorState(vm.failed.value, () => vm.getSourceSettings()));
      return;
    }
    const shown = vm.sourceSettings.value.filter((p) => p.visible);
    if (shown.length === 0) {
      resetKeyed(card);
      body.replaceChildren(emptyState({ message: t("This source has no settings") }));
      return;
    }
    if (card.parentElement !== body) {
      card.replaceChildren();
      resetKeyed(card);
      body.replaceChildren(card);
    }
    patchKeyed(card, shown, (p) => `${p.position}|${p.type}`, rowVersion, (p) => preferenceRow(vm, p), syncRow);
  };
}
