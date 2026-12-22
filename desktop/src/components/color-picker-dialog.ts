import type { Swatch } from "../api/bindings";
import { ipc } from "../api/ipc";
import { t } from "../i18n";
import { el } from "../utils/dom";
import { hexToHsv, hsvToHex, normalizeHex, type Hsv } from "../utils/hsv";
import { icon } from "../utils/icons";
import { openDialog } from "./dialog";

interface ColorPickerOptions {
  title: string;
  initial: string;
  onSelected: (hex: string) => void;
}

function swatchGrid(onPick: (swatch: Swatch) => void) {
  const node = el("div", { class: "swatch-grid", role: "radiogroup" });
  let selected: string | null = null;
  const buttons = new Map<string, HTMLButtonElement>();
  const mark = () => {
    for (const [color, button] of buttons) {
      const on = color === selected;
      button.classList.toggle("selected", on);
      button.setAttribute("aria-checked", String(on));
      button.firstElementChild?.toggleAttribute("hidden", !on);
    }
  };
  return {
    node,
    show(swatches: Swatch[]) {
      buttons.clear();
      node.replaceChildren(
        ...swatches.map((swatch) => {
          const check = icon("check");
          check.style.setProperty("color", swatch.ink);
          const button = el("button", { class: "swatch", type: "button", role: "radio", "aria-label": swatch.color, onClick: () => onPick(swatch) }, check) as HTMLButtonElement;
          button.style.setProperty("background", swatch.color);
          buttons.set(swatch.color, button);
          return button;
        }),
      );
      mark();
    },
    select(color: string | null) {
      selected = color;
      mark();
    },
  };
}

function colorPresets(initial: string, onChanged: (hex: string) => void): HTMLElement {
  const shades = swatchGrid((swatch) => {
    presets.select(null);
    shades.select(swatch.color);
    onChanged(swatch.color);
  });
  const showShades = (seed: string) => void ipc.colorShades(seed).then((row) => shades.show(row));
  const presets = swatchGrid((swatch) => {
    presets.select(swatch.color);
    shades.select(null);
    showShades(swatch.color);
    onChanged(swatch.color);
  });
  void ipc.colorPresets(initial).then((row) => {
    presets.show(row);
    const first = row[0]?.color ?? null;
    presets.select(first);
    if (first) showShades(first);
  });
  return el("div", { class: "color-presets" }, presets.node, el("div", { class: "swatch-divider" }), shades.node);
}

function dragIn(area: HTMLElement, onMove: (x: number, y: number) => void): void {
  const move = (ev: PointerEvent) => {
    const box = area.getBoundingClientRect();
    onMove(Math.min(1, Math.max(0, (ev.clientX - box.left) / box.width)), Math.min(1, Math.max(0, (ev.clientY - box.top) / box.height)));
  };
  area.addEventListener("pointerdown", (ev) => {
    area.setPointerCapture(ev.pointerId);
    move(ev);
  });
  area.addEventListener("pointermove", (ev) => {
    if (area.hasPointerCapture(ev.pointerId)) move(ev);
  });
}

function colorPalette(initial: string, onChanged: (hex: string) => void): HTMLElement {
  let hsv: Hsv = hexToHsv(initial);
  const cursor = el("span", { class: "palette-cursor" });
  const square = el("div", { class: "palette-square" }, cursor);
  const hueCursor = el("span", { class: "hue-cursor" });
  const hueBar = el("div", { class: "hue-bar" }, hueCursor);
  const preview = el("span", { class: "palette-preview" });
  const field = el("input", { class: "input", spellcheck: "false", "aria-label": t("Hex colour") }) as HTMLInputElement;
  const draw = (typed: boolean) => {
    const hex = hsvToHex(hsv);
    square.style.setProperty("--hue", hsvToHex({ h: hsv.h, s: 1, v: 1 }));
    cursor.style.setProperty("left", `${hsv.s * 100}%`);
    cursor.style.setProperty("top", `${(1 - hsv.v) * 100}%`);
    hueCursor.style.setProperty("top", `${(1 - hsv.h / 360) * 100}%`);
    preview.style.setProperty("background", hex);
    if (!typed) field.value = hex;
    onChanged(hex);
  };
  dragIn(square, (x, y) => {
    hsv = { ...hsv, s: x, v: 1 - y };
    draw(false);
  });
  dragIn(hueBar, (_, y) => {
    hsv = { ...hsv, h: (1 - y) * 360 };
    draw(false);
  });
  field.addEventListener("input", () => {
    const hex = normalizeHex(field.value);
    if (!hex) return;
    hsv = hexToHsv(hex);
    draw(true);
  });
  draw(false);
  return el("div", { class: "color-palette" }, el("div", { class: "palette-pick" }, square, hueBar), el("div", { class: "palette-hex" }, preview, field));
}

export function openColorPickerDialog({ title, initial, onSelected }: ColorPickerOptions): void {
  let current = normalizeHex(initial) ?? "#ffffff";
  let showPresets = true;
  const host = el("div", { class: "color-picker" });
  const render = () => {
    const changed = (hex: string) => (current = hex);
    host.replaceChildren(showPresets ? colorPresets(current, changed) : colorPalette(current, changed));
  };
  render();
  const close = openDialog({
    title,
    class: "color-picker-dialog",
    body: [host],
    confirm: {
      label: t("Select"),
      onClick: () => {
        onSelected(current);
        close();
      },
    },
    neutral: {
      label: t("Custom"),
      onClick: () => {
        showPresets = !showPresets;
        render();
        const toggle = host.closest(".dialog")?.querySelector(".dialog-neutral");
        if (toggle) toggle.textContent = showPresets ? t("Custom") : t("Presets");
      },
    },
    dismissText: t("Cancel"),
    dismissOnConfirm: false,
  });
}
