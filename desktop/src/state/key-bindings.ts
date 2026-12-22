import type { KeyAction } from "../api/bindings";
import { N_ } from "../i18n";
import { store } from "./store";

export type KeyGroup = "general" | "selection" | "lists" | "reader";

export const KEY_GROUPS: ReadonlyArray<[KeyGroup, string]> = [
  ["general", N_("General")],
  ["selection", N_("Selection")],
  ["lists", N_("Lists")],
  ["reader", N_("Reader")],
];

interface KeyActionDef {
  group: KeyGroup;
  label: string;
  defaults: readonly string[];
}

export const KEY_ACTIONS = {
  "nav.library": { group: "general", label: N_("Go to Library"), defaults: ["Ctrl+1"] },
  "nav.history": { group: "general", label: N_("Go to History"), defaults: ["Ctrl+2"] },
  "nav.schedule": { group: "general", label: N_("Go to Schedule"), defaults: ["Ctrl+3"] },
  "nav.browse": { group: "general", label: N_("Go to Browse"), defaults: ["Ctrl+4"] },
  "nav.more": { group: "general", label: N_("Go to More"), defaults: ["Ctrl+5"] },
  back: { group: "general", label: N_("Back"), defaults: ["Escape", "Backspace", "Alt+ArrowLeft"] },
  search: { group: "general", label: N_("Search"), defaults: ["Ctrl+F"] },
  refresh: { group: "general", label: N_("Refresh"), defaults: ["F5", "Ctrl+R"] },
  nextTab: { group: "general", label: N_("Next tab"), defaults: ["Ctrl+Tab", "Ctrl+PageDown"] },
  previousTab: { group: "general", label: N_("Previous tab"), defaults: ["Ctrl+Shift+Tab", "Ctrl+PageUp"] },
  confirm: { group: "general", label: N_("Continue (migration options)"), defaults: ["Ctrl+Enter"] },
  selectAll: { group: "selection", label: N_("Select all"), defaults: ["Ctrl+A"] },
  clearSelection: { group: "selection", label: N_("Clear the selection"), defaults: ["Escape"] },
  create: { group: "lists", label: N_("Add a category"), defaults: ["Ctrl+N"] },
  rename: { group: "lists", label: N_("Rename the focused item"), defaults: ["F2"] },
  remove: { group: "lists", label: N_("Remove the focused item"), defaults: ["Delete"] },
  moveUp: { group: "lists", label: N_("Move the focused item up"), defaults: ["Alt+ArrowUp"] },
  moveDown: { group: "lists", label: N_("Move the focused item down"), defaults: ["Alt+ArrowDown"] },
  moveToTop: { group: "lists", label: N_("Move the focused item to the top"), defaults: ["Alt+Home"] },
  moveToBottom: { group: "lists", label: N_("Move the focused item to the bottom"), defaults: ["Alt+End"] },
  "reader.next": { group: "reader", label: N_("Next page"), defaults: ["Space", "PageDown"] },
  "reader.previous": { group: "reader", label: N_("Previous page"), defaults: ["Shift+Space", "PageUp"] },
  "reader.left": { group: "reader", label: N_("Left"), defaults: ["A", "ArrowLeft"] },
  "reader.right": { group: "reader", label: N_("Right"), defaults: ["D", "ArrowRight"] },
  "reader.up": { group: "reader", label: N_("Up"), defaults: ["W", "ArrowUp"] },
  "reader.down": { group: "reader", label: N_("Down"), defaults: ["S", "ArrowDown"] },
  "reader.nextChapter": { group: "reader", label: N_("Next chapter"), defaults: ["]"] },
  "reader.previousChapter": { group: "reader", label: N_("Previous chapter"), defaults: ["["] },
  "reader.menu": { group: "reader", label: N_("Show or hide the menu"), defaults: ["Enter", "M"] },
  "reader.fullscreen": { group: "reader", label: N_("Full screen"), defaults: ["F11"] },
} as const satisfies Record<KeyAction, KeyActionDef>;

export type { KeyAction };

export const ALL_KEY_ACTIONS = Object.keys(KEY_ACTIONS) as KeyAction[];

const MODIFIER_KEYS = new Set(["Control", "Alt", "AltGraph", "Shift", "Meta", "OS", "Super", "Hyper", "CapsLock", "NumLock", "ScrollLock", "Fn", "FnLock"]);

const combos = new WeakMap<KeyboardEvent, string | null>();

export function comboOf(ev: KeyboardEvent): string | null {
  let combo = combos.get(ev);
  if (combo === undefined) combos.set(ev, (combo = comboFor(ev)));
  return combo;
}

function comboFor(ev: KeyboardEvent): string | null {
  if (MODIFIER_KEYS.has(ev.key) || ev.key === "Unidentified" || ev.key === "Dead" || ev.key === "Process") return null;
  let key = ev.key === " " ? "Space" : ev.key === "Esc" ? "Escape" : ev.key;
  if (key.length === 1) key = key.toUpperCase();
  const parts: string[] = [];
  if (ev.ctrlKey) parts.push("Ctrl");
  if (ev.altKey) parts.push("Alt");
  if (ev.shiftKey) parts.push("Shift");
  if (ev.metaKey) parts.push("Meta");
  parts.push(key);
  return parts.join("+");
}

export type RecorderVerdict = "cancel" | "pass" | "refuse" | "assign";

export function recorderVerdict(action: KeyAction, combo: string): RecorderVerdict {
  if (combo === "Escape") return "cancel";
  if (combo === "Tab" || combo === "Shift+Tab") return "pass";
  if ((combo === "Enter" || combo === "Space") && KEY_ACTIONS[action].group !== "reader") return "refuse";
  return "assign";
}

export function bindingsOf(action: KeyAction): readonly string[] {
  return store.state.settings.key_bindings[action] ?? KEY_ACTIONS[action].defaults;
}

export function isCustomized(action: KeyAction): boolean {
  return action in store.state.settings.key_bindings;
}

function hasCommandModifier(combo: string): boolean {
  return /^(.*\+)?(Ctrl|Alt|Meta)\+/.test(combo);
}

export function isTyping(target: EventTarget | null): boolean {
  const node = target as HTMLElement | null;
  if (!node || !node.tagName) return false;
  if (node.tagName === "TEXTAREA" || node.tagName === "SELECT" || node.isContentEditable) return true;
  if (node.tagName !== "INPUT") return false;
  const type = (node as HTMLInputElement).type;
  return !["checkbox", "radio", "range", "button", "submit", "reset", "color", "file"].includes(type);
}

export function isActivation(ev: KeyboardEvent): boolean {
  return ev.target === ev.currentTarget && (ev.key === "Enter" || ev.key === " ");
}

export function matchesKey(ev: KeyboardEvent, action: KeyAction): boolean {
  const combo = comboOf(ev);
  if (!combo || !bindingsOf(action).includes(combo)) return false;
  if (isTyping(ev.target) && !hasCommandModifier(combo) && !/(^|\+)F\d{1,2}$/.test(combo)) return false;
  return true;
}

export function keyActionOf<A extends KeyAction>(ev: KeyboardEvent, actions: readonly A[]): A | null {
  return actions.find((a) => matchesKey(ev, a)) ?? null;
}

const KEY_LABELS: Record<string, string> = {
  ArrowUp: "↑",
  ArrowDown: "↓",
  ArrowLeft: "←",
  ArrowRight: "→",
  Escape: "Esc",
  PageUp: "Page Up",
  PageDown: "Page Down",
  Delete: "Del",
  Backspace: "⌫",
  Enter: "Enter",
  ContextMenu: "Menu",
};

export function comboLabel(combo: string): string {
  const parts = combo.split("+");
  if (combo.endsWith("++")) parts.splice(parts.length - 2, 2, "+");
  return parts.map((p) => KEY_LABELS[p] ?? p).join(" + ");
}

export function shortcutOf(action: KeyAction): string | null {
  const combo = bindingsOf(action)[0];
  return combo ? comboLabel(combo) : null;
}

export function withShortcut(label: string, action: KeyAction): string {
  const combo = shortcutOf(action);
  return combo ? `${label} (${combo})` : label;
}

export function conflictOf(action: KeyAction, combo: string): KeyAction | null {
  const group = KEY_ACTIONS[action].group;
  return ALL_KEY_ACTIONS.find((other) => other !== action && KEY_ACTIONS[other].group === group && bindingsOf(other).includes(combo)) ?? null;
}

function save(next: Record<string, string[]>): void {
  void store.patchSettings({ key_bindings: next });
}

export function setBindings(changes: Partial<Record<KeyAction, readonly string[]>>): void {
  const next: Record<string, string[]> = { ...store.state.settings.key_bindings };
  for (const [action, keys] of Object.entries(changes) as [KeyAction, readonly string[]][]) {
    const defaults = KEY_ACTIONS[action].defaults as readonly string[];
    if (keys.length === defaults.length && keys.every((k, i) => k === defaults[i])) delete next[action];
    else next[action] = [...keys];
  }
  save(next);
}

export function resetBindings(action?: KeyAction): void {
  if (!action) return save({});
  const next: Record<string, string[]> = { ...store.state.settings.key_bindings };
  delete next[action];
  save(next);
}
