import { DEFAULT_READER_MODE } from "../../../api/bindings";
import { openDialog } from "../../../components/dialog";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon, type IconName } from "../../../utils/icons";
import { readerModeIcon, readerModeLabel } from "../reader-mode-label";

function optionTile(iconName: IconName, label: string, selected: boolean, onClick: () => void): HTMLElement {
  return el("button", { class: `option-tile${selected ? " selected" : ""}`, "aria-pressed": String(selected), onClick }, icon(iconName), el("span", {}, label));
}

export function readerModeGrid(modes: string[], selected: string, onSelect: (mode: string) => void): HTMLElement {
  return el(
    "div",
    { class: "tile-row" },
    optionTile("restartAlt", t("Default"), selected === DEFAULT_READER_MODE, () => onSelect(DEFAULT_READER_MODE)),
    ...modes.map((mode) => optionTile(readerModeIcon(mode), readerModeLabel(mode), selected === mode, () => onSelect(mode))),
  );
}

export function readerModePickerDialog(modes: string[], selected: string, onSelect: (mode: string) => void): void {
  const close = openDialog({
    title: t("Reader Mode"),
    body: [
      readerModeGrid(modes, selected, (mode) => {
        close();
        onSelect(mode);
      }),
    ],
    dismissText: t("Cancel"),
  });
}
