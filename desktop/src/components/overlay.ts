interface Overlay {
  root: HTMLElement;
  panel: HTMLElement;
  onEscape?: () => void;
}

const stack: Overlay[] = [];

export function overlayOpen(): boolean {
  return stack.length > 0;
}

function syncInert(): void {
  const app = document.getElementById("app");
  if (app) app.inert = stack.length > 0;
  stack.forEach((overlay, i) => (overlay.root.inert = i < stack.length - 1));
}

export function pushOverlay(overlay: Overlay): () => void {
  stack.push(overlay);
  syncInert();
  return () => {
    const index = stack.indexOf(overlay);
    if (index < 0) return;
    stack.splice(index, 1);
    overlay.root.inert = true;
    syncInert();
  };
}

export function dismissOverlays(): void {
  for (const overlay of [...stack].reverse()) overlay.onEscape?.();
}

export function overlayBack(): boolean {
  const top = stack.at(-1);
  top?.onEscape?.();
  return !!top;
}

const FOCUSABLE = "button, [href], input, select, textarea, [tabindex]:not([tabindex='-1'])";

function focusables(panel: HTMLElement): HTMLElement[] {
  return Array.from(panel.querySelectorAll<HTMLElement>(FOCUSABLE)).filter(
    (node) => !(node as HTMLButtonElement).disabled && !node.closest("[hidden], [inert]") && node.getClientRects().length > 0,
  );
}

function trapTab(ev: KeyboardEvent, panel: HTMLElement): void {
  const nodes = focusables(panel);
  const active = document.activeElement as HTMLElement | null;
  const inside = !!active && panel.contains(active);
  if (nodes.length === 0) {
    ev.preventDefault();
    panel.focus();
    return;
  }
  const first = nodes[0];
  const last = nodes[nodes.length - 1];
  if (ev.shiftKey && (!inside || active === first || active === panel)) {
    ev.preventDefault();
    last.focus();
  } else if (!ev.shiftKey && (!inside || active === last)) {
    ev.preventDefault();
    first.focus();
  }
}

window.addEventListener("keydown", (ev) => {
  const top = stack.at(-1);
  if (!top) return;
  ev.stopImmediatePropagation();
  if (ev.defaultPrevented) return;
  if (ev.key === "Escape" || ev.key === "Esc") {
    ev.preventDefault();
    top.onEscape?.();
  } else if (ev.key === "Tab" && !ev.ctrlKey && !ev.altKey && !ev.metaKey) {
    trapTab(ev, top.panel);
  }
});
