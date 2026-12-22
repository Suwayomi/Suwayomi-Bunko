import type { SyncStatus } from "../api/bindings";
import { events, on } from "../api/ipc";
import { tn } from "../i18n";
import { el } from "../utils/dom";

function label(status: SyncStatus): string {
  const n = status.queued;
  if (status.auth_needed) return tn("Sign in again · {n} waiting to sync", "Sign in again · {n} waiting to sync", n);
  if (status.offline) return tn("Offline · {n} waiting to sync", "Offline · {n} waiting to sync", n);
  return tn("Syncing {n}…", "Syncing {n}…", n);
}

export async function mountSyncStatusChip(parent: HTMLElement, initial: SyncStatus): Promise<void> {
  const chip = el("div", { class: "sync-status-chip", role: "status", "aria-live": "polite" });
  parent.append(chip);
  const draw = (status: SyncStatus) => {
    chip.classList.toggle("visible", status.queued > 0);
    if (status.queued > 0) chip.textContent = label(status);
  };
  draw(initial);
  await on(events.syncStatus, draw);
}
