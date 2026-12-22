import type { Toast } from "../api/bindings";
import { el } from "../utils/dom";

interface ToastOptions extends Toast {
  action?: { label: string; onClick: () => void };
  duration?: number;
}

const OK_TOAST_MS = 3500;
const FAILED_TOAST_MS = 6500;
export const ACTION_TOAST_MS = 15000;

let host: HTMLElement | null = null;

export function showToast(toast: ToastOptions): void {
  if (!host || !host.isConnected) {
    host = el("div", { class: "toast-host", role: "status", "aria-live": "polite" });
    document.body.appendChild(host);
  }
  const { action } = toast;
  const key = JSON.stringify([toast.ok, toast.title, toast.detail ?? "", action?.label ?? ""]);
  for (const shown of [...host.children]) if (shown instanceof HTMLElement && shown.dataset.key === key) shown.remove();
  const node = el(
    "div",
    { class: `toast ${toast.ok ? "ok" : "err"}`, "data-key": key },
    el("strong", {}, toast.title),
    toast.detail ? el("span", {}, toast.detail) : null,
    action
      ? el(
          "button",
          {
            class: "btn btn-text toast-action",
            onClick: () => {
              node.remove();
              action.onClick();
            },
          },
          action.label,
        )
      : null,
  );
  host.appendChild(node);
  window.setTimeout(() => node.remove(), toast.duration ?? (toast.ok ? OK_TOAST_MS : FAILED_TOAST_MS));
}
