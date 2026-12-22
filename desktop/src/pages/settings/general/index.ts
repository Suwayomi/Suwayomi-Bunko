import { choiceSetting, settingsSection, switchSetting, syncWithSettings } from "../../../components/settings-form";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { store } from "../../../state/store";
import { el } from "../../../utils/dom";
import { whileConnected } from "../../../utils/lifecycle";
import { SettingsGeneralViewModel, START_SCREEN_CHOICES } from "./view-model";

export function renderGeneralSettingsPage(host: HTMLElement): void {
  const vm = new SettingsGeneralViewModel(store.state.settings.language);
  const startScreen = choiceSetting(t("Start screen"), "start_screen", START_SCREEN_CHOICES);
  const confirmExit = switchSetting(t("Confirm exit"), "confirm_exit", { hint: t("Ask before closing the window") });
  const language = choiceSetting(t("Language"), "language", vm.languageChoices.value, { raw: true });
  const dateFormat = choiceSetting(t("Date format"), "date_format", vm.getDateChoices(), { raw: true });
  whileConnected(
    host,
    syncWithSettings([startScreen, confirmExit, language, dateFormat]),
    vm.languageChoices.subscribe((choices) => language.setChoices(choices)),
  );
  const body = el("div", { class: "settings-form" }, settingsSection(t("Behavior"), startScreen, confirmExit), settingsSection(t("Localization"), language, dateFormat));
  host.append(toolbar({ title: t("General Settings"), back: true }).root, el("div", { class: "page-scroll" }, body));
}
