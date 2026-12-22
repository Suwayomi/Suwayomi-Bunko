import { Channel } from "@tauri-apps/api/core";
import { save } from "@tauri-apps/plugin-dialog";
import type { RestoreStatus } from "../../../api/bindings";
import { errorMessage, ipc } from "../../../api/ipc";
import { showToast } from "../../../components/toast";
import { t } from "../../../i18n";
import { StateFlow } from "../../../utils/state-flow";
import { errorToast } from "../../../components/connection-error";

export type Status = { kind: "Nothing" } | { kind: "InProgress"; progress: number | null } | { kind: "Success" } | { kind: "Error" };

const NOTHING: Status = { kind: "Nothing" };
const inProgress = (progress: number | null): Status => ({ kind: "InProgress", progress });

function toStatus(status: RestoreStatus): Status {
  switch (status.state) {
    case "IDLE":
    case "SUCCESS":
      return { kind: "Success" };
    case "FAILURE":
    case "UNKNOWN":
      return { kind: "Error" };
    case "RESTORING_CATEGORIES":
      return inProgress(0.01);
    case "RESTORING_SETTINGS":
      return inProgress(0.02);
    case "RESTORING_MANGA":
      return inProgress(status.total > 0 ? Math.min(Math.max(status.completed / status.total, 0), 0.99) : 0);
    case "RESTORING_META":
      return inProgress(1);
  }
}


const restoreStatus = new StateFlow<Status>(NOTHING);

export class SettingsBackupViewModel {
  readonly restoreStatus = restoreStatus;
  readonly creatingStatus = new StateFlow<Status>(NOTHING);
  onMissingSources: (file: string, missingSources: string[]) => void = () => {};

  dispose(): void {
    if (this.restoreStatus.value.kind !== "InProgress") this.restoreStatus.value = NOTHING;
  }

  async restoreFile(file: string): Promise<void> {
    if (this.restoreStatus.value.kind === "InProgress") return;
    this.restoreStatus.value = inProgress(null);
    try {
      const { missing_sources } = await ipc.validateBackup(file);
      this.restoreStatus.value = NOTHING;
      if (missing_sources.length === 0) await this.restoreBackup(file);
      else this.onMissingSources(file, missing_sources);
    } catch (err) {
      errorToast(err);
      this.restoreStatus.value = { kind: "Error" };
    }
  }

  async restoreBackup(file: string): Promise<void> {
    if (this.restoreStatus.value.kind === "InProgress") return;
    this.restoreStatus.value = inProgress(null);
    const channel = new Channel<RestoreStatus>();
    channel.onmessage = (status) => (this.restoreStatus.value = toStatus(status));
    try {
      this.restoreStatus.value = toStatus(await ipc.restoreBackup(file, channel));
    } catch (err) {
      errorToast(err);
      this.restoreStatus.value = { kind: "Error" };
    }
  }

  stopRestore(): void {
    if (this.restoreStatus.value.kind === "InProgress") return;
    this.restoreStatus.value = { kind: "Error" };
  }

  async exportBackup(): Promise<void> {
    this.creatingStatus.value = inProgress(null);
    const channel = new Channel<number | null>();
    channel.onmessage = (progress) => (this.creatingStatus.value = inProgress(progress));
    let fileName: string;
    try {
      fileName = await ipc.exportBackup(channel);
    } catch (err) {
      errorToast(err);
      this.creatingStatus.value = { kind: "Error" };
      return;
    }
    const target = await save({ defaultPath: fileName, filters: [{ name: t("Backup"), extensions: ["tachibk"] }] }).catch(() => null);
    if (!target) {
      void ipc.discardBackup();
      this.creatingStatus.value = NOTHING;
      return;
    }
    try {
      await ipc.saveBackup(target);
      this.creatingStatus.value = { kind: "Success" };
    } catch (err) {
      showToast({ title: t("Couldn't save the backup"), detail: errorMessage(err), ok: false });
      this.creatingStatus.value = { kind: "Error" };
    }
  }
}
