import { t } from "../i18n";
import { isTyping, matchesKey } from "../state/key-bindings";
import { store } from "../state/store";
import { el } from "../utils/dom";
import { icon } from "../utils/icons";
import { onWindow, whileConnected } from "../utils/lifecycle";
import { actionButton, type ToolbarAction } from "./toolbar";

export class SelectionModel {
  private current: ReadonlySet<number> = new Set();
  private anchor: number | null = null;

  private readonly shown: () => readonly number[];
  private readonly onChange: () => void;
  constructor(
    shown: () => readonly number[],
    onChange: () => void,
  ) {
    this.shown = shown;
    this.onChange = onChange;
  }

  get ids(): ReadonlySet<number> {
    return this.current;
  }

  get size(): number {
    return this.current.size;
  }

  get active(): boolean {
    return this.current.size > 0;
  }

  has(id: number): boolean {
    return this.current.has(id);
  }

  private set(next: ReadonlySet<number>, anchor: number | null): void {
    this.current = next;
    this.anchor = anchor !== null && next.has(anchor) ? anchor : null;
    this.onChange();
  }

  select(id: number): void {
    this.set(new Set([...this.current, id]), id);
  }

  unselect(id: number): void {
    if (!this.current.has(id)) return;
    const next = new Set(this.current);
    next.delete(id);
    this.set(next, this.anchor);
  }

  toggle(id: number): void {
    if (this.current.has(id)) this.unselect(id);
    else this.select(id);
  }

  extend(id: number): void {
    const ids = this.shown();
    const from = this.anchor === null ? -1 : ids.indexOf(this.anchor);
    const to = ids.indexOf(id);
    if (from < 0 || to < 0) return this.select(id);
    this.set(new Set([...this.current, ...ids.slice(Math.min(from, to), Math.max(from, to) + 1)]), id);
  }

  selectAll(): void {
    this.set(new Set(this.shown()), this.anchor);
  }

  invert(): void {
    this.set(new Set(this.shown().filter((id) => !this.current.has(id))), this.anchor);
  }

  clear(): void {
    if (this.current.size > 0) this.set(new Set(), null);
  }

  retain(listed: Iterable<number>): void {
    const keep = new Set(listed);
    if ([...this.current].every((id) => keep.has(id))) return;
    this.current = new Set([...this.current].filter((id) => keep.has(id)));
    if (this.anchor !== null && !this.current.has(this.anchor)) this.anchor = null;
  }

  click(id: number, ev: MouseEvent): boolean {
    if (ev.shiftKey && this.active) this.extend(id);
    else if (this.active || ev.ctrlKey || ev.metaKey) this.toggle(id);
    else return false;
    return true;
  }

  bindKeys(host: HTMLElement): void {
    const onKey = (ev: KeyboardEvent) => {
      if (ev.defaultPrevented || isTyping(ev.target)) return;
      if (matchesKey(ev, "clearSelection") && this.active) {
        ev.preventDefault();
        this.clear();
      } else if (matchesKey(ev, "selectAll") && this.shown().length > 0) {
        ev.preventDefault();
        this.selectAll();
      }
    };
    const stopKeys = onWindow("keydown", onKey);
    whileConnected(
      host,
      stopKeys,
      store.interceptBack(() => this.active && (this.clear(), true)),
    );
  }
}

export function selectionToolbar(selection: SelectionModel, actions?: ToolbarAction[], header: HTMLElement = el("header", { class: "toolbar" })): HTMLElement {
  header.classList.add("action-mode");
  header.replaceChildren(
    el("button", { class: "icon-btn", title: t("Close"), "aria-label": t("Close"), onClick: () => selection.clear() }, icon("close")),
    el("div", { class: "toolbar-heading" }, el("h1", { class: "toolbar-title" }, String(selection.size))),
    el(
      "div",
      { class: "toolbar-actions" },
      ...[
        { icon: "selectAll", label: t("Select all"), shortcut: "selectAll", onClick: () => selection.selectAll() } satisfies ToolbarAction,
        ...(actions ?? [{ icon: "flipToBack", label: t("Select inverse"), onClick: () => selection.invert() } satisfies ToolbarAction]),
      ].map(actionButton),
    ),
  );
  return header;
}
