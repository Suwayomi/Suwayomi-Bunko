import { DATE_FORMAT_OPTIONS, type StartScreen } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { N_, t, languageName } from "../../../i18n";
import { getDateFormat } from "../../../utils/date-handler";
import { StateFlow } from "../../../utils/state-flow";
import type { Choices } from "../../../utils/choices";

export const START_SCREEN_CHOICES: Choices<StartScreen> = [
  ["Library", N_("Library")],
  ["Updates", N_("History")],
  ["Schedule", N_("Schedule")],
  ["Sources", N_("Sources")],
  ["Extensions", N_("Extensions")],
];

export class SettingsGeneralViewModel {
  readonly languageChoices: StateFlow<Choices<string>>;
  private readonly now = Date.now();

  constructor(language: string) {
    this.languageChoices = new StateFlow<Choices<string>>([[language, language ? languageName(language) : t("System Default")]]);
    void this.loadLanguages();
  }

  private async loadLanguages(): Promise<void> {
    const [system, languages] = await Promise.all([ipc.systemLanguage(), ipc.languages()]);
    this.languageChoices.value = [
      ["", t("System Default ({language})", { language: languageName(system) })],
      ...languages.map((l): [string, string] => [l.code, languageName(l.code)]),
    ];
  }

  getDateChoices(): Choices<string> {
    return DATE_FORMAT_OPTIONS.map((option) => [option, `${option || t("System Default")} (${getDateFormat(option)(this.now)})`]);
  }
}
