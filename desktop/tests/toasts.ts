import type { Toast } from "../src/api/bindings";

export const ACTION_TOAST_MS = 0;

export const toasts: Toast[] = [];

export function showToast(toast: Toast): void {
  toasts.push(toast);
}
