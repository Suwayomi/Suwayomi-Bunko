import type { ReaderModeSettings } from "../../../../api/bindings";
import { choicePreference, switchPreference, type SettingRow, type Synced } from "../../../../components/settings-form";
import { t } from "../../../../i18n";
import { isVertical } from "../../../../utils/direction";
import { el } from "../../../../utils/dom";
import { icon } from "../../../../utils/icons";
import { readerModeLabel } from "../../../reader/reader-mode-label";
import {
  DIRECTION_CHOICES,
  IMAGE_SCALE_CHOICES,
  maxSizeChoices,
  NAVIGATION_MODE_CHOICES,
  PADDING_CHOICES,
  type SettingsReaderViewModel,
} from "../view-model";

const expanded = new Set<string>();

function pixels(size: number, zero: string): [number, string] {
  return [size, size === 0 ? zero : `${size} px`];
}

function options(vm: SettingsReaderViewModel, first: ReaderModeSettings): Synced<ReaderModeSettings> {
  const set = vm.setModeValue.bind(vm, first.mode);
  const direction = choicePreference(t("Direction"), first.direction, DIRECTION_CHOICES, (v) => set("direction", v));
  const continuous = switchPreference(t("Continuous"), first.continuous, (v) => set("continuous", v), { hint: t("If the reader is a pager or a scrolling window") });
  const padding = choicePreference(t("Page padding"), first.padding, PADDING_CHOICES.map((p) => pixels(p, t("None"))), (v) => set("padding", v), { raw: true });
  const fitSize = switchPreference("", first.fit_size, (v) => set("fit_size", v));
  const maxSize = choicePreference("", first.max_size, [], (v) => set("max_size", v), { raw: true });
  const imageScale = choicePreference(t("Image Scale"), first.image_scale, IMAGE_SCALE_CHOICES, (v) => set("image_scale", v));
  const navigation = choicePreference(t("Navigation mode"), first.navigation_mode, NAVIGATION_MODE_CHOICES, (v) => set("navigation", v));
  const show = (row: SettingRow, shown: boolean) => (row.node.hidden = !shown);
  return {
    node: el("div", { class: "mode-options" }, ...[direction, continuous, padding, fitSize, maxSize, imageScale, navigation].map((row) => row.node)),
    sync(mode) {
      const vertical = isVertical(mode.direction);
      direction.set(mode.direction);
      direction.setEnabled(!mode.default);
      continuous.control.checked = mode.continuous;
      continuous.setEnabled(!mode.default);
      for (const row of [padding, fitSize, maxSize]) show(row, mode.continuous);
      show(imageScale, !mode.continuous);
      padding.set(mode.padding);
      fitSize.setLabel(vertical ? t("Force-fit to width") : t("Force-fit to height"));
      fitSize.setHint(vertical ? t("Scale the image up to fit the width of the window") : t("Scale the image up to fit the height of the window"));
      fitSize.control.checked = mode.fit_size;
      maxSize.setLabel(vertical ? t("Max width") : t("Max height"));
      maxSize.setHint(vertical ? t("Images scaled up by the setting above stop growing at this width") : t("Images scaled up by the setting above stop growing at this height"));
      maxSize.setChoices(maxSizeChoices(mode.direction).map((s) => pixels(s, t("Unrestricted"))));
      maxSize.set(mode.max_size);
      imageScale.set(mode.image_scale);
      navigation.set(mode.navigation_mode);
    },
  };
}

export function modeOptionsCard(vm: SettingsReaderViewModel, mode: ReaderModeSettings): Synced<ReaderModeSettings> {
  const body = options(vm, mode);
  let chevron: Element = icon("chevronDown");
  const header = el("button", { class: "mode-card-header" }, el("span", {}, readerModeLabel(mode.mode)), chevron);
  const fold = (open: boolean) => {
    body.node.hidden = !open;
    header.setAttribute("aria-expanded", String(open));
    const next = icon(open ? "chevronUp" : "chevronDown");
    chevron.replaceWith(next);
    chevron = next;
  };
  header.addEventListener("click", () => {
    const open = !expanded.has(mode.mode);
    if (open) expanded.add(mode.mode);
    else expanded.delete(mode.mode);
    fold(open);
  });
  fold(expanded.has(mode.mode));
  body.sync(mode);
  return { node: el("div", { class: "mode-card", "data-mode": mode.mode }, header, body.node), sync: body.sync };
}
