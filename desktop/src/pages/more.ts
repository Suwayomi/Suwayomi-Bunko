import iconUrl from "../../src-tauri/icons/64x64.png";
import largeIconUrl from "../../src-tauri/icons/128x128.png";
import { downloadsExtraInfo } from "../components/downloads-extra-info";
import { textPreference, toggle } from "../components/settings-form";
import { toolbar } from "../components/toolbar";
import { t, N_ } from "../i18n";
import type { PageId } from "../routes";
import { store } from "../state/store";
import { el } from "../utils/dom";
import { icon, type IconName } from "../utils/icons";
import { whileConnected } from "../utils/lifecycle";

interface Row {
  icon: IconName;
  title: string;
  description: string;
  page: PageId;
  extra?: HTMLElement;
}

function row(item: Row): HTMLElement {
  return textPreference({ icon: item.icon, title: t(item.title), subtitle: t(item.description), onClick: () => store.navigate(item.page), extra: item.extra });
}

function group(...children: HTMLElement[]): HTMLElement {
  return el("div", { class: "more-group" }, ...children);
}

export function renderMorePage(host: HTMLElement): void {
  const header = el(
    "button",
    { class: "more-header", onClick: () => store.navigate("settings-server") },
    el("img", { src: iconUrl, srcset: `${largeIconUrl} 2x`, alt: "", class: "more-logo" }),
    el("span", { class: "more-text" }, el("span", { class: "more-title" }, "Bunko"), el("span", { class: "more-desc" }, t("Server connection & settings"))),
    icon("chevronRight"),
  );

  const incognitoSwitch = toggle(t("Incognito mode"), store.state.settings.incognito, (value) => void store.patchSettings({ incognito: value }));
  const incognito = textPreference({ icon: "incognito", title: t("Incognito mode"), subtitle: t("Reading doesn't update progress or read status on the server"), control: incognitoSwitch });
  whileConnected(
    host,
    store.select((s) => [s.settings.incognito] as const, (on) => {
      incognitoSwitch.checked = on;
    }),
  );

  const body = el(
    "div",
    { class: "more-list" },
    header,
    group(incognito),
    group(
      row({ icon: "downloadOutline", title: N_("Downloads"), description: N_("Server download queue: progress, order, pause"), page: "downloads", extra: downloadsExtraInfo(host) }),
      row({ icon: "desktopOutline", title: N_("Offline chapters"), description: N_("Chapters saved on this computer for offline reading"), page: "offline" }),
      row({ icon: "queryStats", title: N_("Statistics"), description: N_("Library, chapter and tracking totals"), page: "statistics" }),
    ),
    group(
      row({ icon: "tune", title: N_("General"), description: N_("Start screen, language and date format"), page: "settings-general" }),
      row({ icon: "palette", title: N_("Appearance"), description: N_("Theme, colors and AMOLED mode"), page: "settings-appearance" }),
      row({ icon: "readerMode", title: N_("Reader"), description: N_("Reading modes, direction and navigation"), page: "settings-reader" }),
      row({ icon: "library", title: N_("Library"), description: N_("Display mode, grid size and categories"), page: "settings-library" }),
      row({ icon: "sync", title: N_("Tracking & Discord RPC"), description: N_("MyAnimeList, AniList and Discord"), page: "settings-tracking" }),
      row({ icon: "category", title: N_("Categories"), description: N_("Create, rename and reorder categories"), page: "categories" }),
      row({ icon: "backup", title: N_("Backup & restore"), description: N_("Create and restore server backups"), page: "settings-backup" }),
      row({ icon: "syncOutline", title: N_("Sync"), description: N_("Sync your server with other apps through SyncYomi"), page: "settings-sync" }),
      row({ icon: "keyboard", title: N_("Keyboard shortcuts"), description: N_("Change the keys for every shortcut"), page: "settings-keyboard" }),
      row({ icon: "code", title: N_("Advanced"), description: N_("Update checker and cache"), page: "settings-advanced" }),
    ),
    group(row({ icon: "info", title: N_("About"), description: N_("Version, updates and links"), page: "about" })),
  );
  host.append(toolbar({ title: t("More") }).root, el("div", { class: "page-scroll" }, body));
}
