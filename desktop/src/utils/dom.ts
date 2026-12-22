import { uiLocale } from "../i18n";
export type Child = Node | string | number | null | undefined | false;
type Props = Record<string, unknown> | null | undefined;

const BOOLEAN_PROPS = new Set([
  "selected",
  "checked",
  "disabled",
  "hidden",
  "multiple",
  "readOnly",
  "draggable",
]);
const PROPERTY_PROPS = new Set(["value", "className", "textContent"]);

function applyStyleText(node: HTMLElement, css: string): void {
  for (const decl of css.split(";")) {
    const idx = decl.indexOf(":");
    if (idx <= 0) continue;
    const name = decl.slice(0, idx).trim();
    const value = decl.slice(idx + 1).trim();
    if (name) node.style.setProperty(name, value);
  }
}

export function el<K extends keyof HTMLElementTagNameMap>(
  tag: K,
  props?: Props,
  ...children: Child[]
): HTMLElementTagNameMap[K];
export function el(tag: string, props?: Props, ...children: Child[]): HTMLElement;
export function el(tag: string, props?: Props, ...children: Child[]): HTMLElement {
  const node = document.createElement(tag);

  if (props) {
    for (const [key, value] of Object.entries(props)) {
      if (value === undefined || value === null) continue;

      if (key.length > 2 && key.startsWith("on") && typeof value === "function") {
        node.addEventListener(key.slice(2).toLowerCase(), value as EventListener);
      } else if (key === "class") {
        node.className = String(value);
      } else if (key === "style") {
        applyStyleText(node, String(value));
      } else if (BOOLEAN_PROPS.has(key)) {
        (node as unknown as Record<string, unknown>)[key] = Boolean(value);
      } else if (PROPERTY_PROPS.has(key)) {
        (node as unknown as Record<string, unknown>)[key] = String(value);
      } else if (value === false) {
        continue;
      } else {
        node.setAttribute(key, value === true ? "" : String(value));
      }
    }
  }

  appendChildren(node, children);
  return node;
}

function appendChildren(parent: HTMLElement, children: Child[]): void {
  for (const child of children) {
    if (child === null || child === undefined || child === false) continue;
    if (typeof child === "string" || typeof child === "number") {
      parent.appendChild(document.createTextNode(String(child)));
    } else {
      parent.appendChild(child);
    }
  }
}

export function clear(node: Element): void {
  node.replaceChildren();
}

export function releaseImages(root: Element): void {
  const imgs = root instanceof HTMLImageElement ? [root] : root.querySelectorAll("img");
  for (const img of imgs) img.removeAttribute("src");
}

export function reflow(node: HTMLElement): void {
  void node.offsetWidth;
}

export function setText(node: HTMLElement, text: string): void {
  if (node.textContent !== text) node.textContent = text;
}

export function isoDay(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

const SI_UNITS = ["B", "kB", "MB", "GB", "TB", "PB", "EB"];

const roundedSize = (value: number) => (value < 9.95 ? value : Math.round(value));

export function bytesIntoHumanReadable(bytes: number, locale: string = uiLocale()): string {
  const sign = bytes < 0 ? "-" : "";
  let value = Math.abs(bytes);
  let unit = 0;
  while (unit < SI_UNITS.length - 1 && roundedSize(value) >= 1000) {
    value /= 1000;
    unit++;
  }
  const number =
    unit > 0 && value < 9.95
      ? new Intl.NumberFormat(locale, { minimumFractionDigits: 1, maximumFractionDigits: 1, useGrouping: false }).format(value)
      : String(Math.round(value));
  return `${sign}${number} ${SI_UNITS[unit]}`;
}
