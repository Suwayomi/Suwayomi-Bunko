import { openDialog } from "../../../components/dialog";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { radioRow, checkRow } from "../../../components/sheet-rows";
import { filterChip } from "../../../components/chip";

export function choiceDialog(title: string, choices: string[], selected: number, onSelect: (index: number) => void): void {
  let close: () => void = () => {};
  const list = el("div", { class: "choice-list", role: "radiogroup" }, ...choices.map((label, i) => radioRow(label, i === selected, () => (close(), onSelect(i)))));
  close = openDialog({ title, body: [list], dismissText: t("Cancel") });
  list.querySelector<HTMLElement>(".selected, button")?.focus();
}

export function scoreDialog(scores: string[], selected: string, onSelect: (score: string) => void): void {
  let close: () => void = () => {};
  const chips = el(
    "div",
    { class: "score-chips" },
    ...scores.map((score) =>
      filterChip(score, score === selected, () => (close(), onSelect(score))),
    ),
  );
  close = openDialog({ title: t("Score"), body: [chips], dismissText: t("Cancel") });
  chips.querySelector<HTMLElement>(".selected, button")?.focus();
}

export function chaptersDialog(current: number, total: number, onConfirm: (chapters: number) => void): void {
  const max = total > 0 ? total : Number.MAX_SAFE_INTEGER;
  const field = el("input", { class: "input chapters-field", type: "text", inputmode: "numeric", value: String(current), "aria-label": t("Chapters") }) as HTMLInputElement;
  const value = () => {
    const text = field.value.trim();
    if (!/^\d{1,6}$/.test(text)) return null;
    const n = Number(text);
    return n <= max ? n : null;
  };
  const step = (by: number) => {
    field.value = String(Math.min(max, Math.max(0, (value() ?? current) + by)));
    field.dispatchEvent(new Event("input", { bubbles: true }));
  };
  field.addEventListener("input", () => {
    field.value = field.value.replace(/\D/g, "").slice(0, 6);
    field.classList.toggle("error", value() === null);
  });
  field.addEventListener("keydown", (ev) => {
    if (ev.key === "ArrowUp" || ev.key === "ArrowDown") {
      ev.preventDefault();
      step(ev.key === "ArrowUp" ? 1 : -1);
    }
  });
  openDialog({
    title: t("Chapters"),
    body: [
      el(
        "div",
        { class: "chapters-stepper" },
        el("button", { class: "icon-btn tonal", type: "button", title: t("Fewer"), "aria-label": t("Fewer"), onClick: () => step(-1) }, icon("remove")),
        field,
        el("button", { class: "icon-btn tonal", type: "button", title: t("More"), "aria-label": t("More"), onClick: () => step(1) }, icon("add")),
      ),
      total > 0 ? el("p", { class: "chapters-total" }, t("of {total}", { total })) : null,
    ],
    confirm: { label: t("Ok"), onClick: () => onConfirm(value()!) },
    canConfirm: () => value() !== null,
    dismissText: t("Cancel"),
  });
  field.focus();
  field.select();
}

export function removeDialog(trackerName: string, canDeleteRemote: boolean, onConfirm: (deleteRemote: boolean) => void): void {
  let remote = false;
  openDialog({
    title: t("Remove tracking?"),
    body: [
      el("p", { class: "dialog-message" }, t("Bunko stops syncing this entry with {name}.", { name: trackerName })),
      canDeleteRemote ? checkRow(t("Also remove from {name}", { name: trackerName }), false, (checked) => (remote = checked)) : null,
    ],
    confirm: { label: t("Remove"), onClick: () => onConfirm(canDeleteRemote && remote) },
    dismissText: t("Cancel"),
  });
}
