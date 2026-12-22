import {
  SUWAYOMI_COUNTS,
  SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS,
  SUWAYOMI_PORTS,
  SUWAYOMI_SOURCES_IN_PARALLEL,
  type AuthMode, type HostSettings, type SetSettingsInput, type Settings } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { openDialog } from "../../components/dialog";
import { secretField, textField, type Accepts } from "../../components/setting-fields";
import { choicePreference, settingRow, switchPreference, type Synced } from "../../components/settings-form";
import { t, N_ } from "../../i18n";
import { el } from "../../utils/dom";
import { icon } from "../../utils/icons";
import { StateFlow } from "../../utils/state-flow";
import { errorToast } from "../../components/connection-error";
import type { Choices } from "../../utils/choices";
import { hoursFrom, wholeIn, type WholeRange } from "../../utils/setting-range";

const AUTH_MODE_CHOICES: Choices<AuthMode> = [
  ["NONE", N_("No auth")],
  ["BASIC_AUTH", N_("Basic auth")],
  ["SIMPLE_LOGIN", N_("Simple auth")],
  ["UI_LOGIN", N_("UI login")],
];

const SOCKS_VERSION_CHOICES: Choices<number> = [
  [4, "SOCKS4"],
  [5, "SOCKS5"],
];

const REPO_REGEX = /^https:\/\/(?:www\.|raw\.)?(github|githubusercontent)\.com\/([^/]+)\/([^/]+)(?:(?:\/tree|\/blob)?\/([^/\n]*))?(?:\/([^/\n]*\.json)?)?$/;

function intOrNull(text: string): number | null {
  const trimmed = text.trim();
  return /^[+-]?\d+$/.test(trimmed) ? Number(trimmed) : null;
}

function parseBackupTime(value: string): string {
  const parts = value.trim().split(":");
  if (parts.length !== 2) return "00:00";
  const hour = intOrNull(parts[0]);
  const minute = intOrNull(parts[1]);
  if (hour === null || minute === null || hour < 0 || hour > 23 || minute < 0 || minute > 59) return "00:00";
  return `${String(hour).padStart(2, "0")}:${String(minute).padStart(2, "0")}`;
}

function saveFailed(err: unknown): void {
  errorToast(err, t("Couldn't save the setting"));
}

export class ServerSettings {
  readonly settings: StateFlow<HostSettings>;

  constructor(initial: HostSettings) {
    this.settings = new StateFlow(initial);
  }

  pending = 0;

  async set(input: SetSettingsInput): Promise<void> {
    this.pending++;
    try {
      this.settings.value = await ipc.setServerSettings(input);
    } catch (err) {
      saveFailed(err);
      this.settings.value = { ...this.settings.value };
    } finally {
      this.pending--;
    }
  }
}

type Row = Synced<HostSettings>;

function textRow(
  label: string,
  read: (s: Settings) => string,
  write: (value: string) => SetSettingsInput,
  vm: ServerSettings,
  opts: { hint?: (value: string) => string; enabled?: (s: Settings) => boolean; numeric?: boolean; accepts?: Accepts } = {},
): Row {
  const enabled = opts.enabled;
  return textField<HostSettings, SetSettingsInput>(label, (s) => read(s.settings), write, vm, { ...opts, enabled: enabled && ((s) => enabled(s.settings)) });
}

function wholeNumbers(range: WholeRange): Accepts {
  const [least, most] = range;
  const text =
    most === SUWAYOMI_COUNTS[1]
      ? t("A whole number, {least} or more", { least: String(least) })
      : t("A whole number from {least} to {most}", { least: String(least), most: String(most) });
  return { valid: (value) => wholeIn(value, range) !== null, range: text };
}

function wholeRow(
  label: string,
  read: (s: Settings) => number,
  write: (value: number) => SetSettingsInput,
  range: WholeRange,
  vm: ServerSettings,
  opts: { hint?: (value: string) => string; enabled?: (s: Settings) => boolean } = {},
): Row {
  return textRow(label, (s) => String(read(s)), (v) => write(wholeIn(v, range) ?? read(vm.settings.value.settings)), vm, {
    ...opts,
    numeric: true,
    accepts: wholeNumbers(range),
  });
}

function passwordRow(label: string, isSet: (s: HostSettings) => boolean, write: (value: string) => SetSettingsInput, vm: ServerSettings, enabled: (s: Settings) => boolean): Row {
  return secretField<HostSettings, SetSettingsInput>(label, isSet, write, vm, (s) => enabled(s.settings));
}

function switchRow(label: string, hint: string | null, read: (s: Settings) => boolean, write: (value: boolean) => SetSettingsInput, vm: ServerSettings): Row {
  const row = switchPreference(label, false, (v) => void vm.set(write(v)), { hint });
  return { node: row.node, sync: (s) => (row.control.checked = read(s.settings)) };
}

function choiceRow<T extends string | number>(
  label: string,
  hint: string | null,
  choices: Choices<T>,
  read: (s: Settings) => T,
  write: (value: T) => SetSettingsInput,
  vm: ServerSettings,
  opts: { raw?: boolean; enabled?: (s: Settings) => boolean } = {},
): Row {
  const row = choicePreference(label, choices[0][0], choices, (v) => void vm.set(write(v)), { hint, raw: opts.raw });
  return {
    node: row.node,
    sync(s) {
      row.set(read(s.settings));
      row.setEnabled(opts.enabled?.(s.settings) ?? true);
    },
  };
}

function backupTimeRow(vm: ServerSettings): Row {
  const label = t("Backup time");
  const input = el("input", { class: "input setting-input time", type: "time", "aria-label": label }) as HTMLInputElement;
  input.addEventListener("change", () => {
    if (input.value) void vm.set({ backup_time: parseBackupTime(input.value) });
  });
  const row = settingRow(label, t("When to run the automatic backup"), input);
  return { node: row.node, sync: (s) => (input.value = parseBackupTime(s.settings.backup_time)) };
}

function openExtensionReposDialog(current: string[], onSetRepos: (repos: string[]) => void): void {
  const repos = [...current];
  const field = el("input", { class: "input", type: "text", "aria-label": t("Extension repos"), spellcheck: false, autocomplete: "off" }) as HTMLInputElement;
  const add = el("button", { class: "icon-btn", type: "button", title: t("Add"), disabled: true }, icon("add")) as HTMLButtonElement;
  const list = el("div", { class: "repo-list" });
  const matches = () => REPO_REGEX.test(field.value);
  const drawList = () =>
    list.replaceChildren(
      ...repos.map((repo, i) =>
        el(
          "div",
          { class: "repo-row" },
          el("span", { class: "repo-url" }, repo),
          el("button", { class: "icon-btn", type: "button", title: t("Delete"), onClick: () => (repos.splice(i, 1), drawList()) }, icon("trash")),
        ),
      ),
    );
  const addRepo = () => {
    if (!matches()) return;
    repos.push(field.value);
    field.value = "";
    field.classList.remove("error");
    add.disabled = true;
    drawList();
  };
  field.addEventListener("input", () => {
    add.disabled = !matches();
    field.classList.toggle("error", field.value.trim() !== "" && !matches());
  });
  field.addEventListener("keydown", (ev) => {
    if (ev.key !== "Enter") return;
    ev.preventDefault();
    addRepo();
  });
  add.addEventListener("click", addRepo);
  drawList();
  openDialog({
    title: t("Extension repos"),
    body: [el("div", { class: "input-row" }, field, add), list],
    confirm: { label: t("Ok"), onClick: () => onSetRepos(repos) },
    dismissText: t("Cancel"),
  });
  field.focus();
}

function extensionReposRow(vm: ServerSettings): Row {
  let repos: string[] = [];
  const row = settingRow(
    t("Extension repos"),
    t("Configure your extension repos to allow extensions to be found"),
    el("button", { class: "btn btn-tonal", type: "button", onClick: () => openExtensionReposDialog(repos, (next) => void vm.set({ extension_repos: next })) }, t("Edit")),
  );
  return { node: row.node, sync: (s) => (repos = s.settings.extension_repos) };
}

export function serverSettingsItems(vm: ServerSettings): { nodes: HTMLElement[]; dispose: () => void } {
  const socks = (s: Settings) => s.socks_proxy_enabled;
  const auth = (s: Settings) => s.auth_mode !== "NONE";
  const flare = (s: Settings) => s.flare_solverr_enabled;
  const rows: Row[] = [
    textRow(t("Server IP"), (s) => s.ip, (v) => ({ ip: v }), vm, { hint: (v) => t("Current server IP: {value}", { value: v }) }),
    wholeRow(t("Server PORT"), (s) => s.port, (port) => ({ port }), SUWAYOMI_PORTS, vm, { hint: (v) => t("Current server PORT: {value}", { value: v }) }),
    extensionReposRow(vm),
    switchRow(t("Server SOCKS Proxy"), null, socks, (v) => ({ socks_proxy_enabled: v }), vm),
    textRow(t("Server SOCKS Proxy HOST"), (s) => s.socks_proxy_host, (v) => ({ socks_proxy_host: v }), vm, { hint: (v) => t("Current Proxy HOST: {value}", { value: v }), enabled: socks }),
    textRow(t("Server SOCKS Proxy PORT"), (s) => s.socks_proxy_port, (v) => ({ socks_proxy_port: v }), vm, { hint: (v) => t("Current Proxy PORT: {value}", { value: v }), enabled: socks }),
    textRow(t("Server SOCKS Proxy username"), (s) => s.socks_proxy_username, (v) => ({ socks_proxy_username: v }), vm, { enabled: socks }),
    passwordRow(t("Server SOCKS Proxy password"), (s) => s.socks_proxy_password_set, (v) => ({ socks_proxy_password: v }), vm, socks),
    choiceRow(t("Server SOCKS Proxy version"), null, SOCKS_VERSION_CHOICES, (s) => s.socks_proxy_version, (v) => ({ socks_proxy_version: v }), vm, { raw: true, enabled: socks }),
    textRow(
      t("Global update interval"),
      (s) => String(s.global_update_interval),
      (v) => ({ global_update_interval: hoursFrom(v, SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS) }),
      vm,
      {
        hint: () => t("Update interval in hours, 0 to disable, values under 6 hours will be ignored"),
        numeric: true,
        accepts: {
          valid: (v) => hoursFrom(v, SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS) !== null,
          range: t("0, or {least} or more", { least: String(SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS) }),
        },
      },
    ),
    switchRow(t("Update manga info"), t("Update manga info alongside manga chapters in the library update"), (s) => s.update_mangas, (v) => ({ update_mangas: v }), vm),
    switchRow(t("Exclude completed"), t("Exclude completed manga from library update"), (s) => s.exclude_completed, (v) => ({ exclude_completed: v }), vm),
    switchRow(t("Exclude unread"), t("Exclude manga with unread chapters from library update"), (s) => s.exclude_unread_chapters, (v) => ({ exclude_unread_chapters: v }), vm),
    switchRow(t("Exclude not started"), t("Exclude manga with no read chapters from library update"), (s) => s.exclude_not_started, (v) => ({ exclude_not_started: v }), vm),
    wholeRow(t("Max sources in parallel"), (s) => s.max_sources_in_parallel, (n) => ({ max_sources_in_parallel: n }), SUWAYOMI_SOURCES_IN_PARALLEL, vm, {
      hint: () => t("How many sources can be updated or downloaded in parallel"),
    }),
    switchRow(t("Download as CBZ"), t("Download chapters into CBZ archives"), (s) => s.download_as_cbz, (v) => ({ download_as_cbz: v }), vm),
    switchRow(t("Download new chapters"), null, (s) => s.auto_download_new_chapters, (v) => ({ auto_download_new_chapters: v }), vm),
    wholeRow(t("Chapter download limit"), (s) => s.auto_download_new_chapters_limit, (n) => ({ auto_download_new_chapters_limit: n }), SUWAYOMI_COUNTS, vm, {
      hint: () => t("Limit the amount of new chapters that are going to get downloaded"),
    }),
    switchRow(t("Ignore entries with unread chapters"), null, (s) => s.exclude_entry_with_unread_chapters, (v) => ({ exclude_entry_with_unread_chapters: v }), vm),
    switchRow(t("Server debug logs"), t("Output debug logs from the server to Bunko"), (s) => s.debug_logs_enabled, (v) => ({ debug_logs_enabled: v }), vm),
    switchRow(t("Server system tray icon"), t("Use the system tray icon to view whether the server is running"), (s) => s.system_tray_enabled, (v) => ({ system_tray_enabled: v }), vm),
    switchRow(
      t("Open Server WebUI on startup"),
      t("Open the WebUI inside your browser on server startup. Requires the WebUI be enabled"),
      (s) => s.initial_open_in_browser_enabled,
      (v) => ({ initial_open_in_browser_enabled: v }),
      vm,
    ),
    wholeRow(t("Backup interval"), (s) => s.backup_interval, (n) => ({ backup_interval: n }), SUWAYOMI_COUNTS, vm, {
      hint: () => t("Automatic backup interval in days, 0 to disable it"),
    }),
    wholeRow(t("Backup TTL"), (s) => s.backup_ttl, (n) => ({ backup_ttl: n }), SUWAYOMI_COUNTS, vm, {
      hint: () => t("How long to keep a specific backup, in days, 0 to disable"),
    }),
    backupTimeRow(vm),
    choiceRow(t("Auth mode"), t("Use authentication to protect your library, requires username and password"), AUTH_MODE_CHOICES, (s) => s.auth_mode, (v) => ({ auth_mode: v }), vm),
    textRow(t("Auth username"), (s) => s.auth_username, (v) => ({ auth_username: v }), vm, { enabled: auth }),
    passwordRow(t("Auth password"), (s) => s.auth_password_set, (v) => ({ auth_password: v }), vm, auth),
    switchRow(t("FlareSolverr enabled"), t("Use a FlareSolverr instance to bypass Cloudflare. Manual setup required"), flare, (v) => ({ flare_solverr_enabled: v }), vm),
    textRow(t("FlareSolverr server url"), (s) => s.flare_solverr_url, (v) => ({ flare_solverr_url: v }), vm, { enabled: flare }),
    wholeRow(t("FlareSolverr request timeout"), (s) => s.flare_solverr_timeout, (n) => ({ flare_solverr_timeout: n }), SUWAYOMI_COUNTS, vm, { enabled: flare }),
    textRow(t("FlareSolverr session name"), (s) => s.flare_solverr_session_name, (v) => ({ flare_solverr_session_name: v }), vm, { enabled: flare }),
    wholeRow(t("FlareSolverr session TTL"), (s) => s.flare_solverr_session_ttl, (n) => ({ flare_solverr_session_ttl: n }), SUWAYOMI_COUNTS, vm, { enabled: flare }),
  ];
  const sync = (s: HostSettings) => rows.forEach((row) => row.sync(s));
  sync(vm.settings.value);
  return { nodes: rows.map((r) => r.node), dispose: vm.settings.subscribe(sync) };
}
