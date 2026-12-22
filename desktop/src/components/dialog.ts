import { inheritOverlayAccent } from "../utils/accent-scope";
import { el, type Child } from "../utils/dom";
import { pushOverlay } from "./overlay";

interface DialogOptions {
  title?: string;
  body: Child[];
  confirm?: { label: string; onClick: () => void | Promise<void> };
  canConfirm?: () => boolean;
  neutral?: { label: string; onClick: () => void | Promise<void> };
  dismissText?: string;
  dismissible?: boolean;
  dismissOnConfirm?: boolean;
  onDismiss?: () => void;
  class?: string;
}

export function openDialog(opts: DialogOptions): () => void {
  const previous = document.activeElement as HTMLElement | null;
  const dismissible = opts.dismissible ?? true;
  const closesOnConfirm = opts.dismissOnConfirm ?? true;
  let open = true;
  const close = () => {
    if (!open) return;
    open = false;
    release();
    stopAccent();
    root.remove();
    if (previous?.isConnected) previous.focus?.();
  };
  const dismiss = () => {
    if (!open) return;
    close();
    opts.onDismiss?.();
  };
  const press = (action: { onClick: () => void | Promise<void> }) => () => {
    const done = Promise.resolve(action.onClick());
    if (closesOnConfirm) void done.finally(close);
  };
  const { confirm, neutral, canConfirm } = opts;
  const confirmButton = confirm ? el("button", { class: "btn btn-filled", onClick: () => (canConfirm?.() ?? true) && press(confirm)() }, confirm.label) : null;
  const panel = el(
    "div",
    { class: `dialog${opts.class ? ` ${opts.class}` : ""}`, role: "dialog", "aria-modal": "true", "aria-label": opts.title ?? "", tabindex: "-1" },
    opts.title ? el("h2", { class: "dialog-title" }, opts.title) : null,
    el("div", { class: "dialog-body" }, ...opts.body),
    confirm || neutral || (dismissible && opts.dismissText)
      ? el(
          "div",
          { class: "dialog-actions" },
          neutral ? el("button", { class: "btn btn-text dialog-neutral", onClick: press(neutral) }, neutral.label) : null,
          dismissible && opts.dismissText ? el("button", { class: "btn btn-text", onClick: dismiss }, opts.dismissText) : null,
          confirmButton,
        )
      : null,
  );
  if (canConfirm && confirmButton) {
    const sync = () => (confirmButton.disabled = !canConfirm());
    panel.addEventListener("input", sync);
    panel.addEventListener("keydown", (ev) => {
      if (ev.key !== "Enter" || ev.defaultPrevented || !(ev.target instanceof HTMLInputElement)) return;
      ev.preventDefault();
      confirmButton.click();
    });
    sync();
  }
  const root = el("div", { class: "dialog-root" }, el("div", { class: "dialog-scrim", onClick: () => dismissible && dismiss() }), panel);
  const stopAccent = inheritOverlayAccent(root);
  document.body.appendChild(root);
  const release = pushOverlay({ root, panel, onEscape: dismissible ? dismiss : undefined });
  (panel.querySelector("input, button.btn-filled, button") as HTMLElement | null)?.focus();
  return close;
}
