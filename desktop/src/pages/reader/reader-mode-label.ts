import type { DefaultReaderMode } from "../../api/bindings";
import { t } from "../../i18n";
import type { IconName } from "../../utils/icons";

const MODES: Record<DefaultReaderMode, { label: () => string; icon: IconName }> = {
  RTL: { label: () => t("Right to Left (Paged)"), icon: "doubleArrowLeft" },
  LTR: { label: () => t("Left to Right (Paged)"), icon: "doubleArrowRight" },
  Vertical: { label: () => t("Vertical (Paged)"), icon: "doubleArrowDown" },
  "Continues Vertical": { label: () => t("Continuous Vertical"), icon: "viewDay" },
  "Long Strip": { label: () => t("Webtoon (Long Strip)"), icon: "viewAgenda" },
};

function builtIn(mode: string) {
  return Object.hasOwn(MODES, mode) ? MODES[mode as DefaultReaderMode] : null;
}

export function readerModeLabel(mode: string): string {
  return builtIn(mode)?.label() ?? mode;
}

export function readerModeIcon(mode: string): IconName {
  return builtIn(mode)?.icon ?? "book";
}
