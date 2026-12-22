import { open } from "@tauri-apps/plugin-dialog";
import type { AppSettings, ReaderModeSettings } from "../../../api/bindings";
import { choiceSetting, settingRow, settingsSection, switchSetting, syncWithSettings, type Synced } from "../../../components/settings-form";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { store } from "../../../state/store";
import { el, setText } from "../../../utils/dom";
import { whileConnected } from "../../../utils/lifecycle";
import { sameValues } from "../../../utils/same";
import { readerModeLabel } from "../../reader/reader-mode-label";
import { modeOptionsCard } from "./components/mode-options-card";
import { BACKGROUND_CHOICES, IMAGE_SAVE_TARGET_CHOICES, SettingsReaderViewModel, TAPPING_INVERT_CHOICES } from "./view-model";

async function pickFolder(vm: SettingsReaderViewModel): Promise<void> {
  const picked = await open({ directory: true, defaultPath: vm.imageSaveFolder.value ?? undefined, title: t("Image save folder") }).catch(() => null);
  if (typeof picked === "string" && picked) vm.setImageSaveFolder(picked);
}

function imageSaveFolderPreference(vm: SettingsReaderViewModel): Synced<AppSettings> {
  const path = el("bdi", { dir: "ltr" });
  const reset = el("button", { class: "btn btn-text", onClick: () => vm.setImageSaveFolder("") }, t("Reset"));
  const choose = el("button", { class: "btn btn-tonal", onClick: () => void pickFolder(vm) }, t("Choose…"));
  const row = settingRow(t("Image save folder"), null, reset, choose);
  row.hint.classList.add("setting-path");
  row.hint.append(path);
  row.hint.hidden = false;
  return {
    node: row.node,
    sync(s) {
      const chosen = s.reader_image_save_folder;
      const shown = vm.imageSaveFolder.value;
      setText(path, shown ? (chosen ? shown : t("{path} (default)", { path: shown })) : t("No pictures folder was found"));
      row.hint.title = shown ?? "";
      reset.disabled = !chosen;
    },
  };
}

function modeCards(vm: SettingsReaderViewModel): { node: HTMLElement; draw(modes: ReaderModeSettings[]): void } {
  const placeholder = () => el("div", { class: "mode-card shimmer skeleton", "aria-hidden": "true" }, el("div", { class: "mode-card-header" }, "\u00a0"));
  const node = el("div", { class: "mode-cards", "aria-busy": "true" }, ...store.state.settings.reader_modes.map(placeholder));
  let names: string[] = [];
  let cards: Synced<ReaderModeSettings>[] = [];
  return {
    node,
    draw(modes) {
      const next = modes.map((m) => m.mode);
      if (!sameValues(next, names)) {
        names = next;
        cards = modes.map((mode) => modeOptionsCard(vm, mode));
        node.replaceChildren(...cards.map((card) => card.node));
        node.removeAttribute("aria-busy");
      }
      modes.forEach((mode, i) => cards[i].sync(mode));
    },
  };
}

export function renderReaderSettingsPage(host: HTMLElement): void {
  const vm = new SettingsReaderViewModel();
  const background = choiceSetting(t("Background"), "reader_background", BACKGROUND_CHOICES);
  const keepScreenOn = switchSetting(t("Keep screen on"), "reader_keep_screen_on", { hint: t("The screen doesn't dim or lock while the reader is open") });
  const showPageNumber = switchSetting(t("Show page number"), "reader_show_page_number", { hint: t("Current and total pages at the bottom of the reader") });
  const tappingInvert = choiceSetting(t("Invert tap zones"), "reader_tapping_invert_mode", TAPPING_INVERT_CHOICES);
  const saveTarget = choiceSetting(t("Image save target"), "reader_image_save_target", IMAGE_SAVE_TARGET_CHOICES);
  const saveFolder = imageSaveFolderPreference(vm);
  const modeChoices = (s: AppSettings) => s.reader_modes.map((m): [string, string] => [m, readerModeLabel(m)]);
  const defaultMode = choiceSetting(t("Reader Mode"), "reader_mode", modeChoices(store.state.settings), { raw: true, choices: modeChoices });
  const cards = modeCards(vm);
  saveFolder.sync(store.state.settings);
  whileConnected(
    host,
    () => vm.dispose(),
    syncWithSettings([background, keepScreenOn, showPageNumber, tappingInvert, saveTarget, saveFolder, defaultMode]),
    vm.modeSettings.subscribe((modes) => cards.draw(modes)),
    vm.imageSaveFolder.subscribe(() => saveFolder.sync(store.state.settings)),
    store.select((s) => [s.settings.reader_modes, s.settings.reader_mode_preferences] as const, () => void vm.resolveModes()),
  );
  const body = el(
    "div",
    { class: "settings-form" },
    settingsSection(t("Display"), background, keepScreenOn, showPageNumber),
    settingsSection(t("Navigation"), tappingInvert),
    settingsSection(t("Saved images"), saveTarget, saveFolder),
    settingsSection(t("Default mode"), defaultMode),
    settingsSection(t("Mode options"), cards.node),
  );
  host.append(toolbar({ title: t("Reader Settings"), back: true }).root, el("div", { class: "page-scroll" }, body));
}
