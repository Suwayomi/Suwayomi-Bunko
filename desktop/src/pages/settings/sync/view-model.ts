import type { ServerSyncStatus, SyncSettings, SyncSettingsChange } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { errorToast } from "../../../components/connection-error";
import type { Saves } from "../../../components/setting-fields";
import { showToast } from "../../../components/toast";
import { t } from "../../../i18n";
import { sameValues } from "../../../utils/same";
import { StateFlow } from "../../../utils/state-flow";

export type SyncState = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; settings: SyncSettings };

const RUNNING_WAIT_MS = 1_000;
const IDLE_WAIT_MS = 10_000;
const LAST_SYNC_LIMIT_MS = 5_000;
const GRACE_LOOKS = 5;
const STARTING: ServerSyncStatus = { state: "Started", running: true, start_date: 0, end_date: null, error_message: null };

const wait = (ms: number) => new Promise((resolve) => window.setTimeout(resolve, ms));

async function waitUntilShown(ms: number): Promise<void> {
  await wait(ms);
  if (document.visibilityState === "hidden") await new Promise((resolve) => document.addEventListener("visibilitychange", resolve, { once: true }));
}

export class SettingsSyncViewModel implements Saves<SyncSettingsChange> {
  readonly state = new StateFlow<SyncState>({ kind: "loading" });
  readonly status = new StateFlow<ServerSyncStatus | null>(null);
  pending = 0;
  private disposed = false;
  private watching = 0;

  constructor() {
    this.load();
  }

  load(): void {
    this.state.value = { kind: "loading" };
    void ipc.getSyncSettings().then(
      (settings) => {
        if (this.disposed) return;
        this.state.value = { kind: "loaded", settings };
        void this.follow(++this.watching);
      },
      (error) => {
        if (!this.disposed) this.state.value = { kind: "failed", error };
      },
    );
  }

  async set(change: SyncSettingsChange): Promise<void> {
    this.pending++;
    try {
      const settings = await ipc.setSyncSettings(change);
      if (!this.disposed) this.state.value = { kind: "loaded", settings };
    } catch (err) {
      errorToast(err, t("Couldn't save the setting"));
      if (!this.disposed) this.state.value = { ...this.state.value };
    } finally {
      this.pending--;
    }
  }

  async sync(): Promise<void> {
    const last = this.status.value;
    if (last?.running) return;
    const ticket = ++this.watching;
    this.status.value = STARTING;
    const before = await Promise.race([ipc.getSyncStatus().catch(() => last), wait(LAST_SYNC_LIMIT_MS).then(() => last)]);
    let willRun = false;
    try {
      const result = await ipc.startSync();
      if (result === "SyncDisabled") showToast({ title: t("SyncYomi is turned off on the server"), detail: null, ok: false });
      willRun = before?.running ? result === "Success" : result !== "SyncDisabled";
    } catch (err) {
      errorToast(err);
    }
    if (!willRun) this.status.value = before;
    await waitUntilShown(RUNNING_WAIT_MS);
    return this.follow(ticket, before);
  }

  private async follow(ticket: number, before: ServerSyncStatus | null = null): Promise<void> {
    let failures = 0;
    let looks = 0;
    while (ticket === this.watching) {
      try {
        const status = await ipc.getSyncStatus();
        if (ticket !== this.watching) return;
        failures = 0;
        const isOld = this.status.value === STARTING && status?.start_date === before?.start_date && ++looks < GRACE_LOOKS;
        if (!isOld && !sameValues(status, this.status.value)) this.status.value = status;
      } catch {
        failures++;
      }
      const isIdle = failures === 0 && !this.status.value?.running;
      await waitUntilShown(isIdle ? IDLE_WAIT_MS : Math.min(RUNNING_WAIT_MS * 2 ** failures, IDLE_WAIT_MS));
    }
  }

  dispose(): void {
    this.disposed = true;
    this.watching++;
  }
}
