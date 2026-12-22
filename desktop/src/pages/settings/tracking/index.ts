import type { AppSettings, Tracker } from "../../../api/bindings";
import { skeletonLines } from "../../../components/skeleton";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { whileConnected } from "../../../utils/lifecycle";
import { trackerLogo } from "../../manga/tracking/tracker-logo";
import { preferenceButton, switchSetting, syncWithSettings } from "../../../components/settings-form";
import { credentialsDialog, logoutDialog } from "./components/tracking-dialogs";
import { SettingsTrackingViewModel, type TrackersState } from "./view-model";
import { connectionErrorState } from "../../../components/connection-error";

function trackerRow(vm: SettingsTrackingViewModel, tracker: Tracker): HTMLElement {
  const loggedIn = tracker.is_logged_in && !tracker.is_token_expired;
  const subtitle = loggedIn ? t("Logged in. Click to log out") : tracker.is_logged_in ? t("Session expired. Click to log in again") : t("Not logged in. Click to log in");
  const onClick = () => (loggedIn ? logoutDialog(tracker.name, () => void vm.logout(tracker)) : void vm.login(tracker));
  return preferenceButton(tracker.name, subtitle, onClick, trackerLogo(tracker.icon, tracker.name, 36)).node;
}

function trackersContent(vm: SettingsTrackingViewModel, state: TrackersState): HTMLElement[] {
  switch (state.kind) {
    case "loading":
      return [skeletonLines(4)];
    case "failed": {
      return [connectionErrorState(state.error, () => vm.loadTrackers())];
    }
    case "loaded":
      if (state.trackers.length === 0) return [el("p", { class: "muted" }, t("This server has no trackers"))];
      return state.trackers.map((tracker) => trackerRow(vm, tracker));
  }
}

function discordRows() {
  const enabled = (s: AppSettings) => s.discord_enabled;
  return [
    switchSetting(t("Discord Rich Presence"), "discord_enabled", {
      hint: (s) => (s.incognito ? t("Paused: nothing is shared while incognito mode is on") : t("Show what you're reading on your Discord profile")),
    }),
    switchSetting(t("Show chapter"), "discord_show_chapter", { enabled }),
    switchSetting(t("Show reading time"), "discord_show_timestamp", { enabled }),
    switchSetting(t("Show cover"), "discord_show_cover", {
      enabled,
      hint: t("Looks the title up on AniList; shows the app icon when there's no match"),
    }),
  ];
}

export function renderTrackingSettingsPage(host: HTMLElement): void {
  const vm = new SettingsTrackingViewModel();
  const list = el("div", { class: "tracker-list" });
  const trackers = el(
    "section",
    { class: "settings-card" },
    el("h2", {}, t("Trackers")),
    el("p", { class: "setting-hint" }, t("Tracker logins live on the server and are shared by every client connected to it.")),
    list,
  );
  const discordList = discordRows();
  const discord = el(
    "section",
    { class: "settings-card" },
    el("h2", {}, t("Discord")),
    el("p", { class: "setting-hint" }, t("Shown through the Discord app on this computer while it's running")),
    el("div", { class: "settings-stack" }, ...discordList.map((row) => row.node)),
  );
  let closeCredentials: (() => void) | null = null;
  whileConnected(
    host,
    () => {
      vm.dispose();
      closeCredentials?.();
    },
    vm.trackers.collect((state) => list.replaceChildren(...trackersContent(vm, state))),
    syncWithSettings(discordList),
    vm.credentialsFor.collect((tracker) => {
      closeCredentials?.();
      closeCredentials = tracker
        ? credentialsDialog(
            tracker.name,
            () => vm.dismissCredentials(),
            (username, password) => void vm.loginCredentials(tracker, username, password),
          )
        : null;
    }),
  );
  host.append(toolbar({ title: t("Tracking Settings"), back: true }).root, el("div", { class: "page-scroll" }, el("div", { class: "settings-form" }, trackers, discord)));
}
