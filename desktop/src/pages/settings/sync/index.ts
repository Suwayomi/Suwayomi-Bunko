import type { ServerSyncStatus, SyncSettings, SyncSettingsChange } from "../../../api/bindings";
import { connectionErrorState } from "../../../components/connection-error";
import { secretField, textField } from "../../../components/setting-fields";
import { choicePreference, settingRow, settingsSection, switchPreference, type Synced } from "../../../components/settings-form";
import { skeletonLines } from "../../../components/skeleton";
import { toolbar } from "../../../components/toolbar";
import { t, uiLocale } from "../../../i18n";
import type { Choices } from "../../../utils/choices";
import { el } from "../../../utils/dom";
import { whileConnected } from "../../../utils/lifecycle";
import { SettingsSyncViewModel } from "./view-model";

const SYNC_INTERVALS = [0, 30, 60, 180, 360, 720, 1440];

function intervalLabel(minutes: number): string {
  if (minutes === 0) return t("Off");
  return minutes % 60 === 0 ? t("Every {n} h", { n: String(minutes / 60) }) : t("Every {n} min", { n: String(minutes) });
}

function intervalChoices(current: number): Choices<number> {
  return [...new Set([...SYNC_INTERVALS, current])].sort((a, b) => a - b).map((minutes): [number, string] => [minutes, intervalLabel(minutes)]);
}

function statusLabel(status: ServerSyncStatus | null): string {
  const date = status ? new Date(status.end_date ?? status.start_date).toLocaleString(uiLocale(), { dateStyle: "medium", timeStyle: "short" }) : "";
  switch (status?.state) {
    case "Success":
      return t("Last synced {date}", { date });
    case "Error":
      return t("Last sync failed: {reason}", { reason: status.error_message ?? date });
    case "Started":
    case "CreatingBackup":
      return t("Preparing…");
    case "Downloading":
      return t("Downloading…");
    case "Merging":
      return t("Merging…");
    case "Uploading":
      return t("Uploading…");
    case "Restoring":
      return t("Applying changes…");
    default:
      return t("No sync since the server started");
  }
}

type SyncData = "manga" | "chapters" | "categories" | "history" | "tracking";

function dataRow(vm: SettingsSyncViewModel, label: string, key: SyncData): Synced<SyncSettings> {
  const row = switchPreference(label, false, (checked) => void vm.set({ [key]: checked }));
  return {
    node: row.node,
    sync(s) {
      row.control.checked = s[key];
      row.setEnabled(s.enabled);
    },
  };
}

interface SyncForm extends Synced<SyncSettings> {
  showStatus(s: SyncSettings, status: ServerSyncStatus | null): void;
}

function syncForm(vm: SettingsSyncViewModel, settings: SyncSettings): SyncForm {
  const enabled = switchPreference(t("SyncYomi"), settings.enabled, (checked) => void vm.set({ enabled: checked }), { hint: t("Your server syncs its library with a SyncYomi server") });
  const interval = choicePreference(t("Automatic sync"), settings.interval_minutes, intervalChoices(settings.interval_minutes), (minutes) => void vm.set({ interval_minutes: minutes }), { raw: true });
  const isOn = (s: SyncSettings) => s.enabled;
  const server: Array<Synced<SyncSettings>> = [
    { node: enabled.node, sync: (s) => (enabled.control.checked = s.enabled) },
    textField<SyncSettings, SyncSettingsChange>(t("SyncYomi address"), (s) => s.host, (host) => ({ host }), vm, { enabled: isOn }),
    secretField<SyncSettings, SyncSettingsChange>(t("API key"), (s) => s.api_key_set, (api_key) => ({ api_key }), vm, isOn),
    {
      node: interval.node,
      sync(s) {
        interval.setChoices(intervalChoices(s.interval_minutes));
        interval.set(s.interval_minutes);
        interval.setEnabled(s.enabled);
      },
    },
  ];
  const data = [
    dataRow(vm, t("Library entries"), "manga"),
    dataRow(vm, t("Chapters"), "chapters"),
    dataRow(vm, t("Categories"), "categories"),
    dataRow(vm, t("History"), "history"),
    dataRow(vm, t("Tracking"), "tracking"),
  ];
  const now = settingRow(t("Sync now"), null, el("button", { class: "btn btn-tonal", onClick: () => void vm.sync() }, t("Sync")));
  return {
    node: el("div", { class: "settings-form" }, settingsSection(t("SyncYomi"), ...server), settingsSection(t("What to sync"), ...data), settingsSection(t("Status"), now)),
    sync(s) {
      for (const row of [...server, ...data]) row.sync(s);
    },
    showStatus(s, status) {
      const ready = s.enabled && s.host.trim() !== "" && s.api_key_set;
      now.setHint(ready ? statusLabel(status) : t("Turn on SyncYomi and set its address and API key first"));
      now.setEnabled(ready && !status?.running);
    },
  };
}

export function renderSyncSettingsPage(host: HTMLElement): void {
  const vm = new SettingsSyncViewModel();
  const page = el("div", { class: "page-scroll" });
  let form: SyncForm | null = null;
  const drawStatus = () => {
    const state = vm.state.value;
    if (state.kind === "loaded") form?.showStatus(state.settings, vm.status.value);
  };
  const draw = () => {
    const state = vm.state.value;
    if (state.kind !== "loaded") {
      form = null;
      page.replaceChildren(state.kind === "loading" ? el("div", { class: "settings-form" }, skeletonLines(6)) : connectionErrorState(state.error, () => vm.load()));
      return;
    }
    if (!form) {
      form = syncForm(vm, state.settings);
      page.replaceChildren(form.node);
    }
    form.sync(state.settings);
    drawStatus();
  };
  host.append(toolbar({ title: t("Sync Settings"), back: true }).root, page);
  whileConnected(host, () => vm.dispose(), vm.state.collect(draw), vm.status.subscribe(drawStatus));
}
