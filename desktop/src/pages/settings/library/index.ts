import type { AppSettings } from "../../../api/bindings";
import { gridSlider } from "../../../components/grid-zoom";
import { choiceSetting, settingRow, settingsSection, switchSetting, syncWithSettings, type Synced } from "../../../components/settings-form";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { store } from "../../../state/store";
import { el, setText } from "../../../utils/dom";
import { whileConnected } from "../../../utils/lifecycle";
import { DISPLAY_MODES } from "../../../utils/choices";
import { excludedCategoriesPreference } from "./components/excluded-categories-preference";
import { autoDeleteEnabled, DELETE_AFTER_READING_CHOICES, GRID_COLUMN_CHOICES, SettingsLibraryViewModel } from "./view-model";

const gridShown = (s: AppSettings) => s.display_mode !== "List";

function gridSizePreference(): Synced<AppSettings> {
  const value = el("span", { class: "setting-value" });
  const slider = gridSlider("grid_size", t("Cover size"));
  const row = settingRow(t("Cover size"), t("Ctrl + scroll in the library changes it too"), value, slider);
  return {
    node: row.node,
    sync(s) {
      setText(value, `${s.grid_size}px`);
      if (slider.value !== String(s.grid_size)) slider.value = String(s.grid_size);
      row.setEnabled(gridShown(s) && s.grid_columns === 0);
    },
  };
}

export function renderLibrarySettingsPage(host: HTMLElement): void {
  const vm = new SettingsLibraryViewModel();
  const categories = settingRow(t("Categories"), null, el("button", { class: "btn btn-tonal", onClick: () => store.navigate("categories") }, t("Edit")));
  const excluded = excludedCategoriesPreference(() => vm.allCategories.value, autoDeleteEnabled);
  const rows = [
    choiceSetting(t("Display mode"), "display_mode", DISPLAY_MODES),
    choiceSetting(t("Items per row"), "grid_columns", GRID_COLUMN_CHOICES, { enabled: gridShown }),
    gridSizePreference(),
    switchSetting(t("Unread chapters"), "unread_badge"),
    switchSetting(t("Downloaded chapters"), "download_badge"),
    switchSetting(t("Language"), "language_badge"),
    switchSetting(t("Local manga"), "local_badge"),
    switchSetting(t('Show "Continue reading" button'), "show_continue_reading"),
    choiceSetting(t("Delete after reading"), "delete_after_reading", DELETE_AFTER_READING_CHOICES, {
      hint: t("Deletes the server download when you finish a chapter in the reader; copies on this computer stay"),
    }),
    switchSetting(t("Delete when marked as read"), "delete_after_marked_read", {
      hint: t("Also delete the server downloads of chapters you mark as read by hand"),
    }),
    switchSetting(t("Allow deleting bookmarked chapters"), "delete_bookmarked", {
      hint: t("When off, bookmarked chapters keep their downloads"),
      enabled: autoDeleteEnabled,
    }),
    excluded,
  ];
  rows.forEach((row) => row.sync(store.state.settings));
  whileConnected(
    host,
    () => vm.dispose(),
    syncWithSettings(rows),
    vm.allCategories.collect(() => {
      categories.setHint(String(vm.categoriesSize));
      excluded.sync(store.state.settings);
    }),
  );
  const [displayMode, columns, gridSize, unread, downloaded, language, local, continueReading, deleteAfterReading, deleteMarked, deleteBookmarked] = rows;
  const body = el(
    "div",
    { class: "settings-form" },
    settingsSection(t("Display"), displayMode, columns, gridSize),
    settingsSection(t("Badges"), unread, downloaded, language, local),
    settingsSection(t("Other"), continueReading),
    settingsSection(t("Organization"), categories),
    settingsSection(t("Server downloads"), deleteAfterReading, deleteMarked, deleteBookmarked, excluded),
  );
  host.append(toolbar({ title: t("Library Settings"), back: true }).root, el("div", { class: "page-scroll" }, body));
}
