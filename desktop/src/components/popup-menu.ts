import { el } from "../utils/dom";

export type MenuItem = [label: string, onClick: () => void, checked?: boolean];

interface PopupMenuOptions {
  above?: boolean;
}

function menuItem([label, onClick, checked]: MenuItem, close: () => void): HTMLElement {
  const radio = checked !== undefined;
  return el(
    "button",
    {
      class: "menu-item",
      role: radio ? "menuitemradio" : "menuitem",
      "aria-checked": radio ? String(checked) : null,
      onClick: (ev: MouseEvent) => {
        ev.stopPropagation();
        close();
        onClick();
      },
    },
    radio ? el("span", { class: `radio-dot${checked ? " on" : ""}` }) : null,
    label,
  );
}

function moveFocus(menu: HTMLElement, key: string): boolean {
  const items = Array.from(menu.querySelectorAll<HTMLElement>(".menu-item"));
  if (items.length === 0) return false;
  const at = items.indexOf(document.activeElement as HTMLElement);
  const last = items.length - 1;
  const next = key === "ArrowDown" ? (at + 1) % items.length : key === "ArrowUp" ? (at <= 0 ? last : at - 1) : key === "Home" ? 0 : key === "End" ? last : -1;
  if (next < 0) return false;
  items[next].focus();
  return true;
}

export function popupMenu(button: HTMLButtonElement, items: () => MenuItem[], opts: PopupMenuOptions = {}): { anchor: HTMLElement; open: () => void } {
  const anchor = el("div", { class: "menu-anchor" });
  const menu = el("div", { class: `popup-menu${opts.above ? "" : " drop-down"}`, role: "menu", hidden: true });
  let watching: AbortController | null = null;
  const close = () => {
    menu.hidden = true;
    watching?.abort();
    watching = null;
  };
  const open = () => {
    menu.replaceChildren(...items().map((item) => menuItem(item, close)));
    menu.hidden = false;
    watching?.abort();
    watching = new AbortController();
    document.addEventListener(
      "pointerdown",
      (ev) => {
        if (!anchor.isConnected || !anchor.contains(ev.target as Node)) close();
      },
      { capture: true, signal: watching.signal },
    );
    (menu.querySelector<HTMLElement>('[aria-checked="true"]') ?? (menu.firstElementChild as HTMLElement | null))?.focus();
  };
  menu.addEventListener("keydown", (ev) => {
    if (ev.key === "Escape") {
      ev.stopPropagation();
      close();
      button.focus();
    } else if (ev.key === "Tab") {
      close();
    } else if (moveFocus(menu, ev.key)) {
      ev.preventDefault();
      ev.stopPropagation();
    }
  });
  menu.addEventListener("click", (ev) => ev.stopPropagation());
  button.setAttribute("aria-haspopup", "menu");
  button.addEventListener("click", (ev) => {
    ev.stopPropagation();
    if (menu.hidden) open();
    else close();
  });
  anchor.append(button, menu);
  return { anchor, open };
}
