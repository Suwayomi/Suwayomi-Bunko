import type { AppSettings, SettingsPatch } from "../api/bindings";
import { t } from "../i18n";
import { store } from "../state/store";
import type { Choices } from "../utils/choices";
import { el, setText } from "../utils/dom";
import { icon, type IconName } from "../utils/icons";

type Child = Node | string | null | undefined | false;

export interface Synced<S> {
  node: HTMLElement;
  sync(s: S): void;
}

export function settingsSection(title: string, ...children: Array<Child | { node: Node }>): HTMLElement {
  return el("section", { class: "settings-card" }, el("h2", {}, title), ...children.map((c) => (c && typeof c === "object" && "node" in c ? c.node : c)));
}

export interface SettingRow {
  node: HTMLElement;
  label: HTMLElement;
  hint: HTMLElement;
  setHint(text: string | null): void;
  setEnabled(enabled: boolean): void;
}

export function settingRow(label: string, hint: string | null, ...controls: Child[]): SettingRow {
  const labelNode = el("span", { class: "setting-label" }, label);
  const hintNode = el("span", { class: "setting-hint" });
  const node = el("div", { class: "setting-row" }, el("div", { class: "setting-text" }, labelNode, hintNode), el("div", { class: "setting-control" }, ...controls));
  const row: SettingRow = {
    node,
    label: labelNode,
    hint: hintNode,
    setHint(text) {
      setText(hintNode, text ?? "");
      hintNode.hidden = !text;
    },
    setEnabled(enabled) {
      node.classList.toggle("disabled", !enabled);
      for (const control of node.querySelectorAll<HTMLInputElement | HTMLSelectElement | HTMLButtonElement>("input, select, button")) control.disabled = !enabled;
    },
  };
  row.setHint(hint);
  return row;
}

interface Preference<C extends HTMLElement> extends SettingRow {
  control: C;
  setLabel(text: string): void;
}

function withControl<C extends HTMLElement>(row: SettingRow, control: C, enabled = true): Preference<C> {
  if (!enabled) row.setEnabled(false);
  return {
    ...row,
    control,
    setLabel(text) {
      setText(row.label, text);
      control.setAttribute("aria-label", text);
    },
  };
}

export function toggle(label: string, checked: boolean, onChange: (checked: boolean) => void): HTMLInputElement {
  return el("input", {
    type: "checkbox",
    class: "switch",
    role: "switch",
    "aria-label": label,
    checked,
    onChange: (ev: Event) => onChange((ev.target as HTMLInputElement).checked),
  });
}

interface Options {
  hint?: string | null;
  enabled?: boolean;
  raw?: boolean;
}

export function switchPreference(label: string, checked: boolean, onChange: (checked: boolean) => void, opts: Options = {}): Preference<HTMLInputElement> {
  const control = toggle(label, checked, onChange);
  return withControl(settingRow(label, opts.hint ?? null, control), control, opts.enabled);
}

interface ChoicePreference<T> extends Preference<HTMLSelectElement> {
  set(value: T): void;
  setChoices(choices: Choices<T>): void;
}

function sameChoices<T>(a: Choices<T>, b: Choices<T>): boolean {
  return a.length === b.length && a.every(([value, label], i) => Object.is(value, b[i][0]) && label === b[i][1]);
}

export function choicePreference<T extends string | number>(label: string, value: T, choices: Choices<T>, onChange: (value: T) => void, opts: Options = {}): ChoicePreference<T> {
  let offered = choices;
  let picked = value;
  const control = el("select", { class: "input setting-select", "aria-label": label }) as HTMLSelectElement;
  const show = () => {
    const index = String(offered.findIndex(([v]) => v === picked));
    if (control.value !== index) control.value = index;
  };
  const fill = () => {
    control.replaceChildren(...offered.map(([, text], i) => el("option", { value: String(i) }, opts.raw ? text : t(text))));
    show();
  };
  control.addEventListener("change", () => {
    picked = offered[Number(control.value)][0];
    onChange(picked);
  });
  fill();
  return {
    ...withControl(settingRow(label, opts.hint ?? null, control), control, opts.enabled),
    set(next) {
      picked = next;
      show();
    },
    setChoices(next) {
      if (sameChoices(offered, next)) return;
      offered = next;
      fill();
    },
  };
}

type SettingKeysOf<V> = { [K in keyof AppSettings]: AppSettings[K] extends V ? K : never }[keyof AppSettings];

interface BoundOptions<V> {
  hint?: string | null | ((s: AppSettings) => string | null);
  enabled?: (s: AppSettings) => boolean;
  raw?: boolean;
  choices?: (s: AppSettings) => Choices<V>;
}

const save = (key: keyof AppSettings, value: unknown) => void store.patchSettings({ [key]: value } as SettingsPatch);

function bound<R extends SettingRow>(row: R, opts: BoundOptions<never>, show: (s: AppSettings) => void): R & Synced<AppSettings> {
  const synced = Object.assign(row, {
    sync(s: AppSettings) {
      show(s);
      if (typeof opts.hint === "function") row.setHint(opts.hint(s));
      if (opts.enabled) row.setEnabled(opts.enabled(s));
    },
  });
  synced.sync(store.state.settings);
  return synced;
}

export function switchSetting(label: string, key: SettingKeysOf<boolean>, opts: BoundOptions<boolean> = {}): Preference<HTMLInputElement> & Synced<AppSettings> {
  const row = switchPreference(label, store.state.settings[key], (v) => save(key, v), { hint: typeof opts.hint === "function" ? null : opts.hint });
  return bound(row, opts as BoundOptions<never>, (s) => {
    if (row.control.checked !== s[key]) row.control.checked = s[key];
  });
}

export function choiceSetting<K extends SettingKeysOf<string | number>>(
  label: string,
  key: K,
  choices: Choices<AppSettings[K]>,
  opts: BoundOptions<AppSettings[K]> = {},
): ChoicePreference<AppSettings[K]> & Synced<AppSettings> {
  const row = choicePreference(label, store.state.settings[key], choices, (v) => save(key, v), { hint: typeof opts.hint === "function" ? null : opts.hint, raw: opts.raw });
  return bound(row, opts as BoundOptions<never>, (s) => {
    if (opts.choices) row.setChoices(opts.choices(s));
    row.set(s[key]);
  });
}

export function syncWithSettings(rows: ReadonlyArray<Synced<AppSettings>>): () => void {
  return store.select(
    (s) => [s.settings] as const,
    (settings) => rows.forEach((row) => row.sync(settings)),
  );
}

export function preferenceButton(title: string, subtitle: string | null, onClick: () => void, ...end: Child[]): SettingRow & { node: HTMLButtonElement; end: HTMLElement } {
  const label = el("span", { class: "setting-label" }, title);
  const hint = el("span", { class: "setting-hint" });
  const endNode = el("span", { class: "setting-control" }, ...end);
  const node = el("button", { class: "setting-row setting-row-button", type: "button", onClick }, el("span", { class: "setting-text" }, label, hint), endNode) as HTMLButtonElement;
  const setHint = (text: string | null) => {
    setText(hint, text ?? "");
    hint.hidden = !text;
  };
  setHint(subtitle);
  return { node, label, hint, end: endNode, setHint, setEnabled: (enabled) => (node.disabled = !enabled) };
}

interface TextPreference {
  title: string;
  subtitle?: string | null;
  icon?: IconName;
  onClick?: () => void;
  control?: HTMLElement;
  extra?: Node;
}

export function textPreference(item: TextPreference): HTMLElement {
  const tag = item.control ? "label" : item.onClick ? "button" : "div";
  return el(
    tag,
    { class: `more-row${tag === "div" ? " static" : ""}`, onClick: item.onClick },
    item.icon ? icon(item.icon) : null,
    el("span", { class: "more-text" }, el("span", { class: "more-title" }, item.title), item.subtitle ? el("span", { class: "more-desc" }, item.subtitle) : null, item.extra ?? null),
    item.control ?? null,
  );
}

export function textInput(value: string, opts: { label: string; name: string; placeholder?: string; type?: string }): HTMLInputElement {
  return el("input", { class: "input", name: opts.name, value, placeholder: opts.placeholder ?? "", type: opts.type ?? "text", "aria-label": opts.label, spellcheck: false, autocomplete: "off" });
}

export function selectInput<T extends string>(options: Choices<T>, value: T, opts: { label: string; name: string }): HTMLSelectElement {
  return el("select", { class: "input", name: opts.name, "aria-label": opts.label }, ...options.map(([v, text]) => el("option", { value: v, selected: v === value }, t(text))));
}

export function formField(label: string, control: HTMLElement, hint?: HTMLElement | string | null): HTMLElement {
  return el("label", { class: "form-field" }, el("span", { class: "form-label" }, label), control, hint ? (typeof hint === "string" ? el("span", { class: "form-hint" }, hint) : hint) : null);
}
