import { CACHE_LIMITS_MB } from "../../../api/bindings";
import { openDialog } from "../../../components/dialog";
import { choiceSetting, settingRow, settingsSection, switchSetting, syncWithSettings, type SettingRow } from "../../../components/settings-form";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { bytesIntoHumanReadable, el } from "../../../utils/dom";
import { whileConnected } from "../../../utils/lifecycle";
import { SettingsAdvancedViewModel } from "./view-model";

function actionRow(label: string, hint: string, action: string, onClick: () => void): SettingRow {
  return settingRow(label, hint, el("button", { class: "btn btn-tonal", onClick }, action));
}

function cacheLimit(label: string, key: "image_cache_limit_mb" | "chapter_cache_limit_mb") {
  const choices = CACHE_LIMITS_MB.map((mb): [number, string] => [mb, bytesIntoHumanReadable(mb * 1_000_000)]);
  return choiceSetting(label, key, choices, { raw: true, hint: t("The least recently used images are dropped first") });
}

export function renderAdvancedSettingsPage(host: HTMLElement): void {
  const vm = new SettingsAdvancedViewModel();
  const size = (bytes: number | undefined) => ({ size: bytes == null ? "…" : bytesIntoHumanReadable(bytes) });
  const coversHint = (bytes?: number) => t("Temporary copies of covers, loaded again when needed. Used: {size}", size(bytes));
  const pagesHint = (bytes?: number) => t("Temporary copies of pages you opened. Chapters saved to this computer stay. Used: {size}", size(bytes));
  const savedHint = (bytes?: number) => t("Chapters you saved for offline reading, not the cache or the server's downloads. Used: {size}", size(bytes));
  const confirmOffline = () =>
    openDialog({
      title: t("Delete chapters saved to this computer"),
      body: [el("p", {}, t("Delete every chapter you saved to this computer for offline reading? The cache and the chapters downloaded on the server stay."))],
      confirm: { label: t("Delete"), onClick: () => vm.clearOffline() },
      dismissText: t("Cancel"),
    });
  const updates = switchSetting(t("Check for updates"), "update_checker_enabled", { hint: t("Once a week, from GitHub") });
  const imageCache = actionRow(t("Clear image cache"), coversHint(), t("Clear"), () => void vm.clearImageCache());
  const chapterCache = actionRow(t("Clear chapter cache"), pagesHint(), t("Clear"), () => void vm.clearChapterCache());
  const imageLimit = cacheLimit(t("Image cache limit"), "image_cache_limit_mb");
  const chapterLimit = cacheLimit(t("Chapter cache limit"), "chapter_cache_limit_mb");
  const offline = actionRow(t("Delete chapters saved to this computer"), savedHint(), t("Delete"), confirmOffline);
  whileConnected(
    host,
    () => vm.dispose(),
    syncWithSettings([updates, imageLimit, chapterLimit]),
    vm.sizes.subscribe((sizes) => {
      imageCache.setHint(coversHint(sizes?.image_cache));
      chapterCache.setHint(pagesHint(sizes?.chapter_cache));
      offline.setHint(savedHint(sizes?.offline));
    }),
  );
  const body = el(
    "div",
    { class: "settings-form" },
    settingsSection(t("Updates"), updates),
    settingsSection(t("Storage on this computer"), imageCache, imageLimit, chapterCache, chapterLimit, offline),
    settingsSection(
      t("Server storage"),
      actionRow(t("Clear server page cache"), t("Temporary copies of pages on the server. Chapters downloaded on the server stay"), t("Clear"), () => void vm.clearServerPages()),
      actionRow(t("Clear server thumbnail cache"), t("Temporary copies of covers on the server"), t("Clear"), () => void vm.clearServerThumbnails()),
    ),
  );
  host.append(toolbar({ title: t("Advanced Settings"), back: true }).root, el("div", { class: "page-scroll" }, body));
}
