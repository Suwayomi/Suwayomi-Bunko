import { open } from "@tauri-apps/plugin-dialog";
import { openDialog } from "../../../components/dialog";
import { preferenceButton } from "../../../components/settings-form";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { whileConnected } from "../../../utils/lifecycle";
import { SettingsBackupViewModel, type Status } from "./view-model";

function statusIcon(status: Status): Element | null {
  switch (status.kind) {
    case "InProgress": {
      const ring = el("span", { class: `ring small${status.progress == null ? " waiting" : ""}`, role: "progressbar" });
      if (status.progress != null) {
        ring.style.setProperty("--p", String(status.progress));
        ring.setAttribute("aria-valuenow", String(Math.round(status.progress * 100)));
      }
      return ring;
    }
    case "Success":
      return icon("check", "backup-status");
    case "Error":
      return icon("warning", "backup-status error");
    case "Nothing":
      return null;
  }
}

function preferenceFile(title: string, subtitle: string, onClick: () => void): { root: HTMLButtonElement; draw: (status: Status) => void } {
  const row = preferenceButton(title, subtitle, onClick);
  const draw = (status: Status) => {
    row.setEnabled(status.kind !== "InProgress");
    const node = statusIcon(status);
    row.end.replaceChildren(...(node ? [node] : []));
  };
  return { root: row.node, draw };
}

function missingSourcesDialog(vm: SettingsBackupViewModel, file: string, missingSources: string[]): void {
  openDialog({
    title: t("Missing sources:"),
    body: [el("ul", { class: "missing-sources" }, ...missingSources.map((source) => el("li", {}, source)))],
    confirm: { label: t("OK"), onClick: () => void vm.restoreBackup(file) },
    dismissText: t("Cancel"),
    onDismiss: () => vm.stopRestore(),
  });
}

export function renderBackupSettingsPage(host: HTMLElement): void {
  const vm = new SettingsBackupViewModel();
  vm.onMissingSources = (file, sources) => missingSourcesDialog(vm, file, sources);
  const restore = preferenceFile(t("Restore Backup"), t("Restore a backup to your library"), async () => {
    const file = await open({ multiple: false, directory: false, filters: [{ name: t("Backup"), extensions: ["tachibk", "gz"] }] });
    if (typeof file === "string") void vm.restoreFile(file);
  });
  const create = preferenceFile(t("Create Backup"), t("Create a backup from your library"), () => void vm.exportBackup());
  whileConnected(host, vm.restoreStatus.collect(restore.draw), vm.creatingStatus.collect(create.draw), () => vm.dispose());
  host.append(
    toolbar({ title: t("Backup Settings"), back: true }).root,
    el("div", { class: "page-scroll" }, el("div", { class: "settings-form" }, el("section", { class: "settings-card" }, restore.root, create.root))),
  );
}
